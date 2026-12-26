#!/usr/bin/env python3
"""DirectConnectLLM icon, generated in-house: a direct link between
two nodes on a deep-navy rounded square (distinct from the
local-llm catalogue tile). Emits PNGs + a .icns (PNG-backed)."""
import struct, sys
from PIL import Image, ImageDraw

def draw(size):
    s = size
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    r = int(s * 0.22)
    d.rounded_rectangle([0, 0, s - 1, s - 1], radius=r, fill=(16, 32, 56, 255))
    # subtle inner ring
    m = int(s * 0.045)
    d.rounded_rectangle([m, m, s - 1 - m, s - 1 - m], radius=int(r * 0.85),
                        outline=(64, 110, 168, 255), width=max(2, s // 128))
    # link line between two nodes, with a mid joint
    ax, ay = s * 0.30, s * 0.68
    bx, by = s * 0.70, s * 0.32
    w = max(3, int(s * 0.045))
    d.line([ax, ay, bx, by], fill=(96, 200, 250, 255), width=w)
    # arrowhead at B (direct connect, one direction, no cloud)
    import math
    ang = math.atan2(by - ay, bx - ax)
    for da in (2.65, -2.65):
        hx = bx + math.cos(ang + da) * s * 0.13
        hy = by + math.sin(ang + da) * s * 0.13
        d.line([bx, by, hx, hy], fill=(96, 200, 250, 255), width=w)
    for (cx, cy, rad, fill) in [(ax, ay, 0.105, (240, 246, 255, 255)),
                                (bx, by, 0.085, (52, 211, 153, 255))]:
        d.ellipse([cx - s * rad, cy - s * rad, cx + s * rad, cy + s * rad],
                  fill=fill)
        d.ellipse([cx - s * rad * 0.42, cy - s * rad * 0.42,
                   cx + s * rad * 0.42, cy + s * rad * 0.42],
                  fill=(16, 32, 56, 255))
    return img

def main():
    outdir = sys.argv[1]
    pngs = {}
    for size in (1024, 512, 256, 128, 64, 32, 16):
        img = draw(size)
        path = f"{outdir}/icon-{size}.png"
        img.save(path)
        pngs[size] = open(path, "rb").read()
    # .icns with PNG payloads: ic10=1024? use standard types
    types = {16: b"icp4", 32: b"icp5", 64: b"icp6", 128: b"ic07",
             256: b"ic08", 512: b"ic09", 1024: b"ic10"}
    body = b""
    for size, typ in sorted(types.items()):
        data = pngs[size]
        body += typ + struct.pack(">I", len(data) + 8) + data
    icns = b"icns" + struct.pack(">I", len(body) + 8) + body
    open(f"{outdir}/DirectConnectLLM.icns", "wb").write(icns)
    print(f"icon: {len(icns)} byte icns, pngs 16..1024 -> {outdir}")

if __name__ == "__main__":
    main()
