#!/usr/bin/env python3
"""Extract a small, timestamped sequence around a synthetic Next-page action.

The recording clock begins after the uptime sample, so the action-to-video
alignment is approximate. Never treat these stills as a frame-accurate trace.
"""
import argparse
from pathlib import Path
import av


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('video', type=Path)
    parser.add_argument('start', type=Path)
    parser.add_argument('marker', type=Path)
    parser.add_argument('out', type=Path)
    args = parser.parse_args()
    start = int(args.start.read_text().strip())
    marker = int(args.marker.read_text().strip())
    action = (marker - start) / 1000.0
    if action < 0:
        raise ValueError('transition marker is before recording start')
    # Include time before the action to allow for encoder startup lag.
    offsets = (-0.6, -0.4, -0.2, 0.0, 0.2, 0.4)
    targets = [max(0.0, action + offset) for offset in offsets]
    args.out.mkdir(parents=True, exist_ok=True)
    container = av.open(str(args.video))
    count = 0
    for frame in container.decode(video=0):
        if frame.time is None:
            continue
        while count < len(targets) and frame.time >= targets[count]:
            image = frame.to_image()
            image.thumbnail((320, 640))
            image.save(args.out / f'transition-{count + 1}.jpg', quality=45, optimize=True)
            print(f'frame {count + 1}: video={frame.time:.3f}s; target={targets[count]:.3f}s; approximate marker={action:.3f}s')
            count += 1
        if count == len(targets):
            break
    container.close()
    if count != len(targets):
        raise ValueError(f'only {count}/{len(targets)} frames decoded near marker {action:.3f}s')


if __name__ == '__main__':
    main()
