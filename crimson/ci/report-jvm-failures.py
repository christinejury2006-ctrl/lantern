#!/usr/bin/env python3
"""Summarise a failed `:app:testDebugUnitTest` run into a single readable annotation.

A Gradle failure annotation that only carries the log tail is usually compile warnings,
so the real defect gets truncated away. This tool reads the JUnit XML when tests actually
ran, and falls back to the compiler/runtime error lines in the log when compilation
failed before any test existed.

Usage: report-jvm-failures.py --results <dir> --log <file>
Exit status is always 0: the caller already knows the build failed.
"""
from __future__ import annotations

import argparse
import re
import sys
import xml.etree.ElementTree as ElementTree
from pathlib import Path

MAX_CHARS = 12000

# Lines worth reporting when there is no JUnit XML at all.
ERROR_LINE = re.compile(
    r"^e: |^error: |error: unresolved reference|^Execution failed for task|"
    r"Could not resolve|^FAILURE: Build failed|error: cannot find symbol",
    re.IGNORECASE,
)


def from_junit(results_dir: Path) -> list[str]:
    lines: list[str] = []
    for path in sorted(results_dir.glob("TEST-*.xml")):
        try:
            root = ElementTree.parse(path).getroot()
        except ElementTree.ParseError as failure:
            lines.append(f"unreadable test report {path.name}: {failure}")
            continue
        for case in root.iter("testcase"):
            for node in list(case.iter("failure")) + list(case.iter("error")):
                detail = (node.text or node.get("message") or "").strip().splitlines()
                lines.append(
                    f"FAILED {case.get('classname', '?')}.{case.get('name', '?')}: "
                    + (detail[0] if detail else "no detail")
                )
    return lines


def from_log(log_path: Path) -> list[str]:
    if not log_path.is_file():
        return []
    lines: list[str] = []
    for raw in log_path.read_text(errors="replace").splitlines():
        line = raw.rstrip()
        if line and ERROR_LINE.search(line) and not line.startswith("w: "):
            lines.append(line.strip())
    # Deduplicate while keeping order: repeated Kotlin errors are common.
    seen: set[str] = set()
    unique = [line for line in lines if not (line in seen or seen.add(line))]
    return unique


def summarise(results_dir: Path, log_path: Path) -> list[str]:
    failures = from_junit(results_dir)
    if failures:
        return failures
    errors = from_log(log_path)
    if errors:
        return ["no test ran; the build failed before tests:"] + errors
    return ["JVM tests failed without JUnit results or recognisable error lines"]


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--results", default="crimson/app/build/test-results/testDebugUnitTest")
    parser.add_argument("--log", default="/tmp/crimson-jvm.log")
    parser.add_argument("--ci", action="store_true", help="emit a ::error:: annotation")
    args = parser.parse_args(argv)

    lines = summarise(Path(args.results), Path(args.log))
    text = "\n".join(lines)[:MAX_CHARS]
    print(text)
    if args.ci:
        escaped = text.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")
        print(f"::error::{escaped}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
