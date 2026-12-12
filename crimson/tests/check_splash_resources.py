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

    def test_splash_ships_the_rich_blossom_tree_and_no_video(self):
        # The weak walkthrough artwork was replaced by the realistic crimson tree the shelf uses.
        self.assertFalse((RES / "raw/crimson_splash.mp4").exists(), "the video splash art must be gone")
        self.assertFalse((RES / "drawable-nodpi/crimson_splash_still.webp").exists())
        self.assertFalse((RES / "drawable-nodpi/crimson_splash_backdrop.webp").exists())
        tree = (RES / "drawable-nodpi/crimson_rich_blossoms.png").read_bytes()
        self.assertEqual(tree[:8], b"\x89PNG\r\n\x1a\n")
        self.assertEqual(struct.unpack(">II", tree[16:24]), (928, 1152))

    def test_splash_grows_the_tree_out_of_the_screen_edge(self):
        splash = (RES.parent / "java/com/crimsonlibrary/app/CrimsonSplash.kt").read_text()
        self.assertIn("crimson_rich_blossoms", splash)
        self.assertIn("Alignment.BottomStart", splash)
        self.assertIn("scaleY = -1f", splash)
        self.assertIn("crimson-splash-art", splash)
        # One background only: the painting's own navy, never a second colour or a purple wash.
        self.assertNotIn("VideoView", splash)
        self.assertNotIn("crimson_splash_backdrop", splash)
        self.assertNotIn("crimson_splash_still", splash)
        strings = (RES / "values/strings.xml").read_text()
        self.assertIn('name="splash_skip"', strings)

    def test_falling_leaf_asset_is_packaged(self):
        leaf = (RES / "drawable-nodpi/crimson_falling_leaf.png").read_bytes()
        self.assertEqual(leaf[:8], b"\x89PNG\r\n\x1a\n")
        self.assertEqual(struct.unpack(">II", leaf[16:24]), (96, 96))
        petals = (RES.parent / "java/com/crimsonlibrary/app/BlossomPetals.kt").read_text()
        self.assertIn("crimson_falling_leaf", petals)
        self.assertIn("crimson_falling_petal", petals)
        # Petals must outnumber leaves on both surfaces.
        self.assertIn("index % 4 != 3", petals)
        self.assertIn("FallingBlossomPetals(Modifier.fillMaxSize())",
                      (RES.parent / "java/com/crimsonlibrary/app/CrimsonSplash.kt").read_text())
        shelf = (RES.parent / "java/com/crimsonlibrary/app/Bookshelf.kt").read_text()
        self.assertIn("FallingBlossomLeaves()", shelf)
        self.assertIn("shelf-empty-state", shelf)
        self.assertIn("CrimsonPalette.PANEL", shelf)


if __name__ == "__main__":
    unittest.main()
