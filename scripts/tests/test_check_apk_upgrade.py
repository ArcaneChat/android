import importlib.util
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch
import zipfile

SPEC = importlib.util.spec_from_file_location("check_apk_upgrade", Path(__file__).resolve().parents[1] / "check-apk-upgrade.py")
MODULE = importlib.util.module_from_spec(SPEC)
sys.modules[SPEC.name] = MODULE
SPEC.loader.exec_module(MODULE)


class UpgradeTest(unittest.TestCase):
    def info(self, **changes):
        fields = dict(package="chat.delta.lite", version=10, min_sdk=21,
                      signers=frozenset({"a" * 64}), abis=frozenset({"arm64-v8a"}))
        fields.update(changes)
        return MODULE.ApkInfo(**fields)

    def test_same_package_signer_and_supported_device(self):
        result = MODULE.compare(self.info(), self.info(version=11), 26, ["arm64-v8a"])
        self.assertTrue(result["static_requirements_match"])
        self.assertTrue(result["warnings"])  # Always requires real runtime validation.

    def test_debug_suffix_does_not_replace_release(self):
        self.assertFalse(MODULE.compare(self.info(), self.info(package="chat.delta.lite.beta"))["static_requirements_match"])

    def test_other_store_package_does_not_replace_foss(self):
        self.assertFalse(MODULE.compare(self.info(), self.info(package="com.github.arcanechat"))["static_requirements_match"])

    def test_signer_change_fails_conservatively(self):
        self.assertFalse(MODULE.compare(self.info(), self.info(signers=frozenset({"b" * 64})))["static_requirements_match"])

    def test_downgrade_rejected(self):
        self.assertFalse(MODULE.compare(self.info(), self.info(version=9))["static_requirements_match"])

    def test_same_version_is_warned_not_claimed_as_new_release(self):
        result = MODULE.compare(self.info(), self.info())
        self.assertTrue(result["static_requirements_match"])
        self.assertTrue(any("Mismo versionCode" in item for item in result["warnings"]))

    def test_unsupported_android_rejected(self):
        self.assertFalse(MODULE.compare(self.info(), self.info(min_sdk=28), 26)["static_requirements_match"])

    def test_abi_mismatch_rejected(self):
        self.assertFalse(MODULE.compare(self.info(), self.info(), 26, ["x86_64"])["static_requirements_match"])

    def test_multi_abi_device_accepts_supported_abi(self):
        self.assertTrue(MODULE.compare(self.info(), self.info(), 26, ["armeabi-v7a", "arm64-v8a"])["static_requirements_match"])

    def test_signer_output_is_strict_and_complete(self):
        output = "Number of signers: 2\nSigner #1 certificate SHA-256 digest: " + "a" * 64 + "\nSigner #2 certificate SHA-256 digest: " + "b" * 64
        self.assertEqual(2, len(MODULE.signer_digests(output)))
        for invalid in ["", output.replace("Number of signers: 2", "Number of signers: 3"), output.replace("Signer #2", "Signer #1")]:
            with self.assertRaises(MODULE.CheckError):
                MODULE.signer_digests(invalid)

    def test_build_tools_37_single_v2_signer_output(self):
        output = "Number of signers: 1\nV2 Signer: certificate SHA-256 digest: " + "a" * 64
        self.assertEqual(frozenset({"a" * 64}), MODULE.signer_digests(output))
        for invalid in [output.replace("signers: 1", "signers: 2"),
                        output + "\nV3 Signer: certificate SHA-256 digest: " + "b" * 64,
                        output + "\nSigner #1 certificate SHA-256 digest: " + "a" * 64]:
            with self.assertRaises(MODULE.CheckError):
                MODULE.signer_digests(invalid)

    def test_tool_failure_does_not_pass(self):
        with patch.object(MODULE.subprocess, "run", return_value=subprocess.CompletedProcess([], 1, "", "failure")):
            with self.assertRaises(MODULE.CheckError):
                MODULE.command(["apksigner", "verify", "file.apk"])

    def test_read_invokes_verifier_before_inspection_without_extracting(self):
        with tempfile.TemporaryDirectory() as folder:
            apk = Path(folder) / "fixture.apk"
            with zipfile.ZipFile(apk, "w") as archive:
                archive.writestr("lib/arm64-v8a/libnative.so", b"not a real binary")
            # Synthetic command responses test orchestration, NOT APK signature correctness.
            with patch.object(MODULE, "command", side_effect=[
                "Number of signers: 1\nSigner #1 certificate SHA-256 digest: " + "a" * 64,
                "chat.delta.lite", "11", "21",
            ]) as run:
                info = MODULE.read_apk(apk, "apkanalyzer", "apksigner", 26)
                self.assertEqual(frozenset({"arm64-v8a"}), info.abis)
                self.assertEqual(["apksigner", "verify", "--verbose", "--print-certs", "--min-sdk-version", "26", "--max-sdk-version", "26", str(apk)], run.call_args_list[0].args[0])


if __name__ == "__main__":
    unittest.main()
