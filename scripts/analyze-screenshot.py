#!/usr/bin/env python3
"""Analyze the emulator screenshot: dominant colors, regions, text-like areas."""
from PIL import Image
import sys

im = Image.open('/tmp/shots/fail-screen.png').convert('RGB')
w, h = im.size
print(f"size: {w}x{h}")

# Grid analysis: 8x16 grid, average color per cell
cols, rows = 4, 8
cw, ch = w // cols, h // rows
print("\ncolor grid (avg RGB per cell):")
for r in range(rows):
    line = []
    for c in range(cols):
        box = im.crop((c * cw, r * ch, (c + 1) * cw, (r + 1) * ch))
        px = list(box.getdata())
        avg = tuple(sum(p[i] for p in px) // len(px) for i in range(3))
        # classify
        if avg[0] > 240 and avg[1] > 240 and avg[2] > 240:
            line.append("W")  # white-ish
        elif avg[0] < 40 and avg[1] < 40 and avg[2] < 40:
            line.append("K")  # black-ish
        elif abs(avg[0] - avg[1]) < 15 and abs(avg[1] - avg[2]) < 15:
            line.append("G")  # gray
        else:
            line.append("?")  # colored (map tiles etc.)
    print(f"  row {r}: {' '.join(line)}")

# Count dark pixels (text) in bands to find text regions
import numpy as np
a = np.array(im)
dark = (a.sum(axis=2) < 200)
print("\ndark pixel ratio per horizontal band (20 bands):")
band = h // 20
for i in range(20):
    ratio = dark[i * band:(i + 1) * band].sum() / (band * w)
    bar = "#" * int(ratio * 80)
    print(f"  band {i:2d} ({i*band:3d}-{(i+1)*band:3d}): {ratio:.3f} {bar}")

# Overall stats
print(f"\ntotal dark ratio: {dark.sum() / (w*h):.4f}")
print(f"mean color: {a.mean(axis=(0,1)).astype(int)}")
