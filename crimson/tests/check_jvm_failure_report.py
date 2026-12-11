"""Self-checks for crimson/ci/report-jvm-failures.py.

The tool exists because a failed Gradle run used to produce an annotation full of compile
warnings and no name of the failing test. It is exercised here on synthetic reports.
"""
from __future__ import annotations

import importlib.util
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parent.parent / "ci" / "report-jvm-failures.py"

TEST_XML = """<?xml version="1.0" encoding="UTF-8"?>
<testsuite tests="2" failures="1" errors="1">
  <testcase classname="com.crimsonlibrary.app.LicenseBundleTest" name="catalogueIsSound">
    <failure message="expected:&lt;3&gt; but was:&lt;2&gt;">java.lang.AssertionError: expected:&lt;3&gt; but was:&lt;2&gt;
        at com.crimsonlibrary.app.LicenseBundleTest.catalogueIsSound(LicenseBundleTest.kt:56)</failure>
  </testcase>
  <testcase classname="com.crimsonlibrary.app.OtherTest" name="explodes">
    <error>java.lang.IllegalStateException: boom</error>
  </testcase>
  <testcase classname="com.crimsonlibrary.app.OtherTest" name="passes"/>
</testsuite>
"""

BUILD_LOG = """w: file:///x/LicenseBundle.kt:10:1 unused variable
e: file:///x/LicenseBundleTest.kt:48:31 unresolved reference: emptyArray
> Task :app:testDebugUnitTest FAILED
FAILURE: Build failed with an exception.
"""


def load_module():
    spec = importlib.util.spec_from_file_location("crimson_jvm_report", SCRIPT)
    module = importlib.util.module_from_spec(spec)
    assert spec.loader is not None
    sys.modules[spec.name] = module
    spec.loader.exec_module(module)
    return module


class JvmFailureReportTest(unittest.TestCase):
    def setUp(self):
        self.module = load_module()
        self.tmp = Path(self.enterContext(tempfile.TemporaryDirectory()))
        self.results = self.tmp / "results"
        self.results.mkdir()
        self.log = self.tmp / "build.log"

    def test_junit_failures_are_named_with_their_first_line(self):
        (self.results / "TEST-com.crimsonlibrary.app.LicenseBundleTest.xml").write_text(TEST_XML)
        lines = self.module.summarise(self.results, self.log)
        self.assertEqual(2, len(lines))
        self.assertTrue(lines[0].startswith("FAILED com.crimsonlibrary.app.LicenseBundleTest.catalogueIsSound"))
        self.assertIn("expected:<3> but was:<2>", lines[0])
        self.assertIn("boom", lines[1])

    def test_compile_failure_falls_back_to_error_lines_and_skips_warnings(self):
        self.log.write_text(BUILD_LOG)
        lines = self.module.summarise(self.results, self.log)
        self.assertEqual("no test ran; the build failed before tests:", lines[0])
        self.assertTrue(any("unresolved reference: emptyArray" in line for line in lines))
        self.assertFalse(any("unused variable" in line for line in lines), lines)

    def test_nothing_useful_still_reports_something(self):
        lines = self.module.summarise(self.results, self.log)
        self.assertEqual(1, len(lines))
        self.assertIn("without JUnit results", lines[0])

    def test_ci_mode_escapes_newlines_into_one_annotation(self):
        (self.results / "TEST-a.xml").write_text(TEST_XML)
        captured = self.tmp / "out.txt"
        import contextlib
        import io
        buffer = io.StringIO()
        with contextlib.redirect_stdout(buffer):
            code = self.module.main(["--results", str(self.results), "--log", str(self.log), "--ci"])
        self.assertEqual(0, code)
        annotation = [line for line in buffer.getvalue().splitlines() if line.startswith("::error::")]
        self.assertEqual(1, len(annotation))
        self.assertNotIn("\n", annotation[0])
        self.assertIn("%0A", annotation[0])
        self.assertFalse(captured.exists())


if __name__ == "__main__":
    unittest.main()
