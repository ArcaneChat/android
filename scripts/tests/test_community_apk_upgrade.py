"""Synthetic orchestration tests; these do not install or verify a real APK."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

SCRIPT = Path(__file__).resolve().parents[1] / "test-community-apk-upgrade.sh"


class UpgradeHarnessTest(unittest.TestCase):
    def run_harness(self, scenario="ok"):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            bin_dir = root / "bin"
            bin_dir.mkdir()
            tools = {
                "adb": '''#!/bin/bash
printf '%s\\n' "$*" >> "$MOCK_LOG"
case "$*" in
  devices) printf 'List of devices attached\\nemulator-5554 device\\n' ;;
  'shell getprop ro.kernel.qemu') if [ "$SCENARIO" = physical ]; then echo 0; else echo 1; fi ;;
  'shell getprop ro.build.version.sdk') echo 37 ;;
  'shell getprop ro.product.cpu.abilist') echo x86_64 ;;
  *'am instrument'*) if [ "$SCENARIO" = instrumentation_failure ]; then echo 'FAILURES!!!'; else echo 'OK (1 test)'; fi ;;
esac
''',
                "apkanalyzer": '''#!/bin/bash
case "$3" in *test.apk) echo chat.delta.lite.beta.test ;; *) echo chat.delta.lite.beta ;; esac
''',
                "apksigner": "#!/bin/bash\nexit 0\n",
                "python3": '''#!/bin/bash
if [ "$SCENARIO" = signatures_mismatch ]; then exit 1; fi
printf '{}\\n'
''',
            }
            for name, text in tools.items():
                path = bin_dir / name
                path.write_text(text)
                path.chmod(0o755)
            apks = [root / name for name in ("baseline.apk", "candidate.apk", "test.apk")]
            for path in apks:
                path.touch()
            env = dict(os.environ, PATH=str(bin_dir) + os.pathsep + os.environ["PATH"],
                       SCENARIO=scenario, MOCK_LOG=str(root / "adb.log"),
                       APKSIGNER=str(bin_dir / "apksigner"), APKANALYZER=str(bin_dir / "apkanalyzer"),
                       COMMUNITY_UPGRADE_RESULTS=str(root / "results"))
            result = subprocess.run(["bash", str(SCRIPT), *map(str, apks)], env=env, capture_output=True, text=True)
            log = (root / "adb.log").read_text()
            report = root / "results/result.json"
            return result.returncode, log, report.read_text() if report.exists() else None

    def test_physical_device_refused_before_install(self):
        code, log, report = self.run_harness("physical")
        self.assertNotEqual(0, code)
        self.assertNotIn("install -r", log)
        self.assertIsNone(report)

    def test_signature_mismatch_refused_before_install(self):
        code, log, report = self.run_harness("signatures_mismatch")
        self.assertNotEqual(0, code)
        self.assertNotIn("install -r", log)
        self.assertIsNone(report)

    def test_zero_adb_exit_does_not_hide_test_failure(self):
        code, log, report = self.run_harness("instrumentation_failure")
        self.assertNotEqual(0, code)
        self.assertNotIn("#verifyAfterUpgrade", log)
        self.assertIsNone(report)

    def test_install_over_without_clearing_downgrading_or_resigning(self):
        code, log, report = self.run_harness()
        self.assertEqual(0, code)
        self.assertEqual(3, log.count("install -r"))
        self.assertLess(log.index("#prepareBaseline"), log.index("candidate.apk"))
        self.assertLess(log.index("candidate.apk"), log.index("#verifyAfterUpgrade"))
        self.assertNotIn("uninstall", log)
        self.assertNotIn("pm clear", log)
        self.assertNotIn(" -d", log)
        self.assertIn('"fixture_passed":true', report)


if __name__ == "__main__":
    unittest.main()
