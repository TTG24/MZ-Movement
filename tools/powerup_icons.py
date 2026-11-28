"""The HUD icons for the power-ups running in a zombies game (PowerUpHud): gold on a dark red disc, 64x64.

    python tools/powerup_icons.py     -> src/main/resources/assets/tacticalmovement/textures/gui/powerup_*.png

Drawn at 4x and scaled down for smooth edges. Needs Pillow.
"""
import os
from PIL import Image, ImageDraw, ImageFilter

S = 256  # drawn at 4x
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets', 'tacticalmovement',
                   'textures', 'gui')
GOLD, GOLD_LIGHT, GOLD_DARK = (240, 196, 72), (255, 232, 140), (150, 102, 28)
INK, RED = (40, 14, 10), (210, 30, 24)


def base():
    """A dark red disc with a soft red glow round it and a gold rim."""
    img = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    glow = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    ImageDraw.Draw(glow).ellipse((14, 14, S - 14, S - 14), fill=(220, 20, 10, 200))
    img.alpha_composite(glow.filter(ImageFilter.GaussianBlur(12)))
    d = ImageDraw.Draw(img)
    d.ellipse((26, 26, S - 26, S - 26), fill=(70, 6, 4, 235), outline=GOLD_DARK, width=8)
    d.ellipse((34, 34, S - 34, S - 34), outline=(120, 20, 12, 255), width=3)
    return img, d


def shaded(d, shape, box, **kw):
    """A gold shape with a darker copy offset under it (a little depth)."""
    x0, y0, x1, y1 = box
    getattr(d, shape)((x0 + 4, y0 + 6, x1 + 4, y1 + 6), fill=GOLD_DARK, **kw)
    getattr(d, shape)(box, fill=GOLD, **kw)


def insta_kill():
    img, d = base()
    shaded(d, 'ellipse', (70, 52, 186, 160))                       # cranium
    shaded(d, 'rounded_rectangle', (88, 130, 168, 196), radius=14)  # jaw
    for x in (84, 136):
        d.ellipse((x, 98, x + 36, 136), fill=INK)                  # eyes
        d.ellipse((x + 12, 110, x + 24, 122), fill=RED)
    d.polygon([(128, 136), (118, 156), (138, 156)], fill=INK)      # nose
    for i in range(4):
        d.rectangle((98 + i * 16, 168, 108 + i * 16, 186), fill=(250, 240, 210))  # teeth
    d.arc((86, 60, 160, 120), 200, 260, fill=GOLD_LIGHT, width=6)  # shine
    return img


def double_points():
    img, d = base()
    w = 20
    for (a, b) in (((64, 84), (116, 172)), ((116, 84), (64, 172))):  # x
        d.line((a[0] + 4, a[1] + 6, b[0] + 4, b[1] + 6), fill=GOLD_DARK, width=w)
        d.line((a, b), fill=GOLD, width=w)
    # 2
    pts = [(140, 104), (150, 84), (176, 78), (196, 96), (192, 118), (144, 168), (198, 168)]
    d.line([(x + 4, y + 6) for x, y in pts], fill=GOLD_DARK, width=w, joint='curve')
    d.line(pts, fill=GOLD, width=w, joint='curve')
    d.line((150, 86, 174, 80), fill=GOLD_LIGHT, width=5)
    return img


def fire_sale():
    img, d = base()
    tag = [(128, 54), (178, 92), (178, 196), (78, 196), (78, 92)]
    d.polygon([(x + 4, y + 6) for x, y in tag], fill=GOLD_DARK)
    d.polygon(tag, fill=GOLD)
    d.ellipse((118, 74, 138, 94), fill=INK)                        # hole
    d.line((128, 30, 128, 76), fill=(250, 240, 210), width=5)      # string
    # $
    d.arc((100, 106, 156, 146), 90, 360, fill=RED, width=12)
    d.arc((100, 140, 156, 180), 270, 180, fill=RED, width=12)
    d.line((128, 98, 128, 190), fill=RED, width=8)
    return img


def save(name, img):
    os.makedirs(OUT, exist_ok=True)
    img.resize((64, 64), Image.LANCZOS).save(os.path.join(OUT, 'powerup_%s.png' % name))


if __name__ == '__main__':
    for name, fn in (('insta_kill', insta_kill), ('double_points', double_points), ('fire_sale', fire_sale)):
        save(name, fn())
    print('wrote 3 icons to', os.path.normpath(OUT))
