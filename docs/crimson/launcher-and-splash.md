# Crimson launcher and splash

The launcher icon uses the supplied blossom-tree picture, without changing its colors. The adaptive foreground extends the picture's edge colors into a softly blurred surround so the full tree stays within the launcher safe area. Density-specific square icons are also supplied. Launcher masks and sizing vary by device.

The splash painting is the realistic crimson blossom tree the shelf uses
(`drawable-nodpi/crimson_rich_blossoms.png`, 928 x 1152, the artwork from the earlier interface),
not the flat crimson-sakura artwork from the walkthrough clip. The video, its still and its blurred
backdrop were removed from the app: the splash no longer depends on a media decoder, and no second
background colour is drawn.

Presentation (2026-12-12):

- The tree is oversized (128 % of the screen width) and mirrored vertically, then anchored to the
  bottom-start corner, so its trunk is cut by the screen edge and it reads as growing out of the app
  rather than sitting on it as a picture.
- The painting keeps its own navy ground. A single vertical fade from the app navy (`#0E101D`) into
  the artwork removes the rectangle edge; there is no purple wash, no letterbox bar and no second
  colour behind the art.
- The wordmark `Crimson` and the line `Where stories come alive` sit in the top-left of that fade.
- Petals outnumber leaves: three flecks in four are blossom petals (22 flecks over a 26 s cycle),
  with a handful of crimson leaves among them. Reduced-motion users get the still painting.
- The skip affordance is a small, dim `Skip` pill in the top-right corner that fades in after 1.5 s.
  Back also skips. Nothing is drawn over the canopy.
- The splash always hands over: 6 s watchdog while the app is resumed, 1.4 s with animations off,
  and immediately if the app is launched from a notification.
- Notification-center launches bypass the splash.

- Notification-center launches bypass the splash.

Verification: `python3 -m unittest discover -s crimson/tests -p 'check_*.py' -v` passes the structural/resource checks (tree asset identity, absence of the video and its stills, petals outnumbering leaves, skip string). Instrumentation in CI covers offline playback, skip, reduced motion and the frame's aspect ratio; the phone-sized shelf is captured in `crimson/shelf-evidence`. See [`visual-parity-2026-12-11.md`](visual-parity-2026-12-11.md) for the comparison against the approved video and the outstanding device checks (real launch timing and a physical-phone screenshot).
