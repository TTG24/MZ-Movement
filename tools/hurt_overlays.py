"""The player panel's hurt look (PlayerHud), as textures:

  textures/gui/hurt_edges_1.png, hurt_edges_2.png (512x512): blood creeping in from the screen's edges, stretched over the
      whole screen (laid out for a 16:9 screen, so it reaches as far in from the sides as from the top and bottom). 1 is
      patchy dark blood in the corners and along the edges; 2 reaches further in, with clots, spatter and thin dark veins.
      PlayerHud crossfades them as the player's health drops.
  textures/gui/portrait_blood_1..3.png (38x44, the portrait's size in GUI pixels, so one texel is one GUI pixel like the
      rest of the HUD): blood over the portrait, from its corners and edges inwards, with a few spatters and short runs.
      All three come from the same field at lower and lower thresholds, so each stage grows out of the one before.

    python hurt_overlays.py <mod resources dir: src/main/resources/assets/tacticalmovement>
"""
import os
import sys

import numpy as np
from PIL import Image

N = 512
ASPECT = 16 / 9
DARK = np.array([48, 0, 2], np.float32)     # old blood, at the very edge
RED = np.array([138, 6, 6], np.float32)     # fresher blood, at its inner edge


def smooth_noise(rng, h, w, cells):
    """Value noise: a random grid, smoothly interpolated up to h x w (cells across the shorter side)."""
    ch, cw = cells, cells
    grid = rng.random((ch + 1, cw + 1)).astype(np.float32)
    ty = np.arange(h, dtype=np.float32) * ch / h
    tx = np.arange(w, dtype=np.float32) * cw / w
    y0, x0 = np.floor(ty).astype(int), np.floor(tx).astype(int)
    fy, fx = ty - y0, tx - x0
    fy, fx = fy * fy * (3 - 2 * fy), fx * fx * (3 - 2 * fx)
    a = grid[y0] * (1 - fy)[:, None] + grid[y0 + 1] * fy[:, None]
    return a[:, x0] * (1 - fx)[None, :] + a[:, x0 + 1] * fx[None, :]


def fbm(rng, h, w, base, octaves):
    out = np.zeros((h, w), np.float32)
    amp, total = 1.0, 0.0
    for o in range(octaves):
        out += amp * smooth_noise(rng, h, w, base * 2 ** o)
        total += amp
        amp *= 0.5
    return out / total


