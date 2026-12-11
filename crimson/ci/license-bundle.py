#!/usr/bin/env python3
"""Verify Crimson's shipped licence bundle against the upstream texts it was copied from.

The bundle is what a user can actually read in the app, so it has to satisfy three
things that can be checked mechanically:

1. the in-app catalogue (`LicenseBundle.kt`) and the files under `assets/licenses` are
   the same set — nothing is listed that is missing, nothing ships that is unlisted;
2. every shipped text is still the text published by the project it claims to come
   from, either byte-identical or (after whitespace normalisation) identical to the
   archived primary copy in `third-party-notices/primary`;
3. the notices index names every component the release checklist tracks.

It also re-checks the archived primary copies against the sha256 values recorded when
they were fetched, so an edited archive is caught rather than silently trusted.

Exit status: 0 when every check passes, 1 otherwise. `--ci` adds `::notice::`/`::error::`
annotations; plain runs print a human summary only, so unit tests cannot annotate a job.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import sys
from dataclasses import dataclass, field
from pathlib import Path

# Shipped asset -> archived primary text it must still match.
SHIPPED_SOURCES = {
    "apache-2.0.txt": "apache-2.0.txt",
    "bsd-3-clause-readium.txt": "bsd-3-clause-readium.txt",
    "bsd-3-clause-pdfium.txt": "bsd-3-clause-chromium.txt",
    "bsd-3-clause-protobuf.txt": "bsd-3-clause-protobuf.txt",
    "gpl-2.0-with-classpath-exception-desugar.txt": "gpl-2.0-with-classpath-exception-desugar.txt",
    "mit-checker-qual.txt": "mit-checker-qual.txt",
    "mit-jsoup.txt": "mit-jsoup.txt",
    "mit-slf4j.txt": "mit-slf4j.txt",
    "joda-time-NOTICE.txt": "joda-time-NOTICE.txt",
}

# The UnRar text ships without the upstream ASCII-art banner, so it is compared by the
# clauses that carry the licence's actual terms rather than byte-for-byte.
CLAUSE_COMPARISONS = {
    "UNRAR-LICENSE.txt": (
        "unrar - free utility for rar archives",
        "all copyrights to rar and the utility unrar are exclusively owned by the author",
        "cannot be used to re-create the rar compression algorithm",
        "may not be used to develop a rar (winrar) compatible archiver",
    ),
}

# Components the release checklist tracks; the index must attribute each of them.
TRACKED_COMPONENTS = (
    "readium", "media3", "exoplayer", "pdfium", "guava", "protobuf", "slf4j",
    "desugar", "junrar", "unrar", "jsoup", "checker-qual", "kotlin", "androidx", "firebase",
)

CATALOGUE_ENTRY = re.compile(r"LicenseDocument\(\s*(?:\"([^\"]+)\"|(INDEX))\s*,")


def normalise(text: str) -> str:
    return re.sub(r"\s+", " ", text).strip().lower()


@dataclass
class Report:
    documents: int = 0
    compared: int = 0
    problems: list[str] = field(default_factory=list)

    @property
    def ok(self) -> bool:
        return not self.problems


def catalogue_assets(catalogue: Path, index_name: str = "NOTICES.txt") -> list[str]:
    text = catalogue.read_text(encoding="utf-8")
    assets: list[str] = []
    for literal, constant in CATALOGUE_ENTRY.findall(text):
        if constant == "INDEX":
            assets.append(index_name)
        elif literal:
            assets.append(literal)
    return assets


def verify(
    assets_dir: Path,
    primary_dir: Path,
    catalogue: Path,
    sources: Path,
    mapping: dict[str, str] | None = None,
    clause_map: dict[str, tuple[str, ...]] | None = None,
    tracked: tuple[str, ...] = TRACKED_COMPONENTS,
    index_name: str = "NOTICES.txt",
) -> Report:
    mapping = SHIPPED_SOURCES if mapping is None else mapping
    clause_map = CLAUSE_COMPARISONS if clause_map is None else clause_map
    report = Report()

    if not catalogue.is_file():
        report.problems.append(f"catalogue missing: {catalogue}")
        return report
    if not assets_dir.is_dir():
        report.problems.append(f"assets directory missing: {assets_dir}")
        return report

    shipped = {p.name for p in assets_dir.iterdir() if p.is_file()}
    listed = catalogue_assets(catalogue, index_name)
    report.documents = len(listed)

    duplicates = sorted({name for name in listed if listed.count(name) > 1})
    if duplicates:
        report.problems.append("catalogue lists duplicates: " + ", ".join(duplicates))
    for name in sorted(set(listed) - shipped):
        report.problems.append(f"catalogued but not packaged: {name}")
    for name in sorted(shipped - set(listed)):
        report.problems.append(f"packaged but not catalogued: {name}")

    for name in sorted(shipped):
        text = (assets_dir / name).read_text(encoding="utf-8", errors="replace")
        if len(text.strip()) < 200:
            report.problems.append(f"{name} is too short to be a licence text ({len(text)} bytes)")
        if "\x00" in text:
            report.problems.append(f"{name} contains NUL bytes")

    for asset, clauses in clause_map.items():
        if asset not in shipped:
            report.problems.append(f"clause-checked asset missing: {asset}")
            continue
        body = normalise((assets_dir / asset).read_text(encoding="utf-8", errors="replace"))
        for clause in clauses:
            if clause not in body:
                report.problems.append(f"{asset} no longer contains required clause: {clause!r}")
        report.compared += 1

    recorded = {}
    if sources.is_file():
        try:
            recorded = {entry["file"]: entry for entry in json.loads(sources.read_text(encoding="utf-8"))}
        except (json.JSONDecodeError, KeyError, TypeError) as failure:
            report.problems.append(f"cannot read recorded sources {sources}: {failure}")
    else:
        report.problems.append(f"recorded sources missing: {sources}")

    for entry in recorded.values():
        path = primary_dir / entry["file"]
        if not path.is_file():
            report.problems.append(f"archived primary text missing: {entry['file']}")
            continue
        digest = hashlib.sha256(path.read_bytes()).hexdigest()
        if digest != entry.get("sha256"):
            report.problems.append(
                f"archived primary text changed since it was fetched: {entry['file']} "
                f"(recorded {entry.get('sha256', '?')[:12]}, now {digest[:12]})"
            )

    for asset, primary_name in mapping.items():
        if asset not in shipped:
            report.problems.append(f"expected shipped text missing: {asset}")
            continue
        primary = primary_dir / primary_name
        if not primary.is_file():
            report.problems.append(f"primary text missing for {asset}: {primary_name}")
            continue
        shipped_text = (assets_dir / asset).read_text(encoding="utf-8", errors="replace")
        primary_text = primary.read_text(encoding="utf-8", errors="replace")
        if shipped_text != primary_text and normalise(shipped_text) != normalise(primary_text):
            report.problems.append(f"{asset} differs from its archived primary {primary_name}")
        report.compared += 1

    index = assets_dir / index_name
    if not index.is_file():
        report.problems.append(f"notices index missing: {index_name}")
    else:
        body = normalise(index.read_text(encoding="utf-8", errors="replace"))
        for component in tracked:
            if component not in body:
                report.problems.append(f"{index_name} does not attribute: {component}")

    return report


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--assets", default="crimson/app/src/main/assets/licenses")
    parser.add_argument("--primary", default="crimson/third-party-notices/primary")
    parser.add_argument("--catalogue", default="crimson/app/src/main/java/com/crimsonlibrary/app/LicenseBundle.kt")
    parser.add_argument("--sources", default="crimson/third-party-notices/primary/SOURCES.json")
    parser.add_argument("--ci", action="store_true", help="emit CI annotations")
    parser.add_argument("--json", default="", help="write the report here")
    args = parser.parse_args(argv)

    report = verify(Path(args.assets), Path(args.primary), Path(args.catalogue), Path(args.sources))
    summary = (f"licence bundle: {report.documents} catalogued document(s), "
               f"{report.compared} text comparison(s), {len(report.problems)} problem(s)")
    print(summary)
    for problem in report.problems:
        print(("::error::" if args.ci else "error: ") + problem, file=sys.stderr)
    if args.json:
        out = Path(args.json)
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_text(json.dumps({
            "documents": report.documents,
            "comparisons": report.compared,
            "ok": report.ok,
            "problems": report.problems,
        }, indent=2) + "\n", encoding="utf-8")
    if args.ci and report.ok:
        print(f"::notice::{summary}")
    return 0 if report.ok else 1


if __name__ == "__main__":
    raise SystemExit(main())
