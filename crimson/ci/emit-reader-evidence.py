#!/usr/bin/env python3
"""Emit a bounded number of synthetic reader images as annotation chunks."""
import base64
import io
import sys
from pathlib import Path
from PIL import Image

for filename in sys.argv[1:]:
    path = Path(filename)
    if not path.exists():
        print(f'::warning title=Reader evidence missing::{path.name}')
        continue
    with Image.open(path) as source:
        image = source.convert('RGB')
        image.thumbnail((240, 480))
        for quality in (40, 25, 15, 8):
            buf = io.BytesIO()
            image.save(buf, 'JPEG', quality=quality, optimize=True)
            payload = base64.b64encode(buf.getvalue()).decode('ascii')
            if len(payload) <= 9000:
                break
    chunks = [payload[i:i + 3000] for i in range(0, len(payload), 3000)]
    if len(chunks) > 3:
        raise RuntimeError(f'{path.name}: exceeds three annotation chunks')
    for index, chunk in enumerate(chunks, 1):
        print(f'::notice title=Reader evidence {path.name} {index}/{len(chunks)}::{chunk}')
