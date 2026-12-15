#!/usr/bin/env python3
"""Emit device-evidence screenshots as gzip+base64 ``::notice::`` annotation chunks.

The emulator jobs upload their screenshots as workflow artifacts, but artifacts can
only be downloaded through a short-lived blob URL that some clients cannot reach. This
script makes the same evidence readable directly from the check-run annotations, at a
size that fits the annotation limits (a step only keeps a handful of notices, and each
notice body is capped): each screenshot is downscaled and re-encoded as JPEG before
chunking, and the first notice of each image records the bytes it came from so the
downscaling never becomes the only evidence. Pass one image per step.

Usage:
    python3 crimson/ci/emit-evidence.py crimson/shelf-evidence/shelf-phone-populated.png

Optional Pillow is used for the downscale. Without it the script still emits the image,
just larger; without valid images at all it exits 0 so evidence plumbing can never fail
a build that already passed its assertions.
"""

from __future__ import annotations

import base64
import gzip
import io
import pathlib
import sys

CHUNK = 3000
MAX_WIDTH = 200
QUALITY = 42


def encode(path: pathlib.Path, max_width: int = MAX_WIDTH, quality: int = QUALITY) -> bytes:
    raw = path.read_bytes()
    try:
        from PIL import Image  # type: ignore
    except Exception:  # pragma: no cover - Pillow is optional on the runner
        return raw
    try:
        with Image.open(io.BytesIO(raw)) as image:
            image = image.convert("RGB")
            if image.width > max_width:
                height = round(image.height * max_width / image.width)
                image = image.resize((max_width, height), Image.LANCZOS)
            buffer = io.BytesIO()
            image.save(buffer, "JPEG", quality=quality, optimize=True)
            return buffer.getvalue()
    except Exception:
        return raw


def emit(path: pathlib.Path, max_width: int = MAX_WIDTH, quality: int = QUALITY,
         first: int = 1, last: int = 0) -> None:
    payload = encode(path, max_width, quality)
    original = path.stat().st_size
    kind = "original" if len(payload) == original else "jpeg"
    encoded = base64.b64encode(gzip.compress(payload, 9)).decode()
    chunks = [encoded[i:i + CHUNK] for i in range(0, len(encoded), CHUNK)]
    if first <= 1:
        print(
            f"::notice title=Evidence {path.name}::{path.name} original={original}B "
            f"encoded={len(payload)}B kind={kind} chunks={len(chunks)}"
        )
    end = len(chunks) if last <= 0 else min(last, len(chunks))
    for index in range(max(first, 1), end + 1):
        print(f"::notice title=Evidence {path.name} {index}/{len(chunks)}::{chunks[index - 1]}")


def main(argv: list[str]) -> int:
    import argparse

    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("images", nargs="+", help="screenshot PNGs to publish")
    parser.add_argument("--max-width", type=int, default=MAX_WIDTH,
                        help="downscaled width in pixels (default 200; a step keeps about ten notices)")
    parser.add_argument("--quality", type=int, default=QUALITY, help="JPEG quality (default 42)")
    parser.add_argument("--first", type=int, default=1,
                        help="first chunk to publish; use a second step for the rest, because a step keeps about ten notices")
    parser.add_argument("--last", type=int, default=0, help="last chunk to publish (0 = to the end)")
    options = parser.parse_args(argv[1:])
    paths = [pathlib.Path(item) for item in options.images]
    for path in paths:
        if not path.is_file() or path.stat().st_size == 0:
            print(f"::warning title=Evidence missing::No readable screenshot at {path}")
    for path in paths:
        if path.is_file() and path.stat().st_size:
            emit(path, options.max_width, options.quality, options.first, options.last)
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))
