"""The marks bullets, the knife and the Ray Gun leave on blocks (BlockMarks): pixel art to suit each material.

Usage: python -I tools/block_marks.py
Writes assets/tacticalmovement/textures/marks/: bullet_<material>_1..3 (8x8, glass 16x16), knife_<material>_1..3 (16x16)
and scorch_1..2 (16x16), and scorch_red_1..2 (the Pack-a-Punched Ray Gun's). The same every time it runs.
"""
import math
import os
import random
import struct
import zlib

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets',
                   'tacticalmovement', 'textures', 'marks')
MATERIALS = ('stone', 'wood', 'metal', 'glass', 'soft', 'cloth', 'snow')


def png(path, grid):
    h, w = len(grid), len(grid[0])
    raw = b''.join(b'\x00' + b''.join(bytes(c) for c in row) for row in grid)

    def chunk(kind, body):
        return struct.pack('>I', len(body)) + kind + body + struct.pack('>I', zlib.crc32(kind + body))
    with open(path, 'wb') as f:
        f.write(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 6, 0, 0, 0))
                + chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b''))


class Canvas:
    def __init__(self, size, rng):
        self.size, self.rng = size, rng
        self.grid = [[(0, 0, 0, 0)] * size for _ in range(size)]

    def put(self, x, y, colour, jitter=0, over=True):
        x, y = int(x), int(y)
        if 0 <= x < self.size and 0 <= y < self.size and (over or self.grid[y][x][3] == 0):
            j = self.rng.randint(-jitter, jitter) if jitter else 0
            self.grid[y][x] = tuple(max(0, min(255, c + j)) for c in colour[:3]) + (colour[3],)

    def line(self, x0, y0, x1, y1, colour, jitter=0, over=True):
        n = int(max(abs(x1 - x0), abs(y1 - y0))) + 1
        for i in range(n + 1):
            self.put(round(x0 + (x1 - x0) * i / n), round(y0 + (y1 - y0) * i / n), colour, jitter, over)


# ------------------------------------------------------------------------------------------------------------- bullets

def hole(c, core, ring, ring_chance=0.9):
    """A 2x2 hole in the middle of an 8x8 mark, a broken ring round it."""
    for x in (3, 4):
        for y in (3, 4):
            c.put(x, y, core, 6)
    for x, y in ((3, 2), (4, 2), (3, 5), (4, 5), (2, 3), (2, 4), (5, 3), (5, 4)):
        if c.rng.random() < ring_chance:
            c.put(x, y, ring, 10)
    for x, y in ((2, 2), (5, 2), (2, 5), (5, 5)):
        if c.rng.random() < 0.35:
            c.put(x, y, ring, 10)


def scatter(c, colour, count, near=2.2, far=3.9, jitter=16):
    for _ in range(count):
        a, r = c.rng.random() * math.tau, c.rng.uniform(near, far)
        c.put(3.5 + math.cos(a) * r + 0.5, 3.5 + math.sin(a) * r + 0.5, colour, jitter, over=False)


def bullet(material, c):
    r = c.rng
    if material == 'stone':
        hole(c, (14, 13, 12, 255), (48, 45, 42, 225))
        scatter(c, (196, 193, 186, 190), 7)
        scatter(c, (60, 56, 52, 170), 4)
    elif material == 'wood':
        hole(c, (22, 12, 5, 255), (66, 40, 17, 235))
        # splinters torn up along the grain (across the planks)
        for _ in range(r.randint(3, 4)):
            side = r.choice((-1, 1))
            y = r.choice((2, 3, 4, 5))
            x = 3.5 + side * 2
            for i in range(r.randint(1, 3)):
                c.put(x + side * i, y, (238, 210, 156, 255 - i * 35), 8, over=False)
            c.put(x, y + 1, (40, 22, 8, 200), 8, over=False)  # the split under it
    elif material == 'metal':
        hole(c, (8, 8, 10, 255), (66, 68, 76, 235), 1.0)
        for x, y in ((2, 3), (2, 2), (3, 2), (4, 1)):  # the dent catches the light up and left
            c.put(x, y, (232, 236, 242, 240), 6)
        for x, y in ((5, 4), (5, 5), (4, 5)):
            c.put(x, y, (34, 36, 42, 235), 4)
        scatter(c, (200, 204, 212, 150), 3)
    elif material == 'soft':
        hole(c, (24, 16, 9, 235), (48, 33, 19, 200), 0.8)
        scatter(c, (62, 44, 26, 190), 9, 1.8, 3.8)
    elif material == 'cloth':
        hole(c, (12, 10, 10, 245), (34, 28, 28, 200), 0.6)
        for _ in range(5):  # loose threads
            a = r.random() * math.tau
            c.line(4 + math.cos(a) * 2, 4 + math.sin(a) * 2, 4 + math.cos(a) * 3.6, 4 + math.sin(a) * 3.6,
                   (214, 208, 198, 150), 20, over=False)
    elif material == 'snow':
        hole(c, (96, 112, 132, 220), (150, 166, 186, 190))
        scatter(c, (255, 255, 255, 200), 6, 2.0, 3.6, 4)