def smoothstep(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def edge_field(h, w, aspect):
    """Distance in from the nearest edge (in screen heights), and how much of a corner a spot is in (0..1)."""
    y, x = np.mgrid[0:h, 0:w].astype(np.float32)
    dx = np.minimum(x + 0.5, w - x - 0.5) / w * aspect
    dy = np.minimum(y + 0.5, h - y - 0.5) / h
    d = np.minimum(dx, dy)
    corner = np.clip(1 - np.hypot(dx, dy) / 0.5, 0, 1)
    return d, corner, x, y


def edges(seed, reach, spatter, veins):
    rng = np.random.default_rng(seed)
    d, corner, x, y = edge_field(N, N, ASPECT)
    blot = fbm(rng, N, N, 3, 5)                   # where along the edge the blood is thick, where thin
    clot = fbm(rng, N, N, 20, 3)                  # clotted texture inside
    # how deep the blood is wanted here: deep in the corners, patchy along the edges
    local = reach * (0.3 + 2.2 * blot ** 2) + reach * 3.0 * corner ** 3
    field = np.exp(-d / np.maximum(local, 1e-4))
    cover = smoothstep(0.30, 0.62, field)
    # spatter: little blots just inside the blood's edge
    spat = np.zeros((N, N), np.float32)
    for _ in range(spatter):
        for _try in range(400):
            sx, sy = rng.uniform(0, N), rng.uniform(0, N)
            if 0.10 < field[int(sy), int(sx)] < 0.30 and d[int(sy), int(sx)] < 0.11:
                break
        else:
            continue
        r = rng.uniform(1.5, 6.5) * (1.0 if rng.random() < 0.8 else 1.8)
        squash = rng.uniform(0.7, 1.3)
        dist = np.hypot((x - sx) / ASPECT * 1.0 * squash, (y - sy) / squash)
        spat = np.maximum(spat, smoothstep(r, r * 0.6, dist))
    cover = np.maximum(cover, spat * 0.9)
    # veins: thin dark lines reaching a little further in from the blood
    if veins:
        ridge = 1 - np.abs(fbm(rng, N, N, 5, 4) - 0.5) * 2
        line = smoothstep(0.955, 0.99, ridge)
        near = smoothstep(0.18, 0.40, field)
        cover = np.maximum(cover, line * near * 0.7)
    # colour: dark at the edge, a bit redder where it thins out; clotted
    k = 1 - smoothstep(0.62, 0.95, field)          # 0 deep in the blood, 1 at its inner edge
    tone = np.clip(0.15 + 0.85 * k - 0.5 * (clot - 0.5), 0, 1)
    rgb = DARK[None, None, :] * (1 - tone[..., None]) + RED[None, None, :] * tone[..., None]
    rgb *= (0.75 + 0.5 * clot)[..., None]
    alpha = cover * (0.95 - 0.30 * k)
    img = np.dstack([np.clip(rgb, 0, 255), np.clip(alpha * 255, 0, 255)]).astype(np.uint8)
    return Image.fromarray(img, "RGBA")


# ---- the portrait ----

PW, PH = 38, 44
P_COLOURS = [(58, 2, 2), (96, 6, 6), (140, 14, 12)]   # dark, mid, light


def portrait_stages(seed):
    rng = np.random.default_rng(seed)
    d, corner, x, y = edge_field(PH, PW, PW / PH)
    blot = fbm(rng, PH, PW, 3, 3)
    grain = rng.random((PH, PW)).astype(np.float32)
    # from the edges and corners in, patchy; the top corners (behind the head) and the bottom less, as if splashed on
    field = np.exp(-d / (0.06 + 0.28 * blot ** 1.4 + 0.30 * corner ** 2)) + 0.12 * (grain - 0.5)
    # a few splats on the figure, each with spatter round it
    for cx, cy, r, w in [(27, 14, 3.4, 1.25), (12, 25, 2.8, 1.0), (22, 33, 3.2, 0.85), (9, 9, 2.2, 0.75)]:
        dist = np.hypot(x - cx, (y - cy) * 1.15) / (r * (0.8 + 0.4 * blot))
        field = np.maximum(field, w * np.clip(1.25 - dist * 0.6, 0, 1.2))
        for _ in range(int(r * 2)):
            a = rng.uniform(0, 2 * np.pi)
            rr = r * rng.uniform(1.4, 2.4)
            px, py = int(round(cx + np.cos(a) * rr)), int(round(cy + np.sin(a) * rr))
            if 0 <= px < PW and 0 <= py < PH:
                field[py, px] = max(field[py, px], w * rng.uniform(0.75, 1.05))
    # runs: a few columns where the blood runs down from wherever it is, a little way
    shades = []
    for threshold in (0.90, 0.75, 0.62):
        on = field > threshold
        runs = np.zeros_like(on)
        rng_runs = np.random.default_rng(seed + 1)
        for col in rng_runs.choice(PW, 9, replace=False):
            rows = np.nonzero(on[:, col])[0]
            if len(rows) == 0:
                continue
            start = rows.max() + 1
            length = int(rng_runs.integers(2, 7) * (1.4 - threshold))
            runs[start:start + length, col] = True
        mask = on | runs
        depth = np.clip((field - threshold) / 0.4, 0, 1)
        shade = np.where(depth > 0.55, 0, np.where(depth > 0.2, 1, 2))
        shade = np.where(runs & ~on, 1, shade)
        img = np.zeros((PH, PW, 4), np.uint8)
        for s, col in enumerate(P_COLOURS):
            sel = mask & (shade == s)
            img[sel] = (*col, 225 if s == 0 else 210)
        shades.append(Image.fromarray(img, "RGBA"))
    return shades


def main(res):
    gui = os.path.join(res, "textures", "gui")
    os.makedirs(gui, exist_ok=True)
    edges(11, 0.05, 25, False).save(os.path.join(gui, "hurt_edges_1.png"))
    edges(23, 0.10, 70, True).save(os.path.join(gui, "hurt_edges_2.png"))
    for i, img in enumerate(portrait_stages(5), 1):
        img.save(os.path.join(gui, f"portrait_blood_{i}.png"))
    print("written to", gui)


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "src/main/resources/assets/tacticalmovement")
