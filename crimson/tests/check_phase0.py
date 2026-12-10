"""Fast structural checks; these do not substitute for an Android build or device test."""
import pathlib
import unittest
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[2]
CRIMSON = ROOT / "crimson"
ANDROID = "{http://schemas.android.com/apk/res/android}"

class PhaseZeroIsolation(unittest.TestCase):
    def test_identity_is_distinct(self):
        crimson = (CRIMSON / "app/build.gradle.kts").read_text()
        lore = (ROOT / "app/build.gradle.kts").read_text()
        self.assertIn('applicationId = "com.crimsonlibrary.app"', crimson)
        self.assertIn('applicationId = "com.lantern.library"', lore)

    def test_standalone_settings_and_separately_provisioned_firebase_app(self):
        self.assertIn('include(":app")', (CRIMSON / "settings.gradle.kts").read_text())
        # The Firebase SDK is part of Crimson, but its own Android app registration
        # must be provisioned before a config file is added. Never copy Lore's JSON.
        app_gradle = (CRIMSON / "app/build.gradle.kts").read_text()
        self.assertIn('if (file("google-services.json").exists()) apply(plugin = "com.google.gms.google-services")', app_gradle)
        self.assertIn('implementation("com.google.firebase:firebase-auth")', app_gradle)
        self.assertIn('implementation("com.google.firebase:firebase-firestore")', app_gradle)
        self.assertIn('implementation("com.google.firebase:firebase-messaging")', app_gradle)
        self.assertFalse(list(CRIMSON.rglob("google-services.json")))

    def test_manifest_limits_implicit_backup_and_cleartext(self):
        app = ET.parse(CRIMSON / "app/src/main/AndroidManifest.xml").getroot().find("application")
        self.assertEqual(app.get(ANDROID + "allowBackup"), "false")
        self.assertEqual(app.get(ANDROID + "usesCleartextTraffic"), "false")

    def test_rules_require_owner_and_deny_other_paths(self):
        rules = (CRIMSON / "firebase/firestore.rules").read_text()
        self.assertIn('match /crimsonUsers/{uid}/{document=**}', rules)
        self.assertNotIn('match /users/{uid}/{document=**}', rules)
        self.assertIn('data.ownerUid == uid', rules)
        self.assertIn('allow read, write: if false;', rules)

    def test_shared_project_rules_keep_lore_and_crimson_data_roots_separate(self):
        rules = (ROOT / "firestore.rules").read_text()
        self.assertIn('match /users/{userId}/{document=**}', rules)
        self.assertIn('match /crimsonUsers/{userId}/{document=**}', rules)
        self.assertIn('request.auth.uid == userId', rules)
        firebase = (CRIMSON / "app/src/main/java/com/crimsonlibrary/app/notifications/CrimsonFirebase.kt").read_text()
        self.assertIn('USER_DATA_COLLECTION = "crimsonUsers"', firebase)
        self.assertNotIn('collection("users")', firebase)

if __name__ == "__main__":
    unittest.main()
