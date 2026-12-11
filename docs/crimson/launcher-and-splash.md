# Crimson launcher and splash

The launcher icon uses the supplied blossom-tree picture, without changing its colors. The adaptive foreground extends the picture's edge colors into a softly blurred surround so the full tree stays within the launcher safe area. Density-specific square icons are also supplied. Launcher masks and sizing vary by device.

The bundled `raw/crimson_splash.mp4` is the most recent Drive file named **Crimson splash - flowers only.mp4**, used directly so the painting, integrated lettering and blossom motion remain intact. The bundled still is a frame from that same video. No Drive access or network is required at launch. Playback is muted, pauses in the background, can be skipped with the button or Back, and falls back to the library on playback error or timeout. When Android animations are disabled, the completed still is shown briefly instead of video. Notification-center launches bypass the splash.

Verification: `python3 -m unittest discover -s crimson/tests -p 'check_*.py' -v` passes the structural/resource checks. The new instrumentation test checks the splash description and Continue action. An Android build and emulator/device verification are still required for the actual launcher masks, playback, lifecycle behavior and offline launch; this environment has no Java or Android SDK. The application ID and storage/network code were not changed.
