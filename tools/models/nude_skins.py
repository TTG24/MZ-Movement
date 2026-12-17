#!/usr/bin/env python
# Nude test skins for the squirt (/e squirt) and other body work: 64x64 slim-layout skins painted bare, so the female
# figure (BodyRig) draws the whole body naked, vulva included.
#
# Painted per face of the standard unwrap with smooth shading instead of flat blocks:
#   head 0..31 x 0..15 (face 8..15 x 8..15), torso 16..39 x 16..31 (front 20..27 x 20..27, back 28..35,
#   sides 16..19 / 36..39, top 20..27 x 16..19, bottom 20..27 x 28..31), right arm 40..55 x 16..31,
#   left arm 32..47 x 48..63, right leg 0..15 x 16..31, left leg 16..31 x 48..63.
# Every pixel of every used block is opaque and the shading runs the same way on neighbouring faces, so nothing
# shows a transparent gap or a hard seam on the body. The vulva is painted on the torso front's bottom rows AND
# the torso's bottom face (the seat, which tilts up-forward when sitting) so it reads from the front, from below
# and from between the spread thighs; the groin crease and the inner-thigh shade run into it.
# Output: src/main/resources/assets/tacticalmovement/textures/entity/nude_slim.png (and _wide.png).
import os
from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), "..", "..", "src", "main", "resources", "assets",
                   "tacticalmovement", "textures", "entity")

SKIN = (236, 190, 140)
SKIN_HI = (246, 204, 158)
SHADE = (204, 152, 104)
DEEP = (176, 124, 82)
HAIR = (86, 56, 38)
HAIR_D = (60, 38, 24)
LIP = (206, 110, 110)
BLUSH = (228, 162, 132)
NIP = (206, 138, 118)
PUBI = (104, 68, 48)
VULVA = (214, 130, 142)
VULVA_D = (178, 100, 112)
WHITE = (250, 250, 250)
IRIS = (72, 112, 160)


