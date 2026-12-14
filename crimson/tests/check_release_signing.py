import os
import pathlib
import stat
import subprocess
import tempfile
import unittest


ROOT = pathlib.Path(__file__).resolve().parents[2]
APP_GRADLE = ROOT / "crimson/app/build.gradle.kts"
VERIFY_SCRIPT = ROOT / "crimson/ci/verify-signed-apk.sh"
WORKFLOW = ROOT / ".github/workflows/crimson-signed-release.yml"


class ReleaseSigningConfigurationTest(unittest.TestCase):
    def test_application_id_and_fail_closed_signing_contract_are_present(self):
        gradle = APP_GRADLE.read_text()
        self.assertIn('applicationId = "com.crimsonlibrary.app"', gradle)
        self.assertIn('namespace = "com.crimsonlibrary.app"', gradle)
        self.assertIn("verifyReleaseSigningConfiguration", gradle)
        self.assertIn("must be stored outside the Git checkout", gradle)
        for name in (
            "CRIMSON_KEYSTORE_PATH",
            "CRIMSON_KEYSTORE_PASSWORD",
            "CRIMSON_KEY_ALIAS",
            "CRIMSON_KEY_PASSWORD",
        ):
            self.assertIn(name, gradle)

    def test_production_key_is_limited_to_manual_main_environment_workflow(self):
        workflow = WORKFLOW.read_text()
        self.assertIn("workflow_dispatch:", workflow)
        self.assertNotIn("pull_request:", workflow)
        self.assertIn("github.ref == 'refs/heads/main'", workflow)
        self.assertIn("environment: crimson-release", workflow)
        self.assertIn("secrets.CRIMSON_KEYSTORE_BASE64", workflow)
        self.assertIn("vars.CRIMSON_SIGNING_CERT_SHA256", workflow)
        self.assertIn("verify-upgrade-path.sh", workflow)
        self.assertIn("previous_run_id", workflow)

    def test_signing_material_patterns_are_ignored(self):
        ignored = (ROOT / ".gitignore").read_text()
        for pattern in ("*.keystore", "*.jks", "*.p12", "**/signing.properties"):
            self.assertIn(pattern, ignored)


class SignedApkVerifierTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.directory = pathlib.Path(self.temp.name)
        self.apk = self.directory / "candidate.apk"
        self.apk.write_bytes(b"fixture")
        self.actual_digest = "a" * 64

        self.apksigner = self.directory / "apksigner"
        self.apksigner.write_text(
            "#!/bin/sh\n"
            "case \" $* \" in\n"
            "  *' --print-certs '*) printf '%s\\n' "
            f"'Signer #1 certificate SHA-256 digest: {self.actual_digest}' ;;\n"
            "esac\n"
            "exit 0\n"
        )
        self.aapt = self.directory / "aapt"
        self.aapt.write_text(
            "#!/bin/sh\n"
            "printf \"%s\\n\" \"package: name='com.crimsonlibrary.app' versionCode='2' versionName='test'\"\n"
        )
        executable = stat.S_IRUSR | stat.S_IWUSR | stat.S_IXUSR
        self.apksigner.chmod(executable)
        self.aapt.chmod(executable)

    def tearDown(self):
        self.temp.cleanup()

    def run_verifier(self, digest):
        environment = os.environ.copy()
        environment.update(
            {
                "APKSIGNER_BIN": str(self.apksigner),
                "AAPT_BIN": str(self.aapt),
                "CRIMSON_SIGNING_CERT_SHA256": digest,
            }
        )
        return subprocess.run(
            [str(VERIFY_SCRIPT), str(self.apk)],
            text=True,
            capture_output=True,
            env=environment,
            check=False,
        )

    def test_accepts_exact_pinned_certificate_and_application_id(self):
        result = self.run_verifier(":".join(self.actual_digest[i : i + 2] for i in range(0, 64, 2)).upper())
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn("Verified signed Crimson APK", result.stdout)
        self.assertNotIn(self.actual_digest, result.stdout + result.stderr)

    def test_rejects_mismatched_certificate_without_disclosing_either_digest(self):
        expected_digest = "b" * 64
        result = self.run_verifier(expected_digest)
        self.assertNotEqual(0, result.returncode)
        output = result.stdout + result.stderr
        self.assertNotIn(self.actual_digest, output)
        self.assertNotIn(expected_digest, output)
        self.assertIn("does not match", output)


if __name__ == "__main__":
    unittest.main()
