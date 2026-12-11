#!/usr/bin/env python3
"""Fail when a named instrumentation test class did not actually run.

`connectedDebugAndroidTest` reporting success does not prove that a particular class was
compiled, collected and executed: an excluded, filtered or silently skipped test leaves a
green build and no evidence. This checks the JUnit XML that the connected run produced and
requires the class to appear with at least N executed tests and no failures or errors.

Usage: require-instrumented-test.py --results <dir> --class com.example.MyTest [--min-tests 2]
Exit status: 0 when the evidence exists, 1 otherwise.
"""
from __future__ import annotations

import argparse
import sys
import xml.etree.ElementTree as ElementTree
from pathlib import Path


def find(results_dir: Path, class_name: str) -> tuple[int, int, int]:
    """Return (tests, failures, errors) for a class across all result files."""
    tests = failures = errors = 0
    for path in sorted(results_dir.rglob("TEST-*.xml")):
        try:
            root = ElementTree.parse(path).getroot()
        except ElementTree.ParseError:
            continue
        # A single-suite document has the testsuite as its root; do not count it twice.
        suites = list(root.iter("testsuite")) if root.tag != "testsuite" else [root]
        for suite in suites:
            name = suite.get("name") or ""
            if name.split("$")[0] != class_name:
                continue
            for case in suite.iter("testcase"):
                tests += 1
                if case.findall("failure"):
                    failures += 1
                if case.findall("error"):
                    errors += 1
    return tests, failures, errors


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--results", default="crimson/app/build/outputs/androidTest-results/connected")
    parser.add_argument("--class", dest="class_name", required=True)
    parser.add_argument("--min-tests", type=int, default=1)
    parser.add_argument("--ci", action="store_true", help="emit a ::notice:: when satisfied")
    args = parser.parse_args(argv)

    tests, failures, errors = find(Path(args.results), args.class_name)
    detail = f"{args.class_name}: {tests} test(s), {failures} failure(s), {errors} error(s)"
    if tests < args.min_tests:
        message = f"{detail} — expected at least {args.min_tests}; the class did not run"
        print(f"::error::{message}" if args.ci else message, file=sys.stderr)
        return 1
    if failures or errors:
        message = f"{detail} — the run reported failures"
        print(f"::error::{message}" if args.ci else message, file=sys.stderr)
        return 1
    print(f"::notice::{detail}" if args.ci else detail)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