def glass(c):
    """A star of cracks from a small hole, on a finer 16x16."""
    r = c.rng
    arms = r.randint(6, 8)
    start = r.random() * math.tau
    ends = []
    for i in range(arms):
        a = start + i * math.tau / arms + r.uniform(-0.2, 0.2)
        mid = r.uniform(2.5, 4.5)
        bend = a + r.uniform(-0.35, 0.35)
        x, y = 7.5 + math.cos(a) * mid, 7.5 + math.sin(a) * mid
        far = r.uniform(1.5, 3.8)
        c.line(7.5, 7.5, x, y, (240, 250, 255, 225), 6)
        c.line(x, y, x + math.cos(bend) * far, y + math.sin(bend) * far, (226, 240, 248, 160), 6)
        ends.append((x, y))
    for i in range(arms):  # rings between the cracks
        if r.random() < 0.55:
            c.line(*ends[i], *ends[(i + 1) % arms], (222, 236, 246, 130), 6, over=False)
    for x in (7, 8):
        for y in (7, 8):
            c.put(x, y, (34, 44, 52, 215))
    for x, y in ((6, 7), (9, 8), (7, 9), (8, 6)):
        c.put(x, y, (200, 222, 232, 230), 8)


# --------------------------------------------------------------------------------------------------------------- knife

# (the cut, the edge above it that catches the light, the shade under it)
CUTS = {
    'stone': ((214, 212, 204, 235), (150, 146, 138, 150), (30, 28, 26, 200)),
    'wood': ((42, 24, 10, 245), (208, 172, 112, 225), (74, 46, 20, 190)),
    'metal': ((242, 246, 252, 245), (176, 182, 192, 160), (40, 42, 50, 210)),
    'glass': ((248, 253, 255, 215), (210, 232, 244, 110), (120, 150, 168, 90)),
    'soft': ((28, 18, 10, 225), (110, 84, 52, 150), (52, 36, 20, 190)),
    'cloth': ((14, 11, 11, 240), (220, 212, 200, 130), (44, 36, 36, 200)),
    'snow': ((112, 132, 156, 220), (255, 255, 255, 220), (170, 188, 208, 180)),
}


def knife(material, c, variant):
    """A slash from the upper right to the lower left, thickest in the middle, thinning to nothing at its ends."""
    r = c.rng
    cut, lip, shade = CUTS[material]
    slope = (0.55, 0.95, 0.75)[variant]
    bow = r.uniform(-1.2, 1.2)
    length = r.randint(12, 14)
    x0 = (16 - length) // 2
    for i in range(length):
        t = i / (length - 1)
        x = 15 - (x0 + i)
        y = 8 + (t - 0.5) * length * slope + math.sin(t * math.pi) * bow
        thick = math.sin(t * math.pi)
        c.put(x, y, cut, 8)
        if thick > 0.55:
            c.put(x, y + 1, shade, 8, over=False)
        if thick > 0.3:
            c.put(x, y - 1, lip, 10, over=False)
        if material in ('soft', 'cloth') and thick > 0.75:
            c.put(x, y + 2, shade, 10, over=False)
    for _ in range(3):  # bits knocked off beside it
        t = r.uniform(0.2, 0.8)
        c.put(15 - (x0 + t * length) + r.choice((-2, 2)), 8 + (t - 0.5) * length * slope + r.choice((-2, 2)), lip, 12,
              over=False)


# The Ray Gun's scorch: its char (three rings, darkest in the middle) and the glow in its cracks. Green; red when the
# gun is Pack-a-Punched (scorch_red_*).
SCORCH_GREEN = ((12, 16, 10, 235), (24, 28, 20, 190), (34, 36, 28, 120), (150, 255, 90, 215))
SCORCH_RED = ((18, 10, 9, 235), (32, 20, 17, 190), (40, 30, 26, 120), (255, 72, 48, 215))


def scorch(c, colours=SCORCH_GREEN):
    """The Ray Gun: a burnt patch with a sickly glow in its cracks."""
    r = c.rng
    char1, char2, char3, glow = colours
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - 7.5, y - 7.5) + r.uniform(-1.1, 1.1)
            if d < 3.0:
                c.put(x, y, char1, 6)
            elif d < 5.2:
                c.put(x, y, char2, 8)
            elif d < 7.2 and r.random() < 0.55:
                c.put(x, y, char3, 8)
    for _ in range(5):
        a = r.random() * math.tau
        x, y = 7.5, 7.5
        for _ in range(r.randint(3, 6)):
            x += math.cos(a) + r.uniform(-0.5, 0.5)
            y += math.sin(a) + r.uniform(-0.5, 0.5)
            c.put(x, y, glow, 20)


def main():
    os.makedirs(OUT, exist_ok=True)
    count = 0
    for material in MATERIALS:
        for v in range(3):
            c = Canvas(16 if material == 'glass' else 8, random.Random('bullet %s %d' % (material, v)))
            glass(c) if material == 'glass' else bullet(material, c)
            png(os.path.join(OUT, 'bullet_%s_%d.png' % (material, v + 1)), c.grid)
            c = Canvas(16, random.Random('knife %s %d' % (material, v)))
            knife(material, c, v)
            png(os.path.join(OUT, 'knife_%s_%d.png' % (material, v + 1)), c.grid)
            count += 2
    for v in range(2):
        for name, colours in (('scorch', SCORCH_GREEN), ('scorch_red', SCORCH_RED)):
            c = Canvas(16, random.Random('scorch %d' % v))
            scorch(c, colours)
            png(os.path.join(OUT, '%s_%d.png' % (name, v + 1)), c.grid)
            count += 1
    print('wrote', count, 'textures to', OUT)


main()
