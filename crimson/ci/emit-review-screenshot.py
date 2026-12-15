#!/usr/bin/env python3
"""Emit one compact screenshot as chunked GitHub Actions notices for visual review.

Invoke once per Actions step: GitHub truncates a large batch of annotations emitted by a
single step, so keeping each image in its own step preserves every base64 chunk.
"""

import base64
import io
import pathlib
import sys

from PIL import Image


if len(sys.argv) != 3:
    raise SystemExit("usage: emit-review-screenshot.py IMAGE_PATH ANNOTATION_TITLE")

image_path = pathlib.Path(sys.argv[1])
title = sys.argv[2]
if not image_path.is_file():
    raise SystemExit(f"screenshot not found: {image_path}")

with Image.open(image_path) as source:
    image = source.convert("RGB")
image.thumbnail((320, 640))

payload = ""
for quality in (40, 25, 15, 8):
    encoded = io.BytesIO()
    image.save(encoded, format="JPEG", quality=quality, optimize=True)
    payload = base64.b64encode(encoded.getvalue()).decode("ascii")
    if len(payload) <= 35000:
        break

chunks = [payload[index:index + 3500] for index in range(0, len(payload), 3500)]
if len(chunks) > 10:
    raise SystemExit(f"screenshot exceeds annotation limit: {image_path} ({len(chunks)} chunks)")
for index, chunk in enumerate(chunks, start=1):
    print(f"::notice title={title} {index}/{len(chunks)}::{chunk}")
