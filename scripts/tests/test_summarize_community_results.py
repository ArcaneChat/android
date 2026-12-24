import importlib.util
from pathlib import Path
import tempfile
import unittest

SPEC = importlib.util.spec_from_file_location("community_results", Path(__file__).resolve().parents[1] / "summarize-community-results.py")
MODULE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MODULE)


class ResultsTest(unittest.TestCase):
    def run_report(self, xml, network=False, duplicate=False):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            (root / "results.xml").write_text(xml)
            if duplicate:
                (root / "duplicate.xml").write_text(xml)
            return MODULE.summarize(root, network)

    def case(self, cls="CommunityBadgeStoreTest", contents=""):
        return f'<testcase classname="{MODULE.PREFIX}{cls}" name="sample">{contents}</testcase>'

    def test_missing_results_are_not_success(self):
        self.assertFalse(self.run_report("<testsuite/>")["successful"])

    def test_deduplicates_reports(self):
        result = self.run_report("<testsuite>" + self.case() + "</testsuite>", duplicate=True)
        self.assertTrue(result["successful"])
        self.assertEqual(1, result["passed"])

    def test_skipped_network_is_not_claimed_as_network_success(self):
        xml = "<testsuite>" + self.case() + self.case("CommunityNetworkE2eTest", "<skipped/>") + "</testsuite>"
        self.assertTrue(self.run_report(xml)["successful"])
        self.assertFalse(self.run_report(xml, network=True)["successful"])
        self.assertEqual("skipped", self.run_report(xml)["network_status"])

    def test_required_network_must_really_pass(self):
        xml = "<testsuite>" + self.case("CommunityNetworkE2eTest") + "</testsuite>"
        self.assertTrue(self.run_report(xml, network=True)["successful"])
        self.assertFalse(self.run_report("<testsuite>" + self.case() + "</testsuite>", network=True)["successful"])

    def test_failure_status_without_exception_or_account_contents(self):
        result = self.run_report("<testsuite>" + self.case(contents='<failure message="sensitive">private log</failure>') + "</testsuite>")
        self.assertFalse(result["successful"])
        self.assertEqual(1, result["failed"])
        self.assertNotIn("sensitive", str(result))
        self.assertNotIn("private log", str(result))

    def test_all_tests_includes_noncommunity_failures_without_messages(self):
        with tempfile.TemporaryDirectory() as folder:
            Path(folder, "results.xml").write_text('<testsuite><testcase classname="org.example.OtherTest" name="example"><failure message="private">private</failure></testcase></testsuite>')
            self.assertEqual(0, MODULE.summarize(folder)["test_cases"])
            result = MODULE.summarize(folder, all_tests=True)
            self.assertEqual(1, result["failed"])
            self.assertEqual(0, result["community_test_cases"])
            self.assertNotIn("private", str(result))

    def test_malformed_report_fails_closed(self):
        self.assertFalse(self.run_report("<unclosed>")["successful"])


if __name__ == "__main__":
    unittest.main()
