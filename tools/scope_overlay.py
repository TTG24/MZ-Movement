"""The scoped rifles' sight picture (textures/gui/scope.png, 512x512): a clear lens with a faint cool tint, a thin black
reticle (a cross with a gap in the middle and thicker posts at the edges, a centre dot), and around the lens a soft edge
that fades from clear to a see-through dark (the mod fills the rest of the screen with that same dark).

    python scope_overlay.py <mod resources dir: src/main/resources/assets/tacticalmovement>
"""
import os
import sys

import numpy as np
from PIL import Image

N = 512
R_LENS = 0.80        # where the lens' clear part ends (of the radius)
R_EDGE = 0.98        # where the soft edge reaches the outside dark
OUT_ALPHA = 0.82     # the outside dark's opacity (the mod's fill matches: 0xD1000000)
TINT = (190, 215, 230, 14)   # the glass: a faint cool tint


def main(res):
    y, x = np.mgrid[0:N, 0:N]
    c = (N - 1) / 2
    r = np.hypot(x - c, y - c) / c
    img = np.zeros((N, N, 4), np.float32)
    # the glass
    img[..., :3] = TINT[:3]
    img[..., 3] = TINT[3]
    # the soft edge: clear inside R_LENS, smoothly to the outside dark at R_EDGE; a thin darker rim where the tube is
    t = np.clip((r - R_LENS) / (R_EDGE - R_LENS), 0, 1)
    t = t * t * (3 - 2 * t)
    rim = np.exp(-((r - 0.9) / 0.03) ** 2) * 0.25
    a = np.clip(t * OUT_ALPHA + rim, 0, 1)
    edge = a > TINT[3] / 255
    img[edge, :3] = 0
    img[..., 3] = np.where(edge, a * 255, img[..., 3])
    # the reticle: thin lines with a gap at the centre, thick posts from 0.45 out, a small dot
    dx, dy = np.abs(x - c), np.abs(y - c)
    thin, thick = 1.2, 4.0
    gap = 0.04 * c
    lines = (((dy < thin) & (dx > gap)) | ((dx < thin) & (dy > gap))) & (r < R_LENS)
    posts = (((dy < thick) & (dx > 0.45 * c)) | ((dx < thick) & (dy > 0.45 * c))) & (r < R_LENS)
    dot = np.hypot(dx, dy) < 2.2
    ink = lines | posts | dot
    img[ink, :3] = 0
    img[ink, 3] = 235
    out = os.path.join(res, 'textures', 'gui', 'scope.png')
    Image.fromarray(img.clip(0, 255).astype(np.uint8), 'RGBA').save(out)
    print('wrote', out)


if __name__ == '__main__':
    main(sys.argv[1])
