"""Checks for the APK notice audit tool, on a synthetic zip rather than a real APK."""
import contextlib
import importlib.util
import io
import pathlib
import unittest
import zipfile

SCRIPT = pathlib.Path(__file__).resolve().parents[1] / "ci/apk-notice-audit.py"


def load_module():
    spec = importlib.util.spec_from_file_location("apk_notice_audit", SCRIPT)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


class ApkNoticeAudit(unittest.TestCase):
    def setUp(self):
        self.module = load_module()
        self.tmp = pathlib.Path(self.enterContext(__import__("tempfile").TemporaryDirectory()))
        self.apk = self.tmp / "app-debug.apk"

    def build(self, entries):
        with zipfile.ZipFile(self.apk, "w") as zf:
            for name, data in entries.items():
                zf.writestr(name, data)

    def test_notice_names_are_classified_and_attributions_detected(self):
        self.build({
            "META-INF/AL2.0": "Apache License 2.0",
            "META-INF/readium/LICENSE": "Copyright (c) Readium Foundation. BSD-3-Clause",
            "assets/third-party-notices.txt": "ExoPlayer (Media3) and junrar (UnRAR) notices",
            "res/layout/activity.xml": "<layout/>",
        })
        report = self.module.audit(self.apk)
        self.assertEqual(report["entries"], 4)
        self.assertIn("META-INF/AL2.0", report["noticeEntries"])
        self.assertIn("META-INF/readium/LICENSE", report["noticeEntries"])
        self.assertIn("assets/third-party-notices.txt", report["noticeEntries"])
        self.assertNotIn("res/layout/activity.xml", report["noticeEntries"])
        self.assertEqual(report["attributionMentions"]["readium"], "META-INF/readium/LICENSE")
        self.assertEqual(report["attributionMentions"]["media3-exoplayer"], "assets/third-party-notices.txt")
        self.assertEqual(report["attributionMentions"]["junrar-unrar"], "assets/third-party-notices.txt")
        self.assertIn("pdfium", report["componentsWithoutPackagedAttribution"])

    def test_empty_apk_reports_every_tracked_component_missing(self):
        self.build({"classes.dex": b"dex\n035\0"})
        report = self.module.audit(self.apk)
        self.assertEqual(report["noticeEntryCount"], 0)
        self.assertEqual(sorted(report["componentsWithoutPackagedAttribution"]),
                         sorted(self.module.COMPONENTS))

    def test_missing_apk_is_a_tool_failure_not_a_policy_result(self):
        code = self.module.main(["--apk", str(self.tmp / "absent.apk"), "--json", ""])
        self.assertEqual(code, 1)

    def test_require_flag_gates_on_missing_attribution(self):
        self.build({"META-INF/AL2.0": "Apache License 2.0"})
        code = self.module.main(["--apk", str(self.apk), "--json", str(self.tmp / "report.json"),
                                 "--require", "--min-bytes", "0"])
        self.assertEqual(code, 2)
        self.assertTrue((self.tmp / "report.json").is_file())

    def test_stub_zip_is_rejected_instead_of_audited(self):
        # A 144-byte fixture must never be reported as the shipped application.
        self.build({"META-INF/AL2.0": "Apache License 2.0"})
        self.assertEqual(self.module.main(["--apk", str(self.apk), "--json", ""]), 1)

    def test_licence_bundle_files_are_checked_by_name(self):
        # Component keywords are satisfied by the index alone, so a dropped text needs its
        # own check: simulate a packaging rule that removes one file from the APK.
        bundle = self.tmp / "bundle"
        bundle.mkdir()
        index = "readium media3 exoplayer junrar unrar pdfium firebase androidx kotlin guava protobuf slf4j desugar checker-qual jsoup"
        (bundle / "NOTICES.txt").write_text(index)
        (bundle / "mit-jsoup.txt").write_text("MIT License")
        self.build({"assets/licenses/NOTICES.txt": index})
        partial = self.module.audit(self.apk, bundle)
        self.assertEqual(["mit-jsoup.txt"], partial["licenceBundle"]["missing"])
        self.assertEqual(2, self.module.main(["--apk", str(self.apk), "--json", "", "--min-bytes", "0",
                                             "--bundle-dir", str(bundle), "--require"]))
        # With both files packaged the same audit passes.
        self.build({"assets/licenses/NOTICES.txt": index, "assets/licenses/mit-jsoup.txt": "MIT License"})
        complete = self.module.audit(self.apk, bundle)
        self.assertEqual([], complete["licenceBundle"]["missing"])
        self.assertEqual(0, self.module.main(["--apk", str(self.apk), "--json", "", "--min-bytes", "0",
                                             "--bundle-dir", str(bundle), "--require"]))

    def test_ci_notice_chunks_are_opt_in(self):
        self.build({"META-INF/AL2.0": "Apache License 2.0"})
        # Capture stdout: a ::notice:: printed by a self-check would be captured by the CI
        # job as if the real audit step had produced it, which once hid a stub-APK report.
        captured = io.StringIO()
        with contextlib.redirect_stdout(captured):
            self.assertEqual(
                self.module.main(["--apk", str(self.apk), "--json", "", "--min-bytes", "0", "--ci"]), 0)
        self.assertIn("::notice title=APK notice audit 1/1::", captured.getvalue())
        with contextlib.redirect_stdout(io.StringIO()):
            self.assertEqual(self.module.main(["--apk", str(self.apk), "--json", ""]), 1)


if __name__ == "__main__":
    unittest.main()