def mix(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


# One continuous gradient across the hip seam: the torso front runs SKIN_HI (its top) down to SEAM at its bottom row,
# which is exactly the legs' top colour; the legs ease from SEAM down to LEG_END. The torso's bottom cap paints onto
# the same v28-32 region (PartMesh.capUv), so front, seat and thighs are one surface.
SEAM = mix(SKIN_HI, SHADE, 0.78)
LEG_END = mix(SEAM, SHADE, 0.55)


def px(im, x, y, c):
    im.putpixel((x, y), c + (255,))


def rect(im, x0, x1, y0, y1, c):
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            px(im, x, y, c)


def shade_v(im, x0, x1, y0, y1, top=SKIN_HI, bot=SHADE):
    """A vertical gradient across the rows (lighter at the top of the limb, deeper at the far end)."""
    n = max(1, y1 - y0)
    for y in range(y0, y1 + 1):
        c = mix(top, bot, (y - y0) / n)
        for x in range(x0, x1 + 1):
            px(im, x, y, c)


def shade_block(im, x0, x1, y0, y1, base=SKIN):
    """A flat block with the outer columns a touch deeper (the sides of a limb catch less light)."""
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            c = base
            if x == x0 or x == x1:
                c = mix(base, SHADE, 0.45)
            elif x == x0 + 1 or x == x1 - 1:
                c = mix(base, SHADE, 0.18)
            px(im, x, y, c)


def build(slim: bool) -> Image.Image:
    im = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    aw = 3 if slim else 4  # arm width

    # ---- head: skin all over, hair as a bob ----
    shade_block(im, 0, 31, 0, 15)
    rect(im, 0, 31, 0, 6, HAIR)                 # top of head
    rect(im, 0, 6, 7, 15, HAIR)                 # right side, down past the ear
    rect(im, 24, 31, 7, 15, HAIR)               # left side
    rect(im, 7, 23, 0, 6, HAIR)                 # top, blended
    rect(im, 24, 31, 7, 15, HAIR)
    rect(im, 0, 23, 12, 15, HAIR)               # back of head, long
    rect(im, 8, 23, 7, 9, HAIR_D)               # fringe shadow under the fringe
    rect(im, 8, 15, 8, 8, HAIR)                 # fringe across the brow
    # face (8..15 x 8..15)
    for x in (9, 10):
        px(im, x, 11, WHITE)
    px(im, 10, 11, IRIS)
    px(im, 9, 12, mix(WHITE, BLUSH, 0.5))
    for x in (13, 14):
        px(im, x, 11, WHITE)
    px(im, 13, 11, IRIS)
    px(im, 14, 12, mix(WHITE, BLUSH, 0.5))
    rect(im, 9, 10, 10, 10, HAIR_D)             # brows
    rect(im, 13, 14, 10, 10, HAIR_D)
    px(im, 11, 12, SHADE)                       # nose
    px(im, 12, 12, SHADE)
    px(im, 11, 13, DEEP)
    rect(im, 8, 9, 13, 13, BLUSH)               # cheeks
    rect(im, 14, 15, 13, 13, BLUSH)
    rect(im, 11, 12, 14, 14, LIP)               # mouth
    px(im, 11, 15, SHADE)                       # chin
    px(im, 16, 12, HAIR)                        # hair falling past the cheek
    px(im, 15, 12, HAIR)

    # ---- torso ----
    shade_block(im, 16, 39, 16, 31)
    shade_v(im, 20, 27, 16, 19, SKIN_HI, SKIN)          # top: shoulders lit
    shade_v(im, 20, 27, 20, 32, SKIN_HI, SEAM)          # front: rows 0..12 and, running on under them (v28-32), the seat
    shade_v(im, 28, 35, 20, 32, SHADE, DEEP)            # back: the seat's shadow, running on under the hips
    shade_v(im, 16, 19, 20, 32, mix(SKIN_HI, SHADE, 0.35), SEAM)   # sides
    shade_v(im, 36, 39, 20, 32, mix(SKIN_HI, SHADE, 0.35), SEAM)
    # breasts: fullness shading + nipples (front rows 21..25)
    rect(im, 20, 22, 22, 24, mix(SKIN, SHADE, 0.35))
    rect(im, 25, 27, 22, 24, mix(SKIN, SHADE, 0.35))
    px(im, 21, 23, NIP)
    px(im, 22, 23, NIP)
    px(im, 25, 23, NIP)
    px(im, 26, 23, NIP)
    px(im, 21, 24, mix(SHADE, DEEP, 0.3))
    px(im, 26, 24, mix(SHADE, DEEP, 0.3))
    rect(im, 23, 24, 20, 21, mix(SKIN, SHADE, 0.25))   # sternum shade
    # waist + navel
    rect(im, 20, 20, 25, 27, mix(SKIN, SHADE, 0.4))
    rect(im, 27, 27, 25, 27, mix(SKIN, SHADE, 0.4))
    px(im, 23, 26, DEEP)
    px(im, 24, 26, DEEP)
    # groin: the crease into the legs, the pubic mound's shadow, then the vulva as two lips either side of the centre
    # line with the slit between them and the clitoris at the slit's top -- painted only (no 3D vulva on main: the
    # geometry is the torso's flat front carried on by BodyRig's crotch web, the paint carries the look)
    rect(im, 21, 26, 27, 27, mix(SKIN, SHADE, 0.5))
    rect(im, 22, 25, 27, 28, PUBI)
    rect(im, 22, 25, 28, 28, mix(PUBI, VULVA_D, 0.5))
    rect(im, 22, 23, 29, 31, VULVA)
    rect(im, 24, 25, 29, 31, VULVA)
    rect(im, 22, 22, 29, 31, VULVA_D)
    rect(im, 25, 25, 29, 31, VULVA_D)
    px(im, 23, 29, mix(VULVA, DEEP, 0.35))
    px(im, 24, 29, mix(VULVA, DEEP, 0.35))
    px(im, 23, 31, VULVA_D)
    px(im, 24, 31, VULVA_D)
    # long hair over the back
    rect(im, 28, 35, 16, 24, HAIR)
    rect(im, 29, 34, 25, 26, HAIR_D)

    # ---- arms ----
    shade_v(im, 40, 55, 16, 31, SKIN_HI, SHADE)
    shade_v(im, 32, 47, 48, 63, SKIN_HI, SHADE)
    # elbow crease + hands
    rect(im, 40, 40 + aw + 7, 22, 22, mix(SKIN, DEEP, 0.35))
    rect(im, 32, 32 + aw + 7, 54, 54, mix(SKIN, DEEP, 0.35))
    rect(im, 40 + aw + 1, 40 + aw + 1 + aw - 1, 29, 31, SHADE)
    rect(im, 32 + aw + 1, 32 + aw + 1 + aw - 1, 61, 63, SHADE)
    px(im, 40 + aw + 2, 30, DEEP)
    px(im, 32 + aw + 2, 62, DEEP)
    # the fingers: the strip the hand's finger block and thumb sample (u 40.., v 24.8 + d + rows), a deeper skin than the
    # arm with the grooves between the four ridges (x 41, 43, 45, 47) darker still; and the strip below the arm block the
    # caps and the left hand's fingers run onto
    shade_v(im, 40, 47, 26, 30, mix(SHADE, DEEP, 0.15), DEEP)
    for x in (41, 43, 45, 47):
        rect(im, x, x, 26, 30, mix(DEEP, (128, 84, 56), 0.55))
    shade_v(im, 40, 47, 32, 35, mix(DEEP, SHADE, 0.4), DEEP)
    for x in (41, 43, 45, 47):
        rect(im, x, x, 32, 35, mix(DEEP, (128, 84, 56), 0.4))

    # ---- legs ----
    # the tops' caps flat skin (they meet the torso's underside), then one gradient with the torso front: SEAM at the
    # hip (where the torso front ends) easing to LEG_END down the thigh, on every face so the corners run clean
    rect(im, 0, 15, 16, 19, SKIN_HI)
    shade_v(im, 0, 15, 20, 31, SEAM, LEG_END)
    rect(im, 16, 31, 48, 51, SKIN_HI)
    shade_v(im, 16, 31, 52, 63, SEAM, LEG_END)
    # knee crease + feet
    rect(im, 0, 15, 24, 24, mix(SKIN, DEEP, 0.3))
    rect(im, 16, 31, 56, 56, mix(SKIN, DEEP, 0.3))
    rect(im, 4, 7, 29, 31, SHADE)
    rect(im, 20, 23, 61, 63, SHADE)
    rect(im, 4, 7, 31, 31, DEEP)
    rect(im, 20, 23, 63, 63, DEEP)
    # inner thigh shade running down from the groin onto the leg fronts' tops (over the gradient), and the vulva's lips
    # carried on down the inner side (the geometry runs on; a tint so the paint follows it)
    rect(im, 2, 5, 16, 17, mix(SKIN, SHADE, 0.4))
    rect(im, 18, 21, 48, 49, mix(SKIN, SHADE, 0.4))
    rect(im, 4, 5, 20, 23, mix(VULVA_D, SEAM, 0.7))
    rect(im, 22, 23, 52, 55, mix(VULVA_D, SEAM, 0.7))
    return im


def main():
    os.makedirs(OUT, exist_ok=True)
    for name, slim in (("nude_slim", True), ("nude_wide", False)):
        p = os.path.normpath(os.path.join(OUT, name + ".png"))
        im = build(slim)
        # nothing transparent on the figure: every pixel of every used block opaque
        for x0, x1, y0, y1 in ((0, 31, 0, 15), (16, 39, 16, 31), (40, 55, 16, 31), (32, 47, 48, 63),
                               (0, 15, 16, 31), (16, 31, 48, 63), (40, 47, 32, 35)):
            for y in range(y0, y1 + 1):
                for x in range(x0, x1 + 1):
                    assert im.getpixel((x, y))[3] == 255, (name, x, y)
        im.save(p)
        print("wrote", p)


if __name__ == "__main__":
    main()
