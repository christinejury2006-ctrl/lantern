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
            if image.width > MAX_WIDTH:
                height = round(image.height * MAX_WIDTH / image.width)
                image = image.resize((MAX_WIDTH, height), Image.LANCZOS)
            buffer = io.BytesIO()
            image.save(buffer, "JPEG", quality=42, optimize=True)
            return buffer.getvalue()
    except Exception:
        return raw


def emit(path: pathlib.Path, max_width: int = MAX_WIDTH, quality: int = QUALITY) -> None:
    payload = encode(path, max_width, quality)
    original = path.stat().st_size
    kind = "original" if len(payload) == original else "jpeg"
    encoded = base64.b64encode(gzip.compress(payload, 9)).decode()
    chunks = [encoded[i:i + CHUNK] for i in range(0, len(encoded), CHUNK)]
    print(
        f"::notice title=Evidence {path.name}::{path.name} original={original}B "
        f"encoded={len(payload)}B kind={kind} chunks={len(chunks)}"
    )
    for index, chunk in enumerate(chunks, start=1):
        print(f"::notice title=Evidence {path.name} {index}/{len(chunks)}::{chunk}")


def main(argv: list[str]) -> int:
    import argparse

    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("images", nargs="+", help="screenshot PNGs to publish")
    parser.add_argument("--max-width", type=int, default=MAX_WIDTH,
                        help="downscaled width in pixels (default 200; a step keeps about ten notices)")
    parser.add_argument("--quality", type=int, default=QUALITY, help="JPEG quality (default 42)")
    options = parser.parse_args(argv[1:])
    paths = [pathlib.Path(item) for item in options.images]
    for path in paths:
        if not path.is_file() or path.stat().st_size == 0:
            print(f"::warning title=Evidence missing::No readable screenshot at {path}")
    for path in paths:
        if path.is_file() and path.stat().st_size:
            emit(path, options.max_width, options.quality)
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))
