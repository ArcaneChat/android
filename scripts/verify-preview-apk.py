#!/usr/bin/env python3
"""Verify and describe the beta preview, not an upgrade of an installed release."""
import argparse
import hashlib
import importlib.util
import json
import re
from pathlib import Path
import subprocess
import sys


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--apksigner", required=True)
    parser.add_argument("--apkanalyzer", required=True)
    parser.add_argument("--source-commit", help="Original build commit when verifying a downloaded artifact")
    args = parser.parse_args()
    if args.source_commit and not re.fullmatch(r"[0-9a-f]{40}", args.source_commit):
        parser.error("Expected a full source commit SHA")
    spec = importlib.util.spec_from_file_location("apk_preflight", Path(__file__).with_name("check-apk-upgrade.py"))
    module = importlib.util.module_from_spec(spec)
    sys.modules[spec.name] = module
    spec.loader.exec_module(module)
    info = module.read_apk(args.apk, args.apkanalyzer, args.apksigner, 26)
    if info.package != "chat.delta.lite.beta" or "arm64-v8a" not in info.abis:
        raise ValueError(f"Unexpected preview package {info.package} or ABIs {sorted(info.abis)}")
    if info.min_sdk != 21:
        raise ValueError(f"Unexpected minimum SDK {info.min_sdk}; review compatibility")
    digest = hashlib.sha256()
    with args.apk.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    metadata = {
        "apk": args.apk.name,
        "source_commit": args.source_commit or subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip(),
        "package": info.package,
        "version_code": info.version,
        "min_sdk": info.min_sdk,
        "abis": sorted(info.abis),
        "signer_certificates_sha256": sorted(info.signers),
        "apk_sha256": digest.hexdigest(),
        "signature_verified_for_api": 26,
        "installed_upgrade_tested": False,
        "disposable_debug_preview": True,
    }
    (args.apk.parent / "preview-metadata.json").write_text(json.dumps(metadata, indent=2) + "\n")
    (args.apk.parent / "SHA256SUMS").write_text(digest.hexdigest() + "  " + args.apk.name + "\n")
    print("::notice title=Preview verification::" + json.dumps(metadata, separators=(",", ":")))


if __name__ == "__main__":
    main()
