"""Fast resource checks, not a substitute for Android/device testing."""
import hashlib
import pathlib
import struct
import unittest
import xml.etree.ElementTree as ET

RES = pathlib.Path(__file__).resolve().parents[1] / "app/src/main/res"
MANIFEST = RES.parent / "AndroidManifest.xml"
ANDROID = "{http://schemas.android.com/apk/res/android}"


class SplashResources(unittest.TestCase):
    def test_launcher_resources_are_wired_for_both_shapes(self):
        app = ET.parse(MANIFEST).getroot().find("application")
        self.assertEqual(app.get(ANDROID + "icon"), "@mipmap/ic_launcher")
        self.assertEqual(app.get(ANDROID + "roundIcon"), "@mipmap/ic_launcher")
        adaptive = ET.parse(RES / "mipmap-anydpi-v26/ic_launcher.xml").getroot()
        self.assertEqual(adaptive.find("foreground").get(ANDROID + "drawable"), "@mipmap/ic_launcher_foreground")
        self.assertEqual(adaptive.find("background").get(ANDROID + "drawable"), "@color/crimson_launcher_background")
        for density, legacy, foreground in (("mdpi", 48, 108), ("hdpi", 72, 162),
                                             ("xhdpi", 96, 216), ("xxhdpi", 144, 324),
                                             ("xxxhdpi", 192, 432)):
            for name, size in (("ic_launcher.png", legacy), ("ic_launcher_foreground.png", foreground)):
                data = (RES / f"mipmap-{density}" / name).read_bytes()
                self.assertEqual(data[:8], b"\x89PNG\r\n\x1a\n")
                self.assertEqual(struct.unpack(">II", data[16:24]), (size, size))

    def test_offline_video_and_reduced_motion_still_are_packaged(self):
        video = (RES / "raw/crimson_splash.mp4").read_bytes()
        self.assertEqual(video[4:8], b"ftyp")
        self.assertEqual(hashlib.sha256(video).hexdigest(), "5fe52c5ae7de86edb50484770a3f7771a8acef1cf3e9b07c2c8cc1560abfc448")
        still = (RES / "drawable-nodpi/crimson_splash_still.webp").read_bytes()
        self.assertEqual(still[:4], b"RIFF")
        self.assertEqual(still[8:12], b"WEBP")


if __name__ == "__main__":
    unittest.main()
