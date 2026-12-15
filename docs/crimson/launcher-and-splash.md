# Crimson launcher and splash

The launcher icon uses the supplied blossom-tree picture, without changing its colors. The adaptive foreground extends the picture's edge colors into a softly blurred surround so the full tree stays within the launcher safe area. Density-specific square icons are also supplied. Launcher masks and sizing vary by device.

The bundled `raw/crimson_splash.mp4` is the most recent Drive file named **Crimson splash - flowers only.mp4** (720 x 1260, 8.000 s, 389,530 bytes, sha256 `5fe52c5a…fc448`), used byte-for-byte so the painting, integrated lettering and blossom motion remain intact. The bundled still is the finished frame of that same video. No Drive access or network is required at launch.

Presentation (2026-12-11):

- The frame is centred at its exact 720:1260 aspect ratio. It is never cropped or stretched.
- The skip control lives in the top band, never on the painting. Because the artwork is an `AndroidView` (which draws above Compose content), a control placed over the frame would be hidden behind the video; on a window whose top band is shorter than the control, the frame gives up exactly enough height to keep the control clear, and on tall phones the framing is unchanged.
- The space above and below is filled with a surround derived from the same approved frame (`crimson_splash_backdrop.webp`): a gradient from the frame's exact top-edge colour to its bottom-edge colour, overlaid with a translucent blurred copy of the frame. The painting's colours continue to the screen edge, the seam is invisible and there are no letterbox bars.
- The skip affordance is a small, dim `Skip` pill in the surround at the top-right that fades in after 1.5 s. Back also skips. The former full-width `Continue to library` button over the artwork is gone.
- Playback is muted, pauses in the background, and falls back to the library on playback error, completion or an 11 s watchdog that is paused while backgrounded.
- When Android animations are disabled, the completed still (with lettering) is shown for 1.4 s and no video surface is created.
- Notification-center launches bypass the splash.

Verification: `python3 -m unittest discover -s crimson/tests -p 'check_*.py' -v` passes the structural/resource checks (video identity, surround asset, skip string, leaf asset). Instrumentation in CI covers offline playback, skip, reduced motion and the frame's aspect ratio; the phone-sized shelf is captured in `crimson/shelf-evidence`. See [`visual-parity-2026-12-11.md`](visual-parity-2026-12-11.md) for the comparison against the approved video and the outstanding device checks (real launch timing and a physical-phone screenshot).
