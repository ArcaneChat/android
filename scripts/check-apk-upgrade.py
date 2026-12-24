#!/usr/bin/env python3
"""Conservative, offline APK update preflight using official Android SDK tools.

This does not install APKs or prove runtime/database compatibility. Split APK sets
and signing-key rotation lineages require validation with the Android installer.
"""

import argparse
from dataclasses import dataclass
import json
from pathlib import Path
import re
import subprocess
import sys
import zipfile


class CheckError(Exception):
    pass


@dataclass(frozen=True)
class ApkInfo:
    package: str
    version: int
    min_sdk: int
    signers: frozenset
    abis: frozenset


def command(args):
    try:
        result = subprocess.run(args, capture_output=True, text=True, timeout=120, check=False)
    except (OSError, subprocess.TimeoutExpired) as exc:
        raise CheckError(f"No se pudo ejecutar {args[0]}: {exc}") from exc
    if result.returncode:
        raise CheckError(f"{args[0]} falló (código {result.returncode}); no se valida esta APK.")
    return result.stdout.strip()


def signer_digests(output):
    matches = re.findall(r"^Signer #(\d+) certificate SHA-256 digest: ([0-9a-fA-F]{64})\s*$", output, re.M)
    counts = re.findall(r"^Number of signers: (\d+)\s*$", output, re.M)
    # Build-tools 37 labels a single v2 signer by scheme instead of index.
    # Accept that observed format only for exactly one signer and one certificate.
    scheme_matches = re.findall(r"^V[1-4](?:\.[0-9]+)? Signer: certificate SHA-256 digest: ([0-9a-fA-F]{64})\s*$", output, re.M)
    if scheme_matches:
        if counts == ["1"] and len(scheme_matches) == 1 and not matches:
            return frozenset({scheme_matches[0].lower()})
        raise CheckError("Salida de firmantes por esquema ambigua o no admitida.")
    # Fail closed if the tool's output format is unsupported or ambiguous.
    if len(counts) != 1 or not matches or len(matches) != int(counts[0]):
        raise CheckError("No se pudieron identificar todos los firmantes con apksigner.")
    if {int(index) for index, _ in matches} != set(range(1, len(matches) + 1)):
        raise CheckError("Numeración ambigua de firmantes.")
    digests = frozenset(digest.lower() for _, digest in matches)
    if len(digests) != len(matches):
        raise CheckError("Firmantes duplicados en la salida de apksigner.")
    return digests


def read_apk(path, apkanalyzer, apksigner, device_sdk=None):
    path = Path(path).resolve(strict=True)
    if not path.is_file():
        raise CheckError("Se necesita un archivo APK regular.")
    # This command verifies signatures; printing certificates alone is not sufficient.
    verify = [apksigner, "verify", "--verbose", "--print-certs"]
    if device_sdk is not None:
        verify += ["--min-sdk-version", str(device_sdk), "--max-sdk-version", str(device_sdk)]
    verify += [str(path)]
    signers = signer_digests(command(verify))
    package = command([apkanalyzer, "manifest", "application-id", str(path)])
    if not re.fullmatch(r"[A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z][A-Za-z0-9_]*)+", package):
        raise CheckError("Identificador de paquete no reconocido.")
    numbers = []
    for field in ("version-code", "min-sdk"):
        value = command([apkanalyzer, "manifest", field, str(path)])
        if not value.isascii() or not value.isdecimal() or int(value) < 1:
            raise CheckError(f"Valor no admitido para {field}.")
        numbers.append(int(value))
    with zipfile.ZipFile(path) as archive:
        names = archive.namelist()
        if len(names) != len(set(names)):
            raise CheckError("La APK contiene nombres ZIP duplicados.")
        # No extraction. ABI availability is only a coarse native-library preflight.
        abis = frozenset(name.split("/")[1] for name in names
                         if re.fullmatch(r"lib/[^/]+/[^/]+\.so", name))
    return ApkInfo(package, numbers[0], numbers[1], signers, abis)


def compare(current, candidate, device_sdk=None, device_abis=()):
    errors, warnings = [], []
    if current.package != candidate.package:
        errors.append("Paquete distinto: no sustituye a la aplicación instalada.")
    if current.signers != candidate.signers:
        errors.append("Firmantes distintos: actualización no validada; no se evalúan linajes de rotación.")
    if candidate.version < current.version:
        errors.append("versionCode inferior: se requeriría downgrade, que no se autoriza.")
    elif candidate.version == current.version:
        warnings.append("Mismo versionCode: no es una versión nueva para distribución; el instalador decide la reinstalación.")
    if candidate.min_sdk > current.min_sdk:
        warnings.append("El Android mínimo aumenta; parte de los dispositivos anteriores puede quedar excluida.")
    if device_sdk is None:
        warnings.append("No se especificó API del dispositivo; no se valida su requisito Android mínimo.")
    elif device_sdk < candidate.min_sdk:
        errors.append("La API del dispositivo es inferior al Android mínimo de la candidata.")
    if device_abis:
        if candidate.abis and not candidate.abis.intersection(device_abis):
            errors.append("Ninguna ABI nativa de la candidata coincide con las ABI admitidas por el dispositivo.")
        elif current.abis and not candidate.abis:
            warnings.append("La candidata no contiene bibliotecas nativas; revisar que sea una APK completa, no un split.")
    else:
        warnings.append("No se especificaron ABI del dispositivo; no se valida compatibilidad nativa del teléfono.")
    if current.abis - candidate.abis:
        warnings.append("La candidata no conserva todas las ABI nativas de la actual.")
    warnings.append("No valida datos, permisos, sharedUserId, splits, funciones ni migraciones. Falta prueba de instalación y ejecución.")
    return {"static_requirements_match": not errors, "errors": errors, "warnings": warnings}


def positive(value):
    number = int(value)
    if number < 1:
        raise argparse.ArgumentTypeError("Debe ser un entero positivo.")
    return number


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("current", type=Path, help="APK base/monolítica actualmente instalada")
    parser.add_argument("candidate", type=Path, help="APK candidata firmada")
    parser.add_argument("--apkanalyzer", default="apkanalyzer")
    parser.add_argument("--apksigner", default="apksigner")
    parser.add_argument("--device-sdk", type=positive)
    parser.add_argument("--device-abi", action="append", default=[], help="Repetible: todas las ABI que admite el dispositivo")
    args = parser.parse_args()
    try:
        current = read_apk(args.current, args.apkanalyzer, args.apksigner, args.device_sdk)
        candidate = read_apk(args.candidate, args.apkanalyzer, args.apksigner, args.device_sdk)
        result = compare(current, candidate, args.device_sdk, args.device_abi)
        result["current_package"] = current.package
        result["candidate_package"] = candidate.package
        print(json.dumps(result, ensure_ascii=False, indent=2))
        return 0 if result["static_requirements_match"] else 1
    except (CheckError, OSError, ValueError, zipfile.BadZipFile) as exc:
        print(json.dumps({"static_requirements_match": False, "error": str(exc)}, ensure_ascii=False))
        return 2


if __name__ == "__main__":
    sys.exit(main())
