"""Self-checks for crimson/ci/require-instrumented-test.py."""
from __future__ import annotations

import importlib.util
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parent.parent / "ci" / "require-instrumented-test.py"


def load_module():
    spec = importlib.util.spec_from_file_location("crimson_require_instrumented", SCRIPT)
    module = importlib.util.module_from_spec(spec)
    assert spec.loader is not None
    sys.modules[spec.name] = module
    spec.loader.exec_module(module)
    return module


def suite(name: str, cases: int, outcome: str = "pass") -> str:
    body = []
    for index in range(cases):
        if outcome == "fail":
            body.append(f'<testcase classname="{name}" name="case{index}"><failure>boom</failure></testcase>')
        else:
            body.append(f'<testcase classname="{name}" name="case{index}"/>')
    return ('<?xml version="1.0" encoding="UTF-8"?>\n'
            f'<testsuite name="{name}" tests="{cases}">' + "".join(body) + "</testsuite>")


class InstrumentedEvidenceTest(unittest.TestCase):
    def setUp(self):
        self.module = load_module()
        self.tmp = Path(self.enterContext(tempfile.TemporaryDirectory()))
        self.results = self.tmp / "connected"
        self.results.mkdir()

    def write(self, filename: str, xml: str):
        (self.results / filename).write_text(xml)

    def test_class_that_ran_is_accepted(self):
        self.write("TEST-Licenses.xml", suite("com.crimsonlibrary.app.LicensesScreenTest", 2))
        self.assertEqual((2, 0, 0), self.module.find(self.results, "com.crimsonlibrary.app.LicensesScreenTest"))
        self.assertEqual(0, self.module.main(["--results", str(self.results),
                                             "--class", "com.crimsonlibrary.app.LicensesScreenTest",
                                             "--min-tests", "2"]))

    def test_missing_class_fails_even_though_the_build_was_green(self):
        self.write("TEST-Other.xml", suite("com.crimsonlibrary.app.OtherTest", 3))
        self.assertEqual(1, self.module.main(["--results", str(self.results),
                                             "--class", "com.crimsonlibrary.app.LicensesScreenTest"]))

    def test_too_few_cases_fails(self):
        self.write("TEST-Licenses.xml", suite("com.crimsonlibrary.app.LicensesScreenTest", 1))
        self.assertEqual(1, self.module.main(["--results", str(self.results),
                                             "--class", "com.crimsonlibrary.app.LicensesScreenTest",
                                             "--min-tests", "2"]))

    def test_failures_are_reported(self):
        self.write("TEST-Licenses.xml", suite("com.crimsonlibrary.app.LicensesScreenTest", 2, "fail"))
        self.assertEqual((2, 2, 0), self.module.find(self.results, "com.crimsonlibrary.app.LicensesScreenTest"))
        self.assertEqual(1, self.module.main(["--results", str(self.results),
                                             "--class", "com.crimsonlibrary.app.LicensesScreenTest"]))


if __name__ == "__main__":
    unittest.main()
