"""Self-checks for crimson/ci/license-bundle.py.

The verifier is the only mechanical link between the texts that ship in the APK and the
upstream files they claim to be, so its failure modes are tested here against synthetic
trees rather than trusted by inspection.
"""
from __future__ import annotations

import hashlib
import importlib.util
import json
import sys
import tempfile
import unittest
from pathlib import Path

MODULE_PATH = Path(__file__).resolve().parent.parent / "ci" / "license-bundle.py"

APACHE = "Apache License Version 2.0, January 2004. " * 20
MIT = "MIT License. Permission is hereby granted, free of charge. " * 10
INDEX = "index covering readium media3 exoplayer pdfium guava protobuf slf4j desugar junrar unrar jsoup checker-qual kotlin androidx firebase. " * 3


def load_module():
    spec = importlib.util.spec_from_file_location("crimson_license_bundle", MODULE_PATH)
    module = importlib.util.module_from_spec(spec)
    assert spec.loader is not None
    # dataclasses resolve annotations through sys.modules; register before executing.
    sys.modules[spec.name] = module
    spec.loader.exec_module(module)
    return module


class LicenseBundleVerificationTest(unittest.TestCase):
    def setUp(self):
        self.module = load_module()
        self.tmp = Path(self.enterContext(tempfile.TemporaryDirectory()))
        self.assets = self.tmp / "assets"
        self.primary = self.tmp / "primary"
        self.assets.mkdir()
        self.primary.mkdir()
        self.catalogue = self.tmp / "LicenseBundle.kt"
        self.sources = self.primary / "SOURCES.json"

    def build(self, shipped=None, primary=None, index=INDEX, catalogue_assets=None, recorded_sha=None):
        shipped = {"apache-2.0.txt": APACHE, "mit-jsoup.txt": MIT} if shipped is None else shipped
        primary = {"apache-2.0.txt": APACHE, "mit-jsoup.txt": MIT} if primary is None else primary
        for name, text in shipped.items():
            (self.assets / name).write_text(text, encoding="utf-8")
        (self.assets / "NOTICES.txt").write_text(index, encoding="utf-8")
        entries = []
        for name, text in primary.items():
            (self.primary / name).write_text(text, encoding="utf-8")
            entries.append({
                "file": name,
                "sha256": recorded_sha or hashlib.sha256(text.encode()).hexdigest(),
            })
        self.sources.write_text(json.dumps(entries), encoding="utf-8")
        listed = catalogue_assets if catalogue_assets is not None else ["NOTICES.txt", "apache-2.0.txt", "mit-jsoup.txt"]
        body = "\n".join(
            f'        LicenseDocument(\n            {"INDEX" if name == "NOTICES.txt" else chr(34) + name + chr(34)},\n            "t",\n            "l",\n            "c"\n        ),'
            for name in listed
        )
        self.catalogue.write_text("object LicenseBundle {\n    val documents = listOf(\n" + body + "\n    )\n}\n",
                                  encoding="utf-8")

    def verify(self, **kwargs):
        mapping = {"apache-2.0.txt": "apache-2.0.txt", "mit-jsoup.txt": "mit-jsoup.txt"}
        return self.module.verify(self.assets, self.primary, self.catalogue, self.sources,
                                  mapping=mapping, clause_map={}, **kwargs)

    def test_clean_bundle_passes_and_counts_every_comparison(self):
        self.build()
        report = self.verify()
        self.assertEqual([], report.problems)
        self.assertEqual(3, report.documents)
        self.assertEqual(2, report.compared)

    def test_shipped_text_that_drifted_from_upstream_is_a_problem(self):
        self.build()
        (self.assets / "apache-2.0.txt").write_text(APACHE + " extra clause", encoding="utf-8")
        report = self.verify()
        self.assertTrue(any("differs from its archived primary" in p for p in report.problems), report.problems)

    def test_whitespace_reflow_is_accepted_but_content_change_is_not(self):
        self.build()
        (self.assets / "mit-jsoup.txt").write_text(MIT.replace(". ", ".\n  "), encoding="utf-8")
        self.assertEqual([], self.verify().problems)
        (self.assets / "mit-jsoup.txt").write_text(MIT.replace("MIT License", "All rights reserved"), encoding="utf-8")
        self.assertTrue(any("differs" in p for p in self.verify().problems))

    def test_packaged_file_without_a_catalogue_entry_is_a_problem(self):
        self.build()
        (self.assets / "stray.txt").write_text("x" * 300, encoding="utf-8")
        self.assertTrue(any("packaged but not catalogued: stray.txt" in p for p in self.verify().problems))

    def test_catalogued_file_that_is_missing_is_a_problem(self):
        self.build(catalogue_assets=["NOTICES.txt", "apache-2.0.txt", "mit-jsoup.txt", "absent.txt"])
        self.assertTrue(any("catalogued but not packaged: absent.txt" in p for p in self.verify().problems))

    def test_index_missing_a_tracked_component_is_a_problem(self):
        self.build(index="index covering readium media3 only")
        problems = self.verify().problems
        self.assertTrue(any("does not attribute: pdfium" in p for p in problems), problems)

    def test_edited_archive_is_detected_by_recorded_sha(self):
        self.build()
        recorded = hashlib.sha256(APACHE.encode()).hexdigest()
        (self.primary / "apache-2.0.txt").write_text(APACHE + "tampered", encoding="utf-8")
        report = self.verify()
        self.assertTrue(any("changed since it was fetched" in p for p in report.problems), report.problems)
        self.assertEqual(64, len(recorded))

    def test_short_text_is_rejected(self):
        self.build(shipped={"apache-2.0.txt": "Apache License 2.0", "mit-jsoup.txt": MIT})
        self.assertTrue(any("too short" in p for p in self.verify().problems))

    def test_failure_exit_code_and_json_report(self):
        # Deliberately without --ci: a self-check must not inject annotations into a job.
        self.build(index="nothing here")
        out = self.tmp / "report.json"
        code = self.module.main(["--assets", str(self.assets), "--primary", str(self.primary),
                                 "--catalogue", str(self.catalogue), "--sources", str(self.sources),
                                 "--json", str(out)])
        # The default tracking list is used by main(), so the synthetic index is incomplete.
        self.assertEqual(1, code)
        payload = json.loads(out.read_text())
        self.assertFalse(payload["ok"])
        self.assertTrue(payload["problems"])


if __name__ == "__main__":
    unittest.main()
