import pathlib
import subprocess
import tempfile
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[2]


class MobiFailureSummaryTest(unittest.TestCase):
    def test_only_allowlisted_details_are_emitted(self):
        with tempfile.NamedTemporaryFile(mode="w", encoding="utf-8") as raw:
            raw.write("1) followsLegacyFragmentAndRestoresPosition(com.crimsonlibrary.app.MobiJourneyTest)\n"
                      "java.lang.AssertionError: private book title and /private/path\n"
                      "  at com.crimsonlibrary.app.MobiJourneyTest.test(MobiJourneyTest.kt:42)\n"
                      "Tests run: 2,  Failures: 1\n")
            raw.flush()
            summary = subprocess.check_output(["python3", str(ROOT / "crimson/ci/summarize-mobi-failure.py"), raw.name], text=True)
        self.assertIn("followsLegacyFragmentAndRestoresPosition", summary)
        self.assertIn("java.lang.AssertionError", summary)
        self.assertIn("MobiJourneyTest.kt line: 42", summary)
        self.assertIn("Tests run: 2", summary)
        self.assertNotIn("private", summary)
