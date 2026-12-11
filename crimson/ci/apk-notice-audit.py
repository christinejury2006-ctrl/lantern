#!/usr/bin/env python3
"""Report the license/notice material actually packaged inside a built APK.

This is a reporting tool, not a policy engine: it opens the APK as a zip, classifies
every entry whose name looks like a license/notice/attribution file, samples small text
entries for attribution keywords, and prints a machine-readable summary (gzip + base64
`::notice::` chunks, the same convention as the runtime-license inventory job) so the
result is readable from CI annotations.

It never modifies the APK and needs no Android SDK or network access.

Exit status is 0 for "ran successfully", even when nothing is found, so a missing notice
cannot silently be mistaken for a failing build. Pass --require to turn a missing
per-component attribution into exit status 2 for release gating.

`::notice::` output is opt-in (--ci). Without it the tool prints a human summary only, so
unit tests that exercise this module cannot inject annotations into a CI job log. A real
application APK is also sanity-checked (size and classes.dex) so a stub zip is reported as a
tool failure instead of being audited as if it were the shipped app.
"""
from __future__ import annotations

import argparse
import base64
import gzip
import json
import re
import sys
import zipfile
from pathlib import Path

# Names that indicate a redistributed license/notice/attribution artefact.
NOTICE_NAME = re.compile(
    r"(license|licence|notice|copying|copyright|attribution|third[-_ ]?party|al2\.0|lgpl2\.1)",
    re.IGNORECASE,
)
# Licence-family file names (apache-2.0.txt, bsd-3-clause-x.txt, mit-y.txt, gpl-2.0...) are
# licence texts even though they contain none of the words above.
LICENCE_FAMILY = re.compile(r"^(apache|bsd|mit|gpl|isc|mpl|zlib)[-_]", re.IGNORECASE)
BUNDLE_ROOT = "assets/licenses/"
# Small text entries worth scanning for component attributions.
TEXT_ENTRY = re.compile(r"\.(txt|md|html|htm|json|xml|properties)$", re.IGNORECASE)
TEXT_ROOTS = ("META-INF/", "assets/", "res/raw/")
MAX_TEXT_BYTES = 512 * 1024

# Components whose attribution obligations the release checklist tracks, plus the
# keywords that count as evidence for them inside a packaged notice file.
COMPONENTS = {
    "readium": ("readium",),
    "media3-exoplayer": ("media3", "exoplayer"),
    "junrar-unrar": ("unrar", "junrar"),
    "pdfium": ("pdfium",),
    "firebase": ("firebase",),
    "androidx": ("androidx",),
    "kotlin": ("kotlin",),
    "guava": ("guava",),
    "protobuf": ("protobuf",),
    "slf4j": ("slf4j",),
    "desugar": ("desugar",),
    "checker-qual": ("checker-qual", "checker framework"),
    "jsoup": ("jsoup",),
}


def classify(names: list[str]) -> list[str]:
    found = set()
    for name in names:
        base = name.split("/")[-1] or name
        if base.endswith((".class", ".kotlin_module", ".dex")):
            continue
        if NOTICE_NAME.search(base) or LICENCE_FAMILY.match(base):
            found.add(name)
    return sorted(found)


def bundle_report(names: list[str], bundle_dir: Path | None) -> dict[str, object] | None:
    """Compare the licence files that should ship with the ones the APK contains.

    Component keywords can all be satisfied by one index file, so the files themselves are
    checked by name: a text that was renamed, dropped by a packaging rule or never added to
    assets must fail the audit instead of quietly disappearing from the in-app screen.
    """
    if bundle_dir is None:
        return None
    expected = sorted(p.name for p in bundle_dir.iterdir() if p.is_file()) if bundle_dir.is_dir() else []
    shipped = sorted({name[len(BUNDLE_ROOT):] for name in names
                      if name.startswith(BUNDLE_ROOT) and not name.endswith("/")})
    return {
        "expected": expected,
        "shipped": shipped,
        "missing": [name for name in expected if name not in shipped],
        "unexpected": [name for name in shipped if name not in expected],
    }


def scan_text(zf: zipfile.ZipFile, names: list[str], notice_names: list[str]) -> tuple[dict[str, list[str]], list[str]]:
    mentions: dict[str, list[str]] = {}
    scanned: list[str] = []
    # Notice-named entries are scanned whatever their extension (META-INF/LICENSE and
    # META-INF/NOTICE have none); other candidates must be small text files in a
    # licence-bearing root.
    candidates = list(dict.fromkeys(notice_names + [
        name for name in names if name.startswith(TEXT_ROOTS) and TEXT_ENTRY.search(name)
    ]))
    for name in candidates:
        info = zf.getinfo(name)
        if info.file_size > MAX_TEXT_BYTES:
            continue
        try:
            raw = zf.read(name)
        except (KeyError, RuntimeError, OSError):
            continue
        if b"\0" in raw[:1024]:
            continue
        text = raw.decode("utf-8", errors="ignore").lower()
        scanned.append(name)
        for component, keywords in COMPONENTS.items():
            if component in mentions:
                continue
            if any(keyword in text for keyword in keywords):
                mentions[component] = name
    return mentions, scanned


