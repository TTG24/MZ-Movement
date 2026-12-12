"""The burning look on the screen's edges (PlayerHud.renderFire), as textures:

  textures/gui/fire_edges_1..4.png (512x512): flames creeping in from the screen's edges, stretched over the whole screen
      (laid out for a 16:9 screen, like hurt_edges). Tallest along the bottom, licking up the sides, short along the top;
      bright yellow-orange at the edge, orange then red towards the tips, which thin out; a few embers drifting up just
      inside them. Four moments of the same fire, each rising a little further: PlayerHud crossfades from one to the next
      so they flicker.
  textures/gui/fire_glow.png (512x512): the heat: a soft orange-red glow from the edges in, without the flames' detail,
      for a haze behind them that breathes (stronger in lava).

The no-mod HUD (MinecraftZombies' tools/hud_pack/make_hud_pack.py) uses the same textures, scaled down.

    python fire_overlays.py <mod resources dir: src/main/resources/assets/tacticalmovement>
"""
import os
import sys

import numpy as np
from PIL import Image

N = 512
ASPECT = 16 / 9
FRAMES = 4

# the fire's colours, by heat (1 at the screen's edge, falling to 0 at the flames' tips)
RAMP = [
    (0.00, (168, 26, 4)),
    (0.25, (212, 50, 8)),
    (0.48, (240, 92, 12)),
    (0.70, (255, 150, 32)),
    (0.88, (255, 200, 84)),
    (1.00, (255, 232, 160)),
]


def ramp(h):
    out = np.zeros(h.shape + (3,), np.float32)
    for (a, ca), (b, cb) in zip(RAMP, RAMP[1:]):
        t = np.clip((h - a) / (b - a), 0, 1)[..., None]
        sel = ((h >= a) & (h <= b))[..., None]
        out = np.where(sel, np.array(ca, np.float32) * (1 - t) + np.array(cb, np.float32) * t, out)
    return np.where((h > 1)[..., None], np.array(RAMP[-1][1], np.float32), out)