def audit(apk: Path, bundle_dir: Path | None = None) -> dict[str, object]:
    if not apk.is_file():
        raise FileNotFoundError(f"APK not found: {apk}")
    with zipfile.ZipFile(apk) as zf:
        names = zf.namelist()
        notice_names = classify(names)
        # A notice-bearing entry anywhere is evidence; component keywords only count when
        # they appear in a packaged file, never from the dependency graph.
        mentions, scanned = scan_text(zf, names, notice_names)
    missing = [component for component in COMPONENTS if component not in mentions]
    bundle = bundle_report(names, bundle_dir)
    return {
        "apk": apk.name,
        "apkBytes": apk.stat().st_size,
        "entries": len(names),
        "noticeEntries": notice_names,
        "noticeEntryCount": len(notice_names),
        "scannedTextEntries": scanned,
        "attributionMentions": mentions,
        "componentsWithoutPackagedAttribution": missing,
        "licenceBundle": bundle,
        "method": (
            "zip entry-name classification plus keyword scan of small text entries under "
            "META-INF/, assets/ and res/raw/; an in-app licenses screen is out of scope"
        ),
    }


def emit(report: dict[str, object], json_out: Path | None, ci: bool) -> None:
    payload = (json.dumps(report, indent=2) + "\n").encode()
    if json_out is not None:
        json_out.parent.mkdir(parents=True, exist_ok=True)
        json_out.write_bytes(payload)
    if ci:
        encoded = base64.b64encode(gzip.compress(payload)).decode()
        chunks = [encoded[i:i + 3500] for i in range(0, len(encoded), 3500)] or [""]
        for index, chunk in enumerate(chunks, start=1):
            print(f"::notice title=APK notice audit {index}/{len(chunks)}::{chunk}")
    print(f"APK {report['apk']} ({report['apkBytes']} bytes, {report['entries']} entries)")
    print(f"notice-bearing entries: {report['noticeEntryCount']}")
    for name in report["noticeEntries"][:40]:
        print(f"  NOTICE {name}")
    for component, entry in sorted(report["attributionMentions"].items()):
        print(f"  ATTRIBUTION {component} mentioned in {entry}")
    if report["componentsWithoutPackagedAttribution"]:
        print("  MISSING packaged attribution for: " + ", ".join(report["componentsWithoutPackagedAttribution"]))
    bundle = report.get("licenceBundle")
    if bundle:
        print(f"  licence bundle: {len(bundle['shipped'])}/{len(bundle['expected'])} expected file(s) packaged")
        for name in bundle["missing"]:
            print(f"  MISSING packaged licence file: {name}")
        for name in bundle["unexpected"]:
            print(f"  UNCATALOGUED packaged licence file: {name}")


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", default="crimson/app/build/outputs/apk/debug/app-debug.apk")
    parser.add_argument("--json", default="crimson/app/build/reports/apk-notice-audit.json")
    parser.add_argument("--require", action="store_true",
                        help="fail (exit 2) when a tracked component has no packaged attribution")
    parser.add_argument("--ci", action="store_true",
                        help="also emit gzip+base64 ::notice:: chunks for CI annotations")
    parser.add_argument("--bundle-dir", default="",
                        help="compare assets/ licenses/ against this directory, file by file")
    parser.add_argument("--min-bytes", type=int, default=1_000_000,
                        help="reject anything smaller as not a real APK; 0 disables the sanity check")
    args = parser.parse_args(argv)
    apk = Path(args.apk)
    try:
        if args.min_bytes:
            if not apk.is_file():
                raise FileNotFoundError(f"APK not found: {apk}")
            size = apk.stat().st_size
            if size < args.min_bytes:
                raise ValueError(f"{apk} is only {size} bytes; that is not an application APK")
            with zipfile.ZipFile(apk) as zf:
                if "classes.dex" not in zf.namelist():
                    raise ValueError(f"{apk} has no classes.dex; that is not an application APK")
        report = audit(apk, Path(args.bundle_dir) if args.bundle_dir else None)
    except (FileNotFoundError, zipfile.BadZipFile, ValueError) as failure:
        # Only the CI path emits annotations; a unit test must not annotate a job log.
        message = f"APK notice audit could not run: {failure}"
        print(f"::error::{message}" if args.ci else message, file=sys.stderr)
        return 1
    emit(report, Path(args.json) if args.json else None, args.ci)
    problems = []
    if report["componentsWithoutPackagedAttribution"]:
        problems.append("Packaged attribution is missing for: "
                        + ", ".join(report["componentsWithoutPackagedAttribution"]))
    bundle = report.get("licenceBundle") or {}
    if bundle.get("missing"):
        problems.append("Licence files missing from the APK: " + ", ".join(bundle["missing"]))
    if bundle.get("unexpected"):
        problems.append("Licence files packaged but not catalogued: " + ", ".join(bundle["unexpected"]))
    if args.require and problems:
        for problem in problems:
            print(f"::error::{problem}" if args.ci else problem, file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