class Noise:
    """Value noise at any point: a random lattice (wrapping every 256 cells), smoothly interpolated."""

    def __init__(self, seed):
        self.grid = np.random.default_rng(seed).random((256, 256)).astype(np.float32)

    def __call__(self, x, y):
        x0, y0 = np.floor(x).astype(int), np.floor(y).astype(int)
        fx, fy = x - x0, y - y0
        fx, fy = fx * fx * (3 - 2 * fx), fy * fy * (3 - 2 * fy)
        g = self.grid
        a, b = g[y0 & 255, x0 & 255], g[y0 & 255, (x0 + 1) & 255]
        c, d = g[(y0 + 1) & 255, x0 & 255], g[(y0 + 1) & 255, (x0 + 1) & 255]
        return (a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy

    def fbm(self, x, y, octaves):
        out, amp, total = 0.0, 1.0, 0.0
        for o in range(octaves):
            out = out + amp * self(x * 2 ** o + o * 17.3, y * 2 ** o + o * 31.7)
            total += amp
            amp *= 0.5
        return out / total


def smoothstep(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def field():
    """Screen coordinates in screen heights (x 0..ASPECT, y 0..1, y down), and the distance in from each edge."""
    y, x = np.mgrid[0:N, 0:N].astype(np.float32)
    sx = (x + 0.5) / N * ASPECT
    sy = (y + 0.5) / N
    return sx, sy, sx, ASPECT - sx, sy, 1 - sy


def heat(frame, glow=False):
    """How hot each spot is (above 0 there is fire): the flames' shapes at this moment."""
    sx, sy, left, right, top, bottom = field()
    shape, warp, flick = Noise(101), Noise(202), Noise(303)
    t = frame / FRAMES          # 0..1 through the loop
    rise = t * 0.9              # how far the fire has moved up (screen heights)
    # the turbulence that bends the flames, moving up
    wx = warp.fbm(sx * 3.0, (sy + rise) * 3.0, 3) - 0.5
    # tall, thin tongues: the noise is stretched upwards and moves up with the fire
    tongues = shape.fbm(sx * 9.0 + wx * 1.6, (sy + rise) * 2.4, 4)
    # each edge's reach (screen heights): the bottom's flames tallest, the sides' licking up, the top's short
    flicker = flick.fbm(sx * 2.0 + t * 3.0, sy * 2.0 - t * 2.0, 2)
    side = np.minimum(left, right)
    if glow:
        # (added up rather than the nearest edge's, so the corners round off without a seam)
        h = 0.9 * np.exp(-bottom / 0.22) + 0.75 * np.exp(-side / 0.15) * (0.4 + 0.6 * sy) + 0.45 * np.exp(-top / 0.08)
        return np.clip(h, 0, 1)
    # tall flames with deep gaps between them along the bottom, shorter ones licking up the sides (taller further down),
    # a short ragged rim of heat along the top
    reach_bottom = 0.03 + 0.34 * tongues ** 2.4 + 0.05 * flicker
    reach_side = 0.025 + 0.30 * tongues ** 2.3 * (0.3 + 0.9 * sy)
    reach_top = 0.012 + 0.06 * tongues ** 3
    # the bottom corners burn deepest
    corner = np.clip(1 - np.hypot(side, bottom) / 0.4, 0, 1) ** 2
    # (each edge's heat is 1 at the edge and 0 at its flames' tips, below 0 further in; the hottest of them counts)
    h = np.maximum.reduce([1 - bottom / (reach_bottom + 0.16 * corner),
                           1 - side / (reach_side + 0.10 * corner),
                           0.8 * (1 - top / reach_top)])
    # ragged edges: the tips break up into wisps (only near them: well inside or well out it changes nothing)
    rag = shape.fbm(sx * 22.0 + wx * 3.0, (sy + rise * 1.3) * 10.0, 3) - 0.5
    return h + 0.4 * rag * np.clip(1 - np.abs(h - 0.1) / 0.5, 0, 1)


def embers(frame, img_rgb, img_a):
    """A few bright sparks drifting up just inside the flames (the same sparks in every frame, risen further)."""
    rng = np.random.default_rng(77)
    sx, sy, left, right, top, bottom = field()
    for _ in range(46):
        side = rng.random()
        if side < 0.55:     # over the bottom
            x0, y0 = rng.uniform(0.02, ASPECT - 0.02), rng.uniform(0.70, 0.95)
        else:               # beside the sides
            x0 = rng.uniform(0.02, 0.16) if rng.random() < 0.5 else ASPECT - rng.uniform(0.02, 0.16)
            y0 = rng.uniform(0.25, 0.95)
        speed = rng.uniform(0.25, 0.55)
        drift = rng.uniform(-0.04, 0.04)
        y = y0 - (frame / FRAMES) * speed
        x = x0 + drift * frame / FRAMES + 0.01 * np.sin(frame * 1.7 + x0 * 9)
        if y < 0.05:
            continue
        r = rng.uniform(0.0025, 0.006)
        d = np.hypot(sx - x, (sy - y) * 0.8) / r
        spark = np.clip(1.2 - d, 0, 1)
        life = rng.uniform(0.5, 1.0)
        col = np.array((255, rng.integers(150, 215), rng.integers(40, 110)), np.float32)
        a = spark * life
        img_rgb[:] = img_rgb * (1 - a[..., None]) + col * a[..., None]
        img_a[:] = np.maximum(img_a, a)


def flames(frame):
    h = heat(frame)
    sx, sy = field()[:2]
    # the colour: hottest at the edge, but patchy, so the edge is not one even yellow band
    patch = Noise(404).fbm(sx * 7.0, (sy + frame / FRAMES * 0.9) * 4.0, 3)
    hc = np.clip(h * (0.62 + 0.55 * patch), 0, 1)
    rgb = ramp(hc)
    # the tips thin out to nothing; the fire is near solid at the edge
    alpha = smoothstep(0.0, 0.42, h) * (0.45 + 0.55 * smoothstep(0.25, 0.85, np.clip(h, 0, 1)))
    embers(frame, rgb, alpha)
    img = np.dstack([np.clip(rgb, 0, 255), np.clip(alpha * 255, 0, 255)]).astype(np.uint8)
    return Image.fromarray(img, "RGBA")


def glow():
    h = heat(0, glow=True)
    rgb = ramp(0.1 + 0.5 * h)
    alpha = h ** 1.4 * 0.8
    img = np.dstack([np.clip(rgb, 0, 255), np.clip(alpha * 255, 0, 255)]).astype(np.uint8)
    return Image.fromarray(img, "RGBA")


def main(res):
    gui = os.path.join(res, "textures", "gui")
    os.makedirs(gui, exist_ok=True)
    for f in range(FRAMES):
        flames(f).save(os.path.join(gui, f"fire_edges_{f + 1}.png"))
    glow().save(os.path.join(gui, "fire_glow.png"))
    print("written to", gui)


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "src/main/resources/assets/tacticalmovement")
