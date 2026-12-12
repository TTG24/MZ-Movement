"""The twelve arena zombie skins. The first five: 1940s soldiers long dead, in dark worn-out uniforms, the skin grey-green and
rotting with dark veins, sores and bone showing through. Plain uniforms on purpose: no badges, insignia or flags. The other
seven (LOOKS, below): the rest of the dead, each with its own skin tone, bloodier and more torn, flesh gone in patches.

Usage: python -I tools/models/zombie_skins.py <out dir>   -> zombie_1.png .. zombie_12.png (64x64)

Layout: the vanilla 64x64 humanoid one (what mz_zombie.bbmodel's UVs use): head (0,0), hat layer (32,0), body (16,16),
right arm (40,16) and right leg (0,16); the model mirrors the arm and leg for the left side. Rows on an arm or a leg run
from the shoulder / hip (0) down to the hand / sole (11): mz_zombie cuts them at 6 (elbow / knee) and 10 (hand / foot).

  1 rifleman   tunic with four pockets, belt and ammo pouches, side cap, puttees over the boots
  2 greatcoat  long coat to the knees, two rows of buttons, steel helmet
  3 officer    darker tunic, cross strap, peaked cap, breeches and tall boots
  4 torn       tunic ripped open on the ribs and a gut wound, sleeves torn off, bare head with patchy hair
  5 bandaged   helmet with chin strap, a bandage over one eye, scarf, rolled-up sleeves
  6 labcoat    a scientist: stained lab coat to the knees, shirt and tie, blood down the front, wire glasses (pale, waxy)
  7 worker     a factory hand: oily coveralls, rolled sleeves, flat cap, belly torn open, work boots (jaundiced)
  8 civilian   a man in his brown suit and hat, tie, the shoulder ripped open (blue-grey, drowned-looking)
  9 dress      a woman in a faded print dress, long matted hair, laddered stockings, a bite on the arm (pale)
 10 gasmask    a soldier in helmet and gas mask (the eyes glow through the lenses), webbing, gaiters, shot through
 11 charred    burnt black, the skin split to the red, clothes burnt to scraps, ribs and cheekbones bare
 12 farmer     straw hat with holes, plaid shirt rolled to the elbow, denim bib overalls, mud to the shins
"""
import os, struct, sys, zlib

W = H = 64

# ------------------------------------------------------------------------------------------------------------- colour


def noise(x, y, s=0):
    """0..1, the same for the same pixel (every skin is the same each time it is made)."""
    n = (x * 374761393 + y * 668265263 + s * 1442695041) & 0xFFFFFFFF
    n = ((n ^ (n >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((n ^ (n >> 16)) & 0xFFFF) / 65535.0


def shade(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c[:3]) + (c[3] if len(c) > 3 else 255,)


def mix(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3)) + (255,)


def grain(c, x, y, s, amount=0.12):
    return shade(c, 1 - amount / 2 + amount * noise(x, y, s))


CLEAR = (0, 0, 0, 0)
FLESH = (98, 106, 86)
FLESH_DARK = (66, 72, 58)
BRUISE = (88, 74, 90)
VEIN = (52, 46, 72)
SORE = (104, 38, 34)
RAW = (128, 28, 30)
BONE = (196, 188, 158)
BONE_DARK = (150, 140, 112)
TOOTH = (206, 196, 160)
SOCKET = (20, 16, 18)
MOUTH = (44, 14, 16)
HAIR = (34, 30, 26)
BLOOD = (84, 16, 18)
DIRT = (62, 56, 44)
# Skin tones (flesh, its dark blotches, bruising, veins): the old grey-green, and the newer looks' own
TONES = {
    'grey': (FLESH, FLESH_DARK, BRUISE, VEIN),
    'pale': ((116, 120, 110), (82, 86, 78), (98, 86, 106), (62, 56, 86)),       # waxy, not long dead
    'yellow': ((110, 102, 68), (76, 68, 44), (94, 72, 60), (58, 46, 40)),       # jaundiced, gone off
    'livid': ((88, 98, 102), (60, 68, 72), (82, 70, 98), (44, 46, 74)),         # blue-grey, drowned-looking
    'char': ((44, 36, 32), (24, 20, 18), (62, 36, 30), (58, 24, 20)),           # burnt black, cracked to the red
}

# ------------------------------------------------------------------------------------------------------------- layout


class Box:
    """One body part's box in the texture: w x h x d at (u, v)."""

    def __init__(self, name, u, v, w, h, d):
        self.name, self.u, self.v, self.w, self.h, self.d = name, u, v, w, h, d

    def texels(self):
        """(x, y, face, col, row, face width) for every texel; row is down the part on the sides, col across the face
        from its left as seen from outside."""
        u, v, w, h, d = self.u, self.v, self.w, self.h, self.d
        sides = (('east', u, d), ('north', u + d, w), ('west', u + d + w, d), ('south', u + 2 * d + w, w))
        for face, x0, fw in sides:
            for col in range(fw):
                for row in range(h):
                    yield x0 + col, v + d + row, face, col, row, fw
        for face, x0 in (('up', u + d), ('down', u + d + w)):
            for col in range(w):
                for row in range(d):
                    yield x0 + col, v + row, face, col, row, w


HEAD = Box('head', 0, 0, 8, 8, 8)
HAT = Box('hat', 32, 0, 8, 8, 8)
BODY = Box('body', 16, 16, 8, 12, 4)
ARM = Box('arm', 40, 16, 4, 12, 4)
LEG = Box('leg', 0, 16, 4, 12, 4)


# --------------------------------------------------------------------------------------------------------- the dead


def skin(x, y, s, rot=0.0, tone=None):
    """Rotting skin: grey-green, blotched dark and purple, with sores; rot 0..1 makes it worse. tone: one of TONES (the
    grey-green when left out)."""
    flesh_c, dark_c, bruise_c, _ = tone or TONES['grey']
    n = noise(x, y, s)
    m = noise(x // 2, y // 2, s + 7)
    c = grain(flesh_c, x, y, s, 0.18)
    if m < 0.25 + rot * 0.2:
        c = mix(c, dark_c, 0.6)
    if m > 0.86 - rot * 0.1:
        c = mix(c, bruise_c, 0.7)
    if n > 0.965 - rot * 0.04:
        c = SORE
    return c


def veins(x, y, s, density=0.5):
    """Thin dark veins: a wandering line wherever the hashed field crosses a band."""
    f = (noise(x // 3, y // 3, s + 11) + noise(x, y // 2, s + 12) * 0.35)
    return abs(f - 0.6) < 0.05 * density + 0.015


def flesh(x, y, s, rot=0.0, vein=0.6, tone=None):
    c = skin(x, y, s, rot, tone)
    if veins(x, y, s, vein):
        c = mix(c, (tone or TONES['grey'])[3], 0.8)
    return c


def cloth(base, x, y, s, wear=0.5):
    """A worn, dirty uniform: grain, darker creases, dirt and the odd blood stain or hole."""
    c = grain(base, x, y, s, 0.16)
    if noise(x, y // 2, s + 3) < 0.12:
        c = shade(c, 0.82)  # creases
    d = noise(x // 2, y // 2, s + 4)
    if d > 0.9 - wear * 0.1:
        c = mix(c, DIRT, 0.45)
    if d < 0.04 * wear:
        c = mix(c, BLOOD, 0.75)
    return c


# ------------------------------------------------------------------------------------------------------------ the face


def face(col, row, x, y, s, style, tone=None):
    """The front of the head (8x8; eyes at row 2, cols 2 and 5, where the glowing eyes sit)."""
    c = flesh(x, y, s, 0.4, 0.8, tone)
    # Sunken, dark round the eyes
    if row in (1, 2, 3) and col in (1, 2, 3, 4, 5, 6):
        c = mix(c, (tone or TONES['grey'])[2], 0.45 if row != 2 else 0.6)
    if row == 2 and col in (2, 5):
        c = SOCKET
    # Nose: gone, two holes
    if row == 4 and col in (3, 4):
        c = SOCKET if style != 'bandaged' else c
    # Lips rotted back: a row of teeth over a dark mouth
    # (the teeth are 3D, mz_zombie's upper_teeth / lower_teeth: here only the rotted lips round them)
    if row == 5 and 1 <= col <= 6:
        c = mix(MOUTH, SORE, noise(x, y, s + 30) * 0.6)
    if row == 6 and 1 <= col <= 6:
        c = mix(c, BRUISE, 0.5) if col in (1, 6) else mix(SORE, MOUTH, 0.4)
    if row == 7 and 2 <= col <= 5:
        c = mix(c, BLOOD, 0.5)
    # A cheekbone showing through on one side
    if style in ('torn', 'rifleman') and col == 6 and row in (3, 4):
        c = BONE if row == 3 else BONE_DARK
    if style == 'officer' and col == 1 and row in (3, 4):
        c = RAW if row == 4 else SORE
    return c


def head_texel(face_name, col, row, x, y, s, style, tone=None):
    if face_name == 'north':
        return face(col, row, x, y, s, style, tone)
    c = flesh(x, y, s, 0.35, 0.7, tone)
    if face_name == 'up' or (row <= 1 and face_name != 'down'):
        # Hair: thin and patchy (the hat covers it on the others)
        if noise(x, y, s + 21) > (0.45 if style == 'torn' else 0.25):
            c = grain(HAIR, x, y, s, 0.3)
        elif style == 'torn' and noise(x // 2, y // 2, s + 22) > 0.7:
            c = BONE  # skull showing
    if face_name in ('east', 'west') and row == 3 and col in (3, 4):
        c = mix(c, (tone or TONES['grey'])[1], 0.7)  # ear, rotted down
    return c


# --------------------------------------------------------------------------------------------------------- the styles

TUNIC = (50, 56, 50)
TUNIC_DARK = (38, 41, 40)
COAT = (58, 60, 56)
OFFICER = (36, 38, 42)
TROUSERS = (46, 50, 48)
LEATHER = (52, 38, 28)
BELT = (30, 28, 26)
METAL = (96, 92, 70)
BOOT = (30, 26, 24)
PUTTEE = (70, 66, 52)
HELMET = (60, 64, 58)
BANDAGE = (176, 168, 140)
SCARF = (74, 62, 52)


class Style:
    def __init__(self, name, seed):
        self.name, self.seed = name, seed

    def body(self, f, col, row, x, y, fw):
        s, n = self.seed, self.name
        if n == 'torn':
            c = cloth(TUNIC, x, y, s, 0.9)
            # Ripped open down the front: ribs, then the gut wound
            if f == 'north' and 2 <= col <= 5 and row >= 1:
                if row <= 6:
                    c = BONE if row % 2 == 0 and 2 <= col <= 5 else RAW if noise(x, y, s) < 0.4 else mix(RAW, MOUTH, 0.5)
                    if col in (2, 5) and noise(x, y, s + 1) < 0.5:
                        c = flesh(x, y, s, 0.6)
                elif row <= 9:
                    c = RAW if noise(x, y, s + 2) < 0.6 else BLOOD
            if f == 'north' and col in (1, 6) and row >= 1 and noise(x, y, s + 3) < 0.5:
                c = shade(c, 0.6)  # torn edge
            return c
        base = {'rifleman': TUNIC, 'greatcoat': COAT, 'officer': OFFICER, 'bandaged': TUNIC_DARK}[n]
        c = cloth(base, x, y, s)
        if f in ('up', 'down'):
            return flesh(x, y, s) if f == 'up' and 2 <= col <= 5 and n != 'bandaged' else c
        # Collar open at the throat: rotting neck
        if f == 'north' and row == 0 and 3 <= col <= 4:
            c = flesh(x, y, s, 0.5, 0.9)
        if n == 'bandaged' and row <= 1:
            c = cloth(SCARF, x, y, s + 5, 0.7)
        belt_row = 8
        if n == 'rifleman':
            if f == 'north' and col in (1, 6) and row in (2, 3, 9, 10):
                c = shade(c, 0.8) if row in (2, 9) else shade(c, 1.1)  # pockets
            if f == 'north' and col in (3, 4) and row in (2, 4, 6):
                c = METAL if col == 3 else c  # buttons
            if row == belt_row:
                c = grain(BELT, x, y, s, 0.2)
            if row in (6, 7) and f == 'north' and col in (0, 1, 6, 7):
                c = grain(LEATHER, x, y, s)  # ammo pouches on the belt
            if f == 'north' and col == 6 and row < belt_row:
                c = grain(LEATHER, x, y, s + 9)  # the strap of the bread bag
        elif n == 'greatcoat':
            if f == 'north' and col in (2, 5) and row in (2, 4, 6, 8, 10):
                c = METAL
            if f == 'north' and col in (3, 4) and row >= 1:
                c = shade(c, 0.85)  # where the coat closes
            if row == 0:
                c = shade(cloth(COAT, x, y, s + 6), 0.9)  # turned-up collar
            if row == belt_row - 1:
                c = grain(BELT, x, y, s, 0.2)
        elif n == 'officer':
            # Cross strap from its right shoulder to its left hip, over the belt
            if f == 'north' and abs(col - (row * 6 / 8 + 1)) < 0.6 and row < belt_row:
                c = grain(LEATHER, x, y, s)
            if f == 'south' and abs((fw - 1 - col) - (row * 6 / 8 + 1)) < 0.6 and row < belt_row:
                c = grain(LEATHER, x, y, s)
            if row == belt_row:
                c = METAL if f == 'north' and col in (3, 4) else grain(LEATHER, x, y, s + 1)
            if f == 'north' and col in (3, 4) and row in (2, 4, 6, 10):
                c = METAL if col == 4 else c
        elif n == 'bandaged':
            # Suspenders and a belt
            if f in ('north', 'south') and col in (1, 6) and 2 <= row < belt_row:
                c = grain(LEATHER, x, y, s)
            if row == belt_row:
                c = grain(BELT, x, y, s, 0.2)
        # Below the belt: the tunic's skirt, then the top of the trousers
        return c

    def arm(self, f, col, row, x, y, fw):
        s, n = self.seed, self.name
        sleeve = {'rifleman': TUNIC, 'greatcoat': COAT, 'officer': OFFICER, 'torn': TUNIC, 'bandaged': TUNIC_DARK}[n]
        end = {'rifleman': 9, 'greatcoat': 10, 'officer': 9, 'torn': 3, 'bandaged': 5}[n]
        if f == 'up':
            return cloth(sleeve, x, y, s)
        if f == 'down' or row >= 10:
            # Hands: bony, the fingertips worn to the bone
            c = flesh(x, y, s, 0.6, 1.0)
            if f == 'down' and noise(x, y, s + 4) < 0.4:
                c = BONE_DARK
            if row == 11 and noise(x, y, s + 4) < 0.5:
                c = BONE
            return c
        if row < end:
            c = cloth(sleeve, x, y, s)
            if row == end - 1:
                c = shade(c, 0.75 if n != 'bandaged' else 1.15)  # cuff, or the roll of a rolled sleeve
            return c
        # Bare forearm (and upper arm where the sleeve is torn off): veins and sores
        c = flesh(x, y, s, 0.5, 1.3)
        if n == 'torn' and row == end and noise(x, y, s + 8) < 0.6:
            c = shade(cloth(sleeve, x, y, s), 0.7)  # ragged edge of the sleeve
        if n == 'torn' and f == 'east' and 5 <= row <= 7 and col in (1, 2):
            c = RAW if row != 6 else BONE  # a bite down to the bone
        return c

    def leg(self, f, col, row, x, y, fw):
        s, n = self.seed, self.name
        if f == 'down':
            return grain(BOOT, x, y, s, 0.3)
        if n == 'greatcoat' and row <= 5:
            c = cloth(COAT, x, y, s + 2)
            return shade(c, 0.8) if row == 5 else c  # the coat's hem
        if n == 'officer':
            if row >= 6:
                c = grain(BOOT, x, y, s, 0.25)
                return shade(c, 1.35) if row == 6 else c  # tall boots, the top caught by the light
            c = cloth((54, 52, 46), x, y, s + 2)  # breeches
            return shade(c, 1.08) if f in ('east', 'west') and row in (2, 3) else c
        if row >= 10:
            c = grain(BOOT, x, y, s, 0.25)
            if n == 'torn' and f == 'north' and row == 10 and col == 1:
                c = flesh(x, y, s, 0.8)  # a toe through the boot
            return c
        if n == 'rifleman' and row >= 7:
            c = grain(PUTTEE, x, y, s + 3, 0.2)
            return shade(c, 0.85) if row % 2 == 0 else c  # wound round in bands
        c = cloth(TROUSERS if n != 'bandaged' else (42, 44, 40), x, y, s + 2, 0.8 if n == 'torn' else 0.5)
        if n == 'torn' and f == 'north' and 4 <= row <= 6 and col in (1, 2):
            c = flesh(x, y, s, 0.7) if row != 5 else RAW  # torn knee
        if n == 'bandaged' and f == 'east' and row in (2, 3):
            c = grain(BANDAGE, x, y, s, 0.2) if noise(x, y, s + 5) > 0.2 else BLOOD  # field dressing on the thigh
        return c

    def hat(self, f, col, row, x, y, fw):
        """The hat layer (drawn a little bigger than the head): caps, helmets, the bandage."""
        s, n = self.seed, self.name
        if n == 'rifleman':
            # Side cap: a narrow cap over the top, front to back
            if f == 'up':
                return cloth(TUNIC, x, y, s + 9) if 2 <= col <= 5 else CLEAR
            if f in ('north', 'south') and row == 0 and 2 <= col <= 5:
                return cloth(TUNIC, x, y, s + 9)
            if f in ('east', 'west') and row in (0, 1):
                return cloth(TUNIC, x, y, s + 9) if row == 0 or 1 <= col <= 6 else CLEAR
            return CLEAR
        if n in ('greatcoat', 'bandaged'):
            # Steel helmet: covers the top and down to the brow / ears, a darker rim
            if f == 'up':
                return grain(HELMET, x, y, s + 9, 0.14)
            if f == 'down':
                return CLEAR
            if row <= 1:
                c = grain(HELMET, x, y, s + 9, 0.14)
                if noise(x, y, s + 10) < 0.08:
                    c = shade(c, 0.7)  # dents and rust
                return shade(c, 0.75) if row == 1 else c
            if n == 'greatcoat' and f in ('east', 'west', 'south') and row == 2:
                return shade(grain(HELMET, x, y, s + 9), 0.7)  # the flare over the neck
            if n == 'bandaged':
                if f in ('east', 'west') and col in (3, 4) and 2 <= row <= 6:
                    return grain(LEATHER, x, y, s)  # chin strap
                if f == 'north' and row == 2 and 0 <= col <= 3:
                    return grain(BANDAGE, x, y, s, 0.2)  # bandage over its right eye
                if f in ('north', 'east', 'west', 'south') and row == 3 and (f != 'north' or col <= 4):
                    c = grain(BANDAGE, x, y, s + 1, 0.2)
                    return mix(c, BLOOD, 0.7) if noise(x, y, s + 2) < 0.2 else c
            return CLEAR
        if n == 'officer':
            # Peaked cap: a crown wider than the head, a band, the peak over the eyes
            if f == 'up':
                return cloth(OFFICER, x, y, s + 9)
            if f == 'down':
                return CLEAR
            if row == 0:
                return cloth(OFFICER, x, y, s + 9)
            if row == 1:
                return grain((22, 22, 24), x, y, s + 9, 0.2)  # the band
            if f == 'north' and row == 2:
                return shade(grain(BOOT, x, y, s), 1.3)  # the peak, shiny leather
            return CLEAR
        return CLEAR


STYLES = [Style('rifleman', 11), Style('greatcoat', 23), Style('officer', 37), Style('torn', 41), Style('bandaged', 53)]


# ------------------------------------------------------------------------------------------------------ the newer looks
# Not all soldiers: whoever else the dead were (a scientist, a factory hand, a man in his suit, a woman in her dress, a
# farmer), a soldier in his gas mask, and one burnt black. Each has its own skin tone (TONES), and they are worse off than
# the first five: more blood, more torn, patches of flesh gone.

LABCOAT = (150, 146, 132)
SHIRT = (112, 118, 122)
TIE = (66, 30, 30)
COVERALL = (58, 66, 78)
OIL = (28, 28, 30)
SUIT = (64, 52, 42)
SHIRT_WHITE = (138, 134, 118)
NAVY = (34, 38, 54)
FEDORA = (46, 42, 40)
DRESS = (84, 66, 78)
DRESS_DOT = (120, 104, 96)
LACE = (150, 144, 128)
HAIR_LONG = (60, 40, 30)
STOCKING = (92, 80, 70)
JACKET = (54, 58, 46)
WEBBING = (80, 74, 56)
RUBBER = (38, 40, 36)
LENS = (26, 34, 32)
CHARRED_CLOTH = (32, 27, 24)
STRAW = (146, 124, 78)
PLAID_RED = (100, 36, 32)
PLAID_DARK = (38, 28, 28)
DENIM = (52, 62, 84)
BOOT_BROWN = (58, 40, 28)


def gone(x, y, s, chance):
    """A patch of flesh rotted or torn away: raw meat, darker in the middle, bone at the bottom of the deepest; None where
    it is still there."""
    m = noise(x // 2, y // 2, s + 40)
    if m > chance:
        return None
    if m < chance * 0.25:
        return BONE if noise(x, y, s + 41) < 0.6 else BONE_DARK
    return RAW if noise(x, y, s + 42) < 0.55 else mix(RAW, MOUTH, 0.55)


def bloodied(c, x, y, s, amount):
    """Blood soaked in and run down (streaks follow the rows down the part)."""
    run = noise(x, y // 3, s + 43)
    if run < amount * 0.12:
        return mix(c, BLOOD, 0.85)
    if noise(x // 2, y // 2, s + 44) < amount * 0.12:
        return mix(c, BLOOD, 0.6)
    return c


class Look:
    """One of the newer looks: a skin tone and its own head, hat, body, arms and legs (same texel arguments as Style's)."""
    name = ''
    tone_name = 'grey'
    rot = 0.5
    blood = 0.4

    def __init__(self, seed):
        self.seed = seed
        self.tone = TONES[self.tone_name]

    def flesh(self, x, y, rot=None, vein=0.8):
        return flesh(x, y, self.seed, self.rot if rot is None else rot, vein, self.tone)

    def cloth(self, base, x, y, salt=0, wear=0.6):
        return bloodied(cloth(base, x, y, self.seed + salt, wear), x, y, self.seed + salt, self.blood)

    def bare(self, x, y, chance=0.12):
        """Bare skin with the odd patch gone."""
        g = gone(x, y, self.seed, chance)
        return g if g else self.flesh(x, y)

    def head(self, f, col, row, x, y, fw):
        c = head_texel(f, col, row, x, y, self.seed, self.name, self.tone)
        if f != 'north':
            g = gone(x, y, self.seed + 1, 0.10)
            if g and row >= 2:
                c = g
        return c

    def hat(self, f, col, row, x, y, fw):
        return CLEAR

    def hand(self, f, col, row, x, y):
        """Hands: bony, the fingertips worn to the bone."""
        c = self.flesh(x, y, 0.6, 1.0)
        if f == 'down' and noise(x, y, self.seed + 4) < 0.4:
            c = BONE_DARK
        if row == 11 and noise(x, y, self.seed + 4) < 0.5:
            c = BONE
        return c

    def sleeve_arm(self, f, col, row, x, y, sleeve, end, roll=False, salt=0):
        """A sleeve down to `end` (its last row the cuff, or the roll of a rolled sleeve), bare forearm, then the hand."""
        if f == 'up':
            return self.cloth(sleeve, x, y, salt)
        if f == 'down' or row >= 10:
            return self.hand(f, col, row, x, y)
        if row < end:
            c = self.cloth(sleeve, x, y, salt)
            return shade(c, 1.15 if roll else 0.75) if row == end - 1 else c
        return self.bare(x, y, 0.16)


class LabCoat(Look):
    """A scientist: stained lab coat to the knees over shirt and tie, blood down the front, cracked glasses."""
    name, tone_name, blood = 'labcoat', 'pale', 0.55

    def head(self, f, col, row, x, y, fw):
        c = Look.head(self, f, col, row, x, y, fw)
        if f == 'up' or (row <= 1 and f in ('east', 'west', 'south')):
            # Balding: a fringe of grey hair round the back and sides, the crown bare and blotched
            bald = f == 'up' and 2 <= col <= 5 and 1 <= row <= 6
            c = self.flesh(x, y, 0.6) if bald or noise(x, y, self.seed + 21) < 0.35 else grain((92, 90, 86), x, y, self.seed, 0.3)
        if f == 'north' and row == 6 and 2 <= col <= 5:
            c = mix(c, BLOOD, 0.8)
        return c

    def hat(self, f, col, row, x, y, fw):
        # Round glasses: a dark wire frame round each eye (the eyes glow through), one lens gone; the arms back to the ears
        frame = grain((26, 24, 22), x, y, self.seed, 0.2)
        if f == 'north':
            if row == 2 and col in (1, 3, 4, 6):
                return frame
            if row in (1, 3) and col in (2, 5):
                return frame
            if row == 2 and col == 2:
                return CLEAR  # the eye shows through
            return CLEAR
        if f in ('east', 'west') and row == 2 and col >= 4:
            return frame
        return CLEAR

    def body(self, f, col, row, x, y, fw):
        if f in ('up', 'down'):
            return self.flesh(x, y) if f == 'up' and 3 <= col <= 4 else self.cloth(LABCOAT, x, y, 0, 0.9)
        c = self.cloth(LABCOAT, x, y, 0, 0.9)
        if f == 'north':
            if 3 <= col <= 4:
                c = self.cloth(SHIRT, x, y, 3)  # open down the front
                if row <= 7 and (col == 3 or row in (1, 2)) and row >= 1:
                    c = grain(TIE, x, y, self.seed, 0.2)
                if row == 0:
                    c = self.flesh(x, y)
            if col in (2, 5) and row <= 3:
                c = shade(c, 0.8)  # lapels
            if col == 6 and row == 3:
                c = grain((30, 30, 40), x, y, self.seed)  # pens in the breast pocket
            if col in (5, 6) and row == 4:
                c = shade(c, 0.85)
            # The blood that ran from its mouth, soaked down the front
            if 2 <= col <= 5 and row <= 6 and noise(x, y // 2, self.seed + 50) < 0.45 - row * 0.06:
                c = mix(c, BLOOD, 0.85)
        if f == 'west' and 3 <= row <= 8:
            g = gone(x, y, self.seed + 2, 0.45)  # torn open over the ribs on its left side
            if g:
                c = BONE if row % 2 == 0 and g in (BONE, BONE_DARK) else g
        return c

    def arm(self, f, col, row, x, y, fw):
        c = self.sleeve_arm(f, col, row, x, y, LABCOAT, 10)
        if f != 'up' and row in (8, 9) and noise(x, y, self.seed + 6) < 0.5:
            c = mix(c, BLOOD, 0.8)  # bloody cuffs
        return c

    def leg(self, f, col, row, x, y, fw):
        if f == 'down':
            return grain(BOOT, x, y, self.seed, 0.3)
        if row <= 5:
            c = self.cloth(LABCOAT, x, y, 2, 0.9)
            return shade(c, 0.8) if row == 5 else c  # the coat's hem
        if row >= 10:
            return grain((24, 22, 22), x, y, self.seed, 0.25)  # shoes
        return self.cloth((48, 48, 52), x, y, 4)


class Worker(Look):
    """A factory hand: oil-stained coveralls zipped to the throat, sleeves rolled, flat cap, his belly torn open."""
    name, tone_name, blood = 'worker', 'yellow', 0.35

    def hat(self, f, col, row, x, y, fw):
        cap = grain((52, 50, 46), x, y, self.seed + 9, 0.2)
        if f == 'up':
            return cap
        if f == 'down':
            return CLEAR
        if row == 0:
            return cap
        if f == 'north' and row == 1:
            return shade(cap, 0.7)  # the peak
        return CLEAR

    def body(self, f, col, row, x, y, fw):
        c = self.cloth(COVERALL, x, y)
        if noise(x // 2, y // 2, self.seed + 30) > 0.8:
            c = mix(c, OIL, 0.6)  # oil
        if f in ('up', 'down'):
            return c
        if f == 'north':
            if col in (3, 4) and row <= 10:
                c = shade(c, 0.85) if col == 4 else grain(METAL, x, y, self.seed, 0.3) if row % 2 == 0 else c  # zip
            if col in (1, 2) and row in (2, 3):
                c = shade(c, 0.85 if row == 2 else 1.1)  # chest pocket
            if row == 0:
                c = shade(c, 0.8)  # collar
            # Torn open across the belly: the guts
            if 5 <= row <= 8 and 4 <= col <= 7:
                g = gone(x, y, self.seed + 3, 0.7)
                if g:
                    c = g if g not in (BONE, BONE_DARK) else mix(RAW, SORE, 0.5)
        if row == 8:
            c = shade(c, 0.8)  # the waist
        return c

    def arm(self, f, col, row, x, y, fw):
        c = self.sleeve_arm(f, col, row, x, y, COVERALL, 5, roll=True)
        if f == 'east' and 7 <= row <= 9 and col in (1, 2):
            c = RAW if row != 8 else BONE  # bitten to the bone
        return c

    def leg(self, f, col, row, x, y, fw):
        if f == 'down':
            return grain(BOOT_BROWN, x, y, self.seed, 0.3)
        if row >= 9:
            c = grain(BOOT_BROWN, x, y, self.seed, 0.25)
            return shade(c, 1.2) if row == 9 else c  # work boots, the laced tops
        c = self.cloth(COVERALL, x, y, 2)
        if f == 'north' and row in (5, 6):
            c = shade(c, 1.15)  # knees worn pale
        if noise(x // 2, y // 2, self.seed + 31) > 0.85:
            c = mix(c, OIL, 0.5)
        return c


class Civilian(Look):
    """A man in his suit and hat: jacket ripped at the shoulder, shirt dark with blood, drowned-blue skin."""
    name, tone_name, blood = 'civilian', 'livid', 0.4

    def hat(self, f, col, row, x, y, fw):
        felt = grain(FEDORA, x, y, self.seed + 9, 0.14)
        if f == 'up':
            # the crown, pinched in along the middle
            return shade(felt, 0.8) if 3 <= col <= 4 else felt
        if f == 'down':
            return CLEAR
        if row == 0:
            return felt
        if row == 1:
            return grain((20, 20, 22), x, y, self.seed, 0.2)  # the band
        if f in ('north', 'south') and row == 2:
            return shade(felt, 0.75)  # the brim, turned down front and back
        return CLEAR

    def body(self, f, col, row, x, y, fw):
        c = self.cloth(SUIT, x, y)
        if f in ('up', 'down'):
            return self.flesh(x, y) if f == 'up' and 3 <= col <= 4 else c
        if f == 'north':
            if 2 <= col <= 5 and row <= 6 and (col in (3, 4) or row <= 2):
                c = self.cloth(SHIRT_WHITE, x, y, 3, 0.9)  # the shirt, in the jacket's V
                c = bloodied(c, x, y, self.seed + 7, 0.9)
                if col in (3, 4) and 1 <= row <= 6 and (col == 4 or row <= 2):
                    c = grain(NAVY, x, y, self.seed, 0.2)  # tie
                if row == 0 and col in (3, 4):
                    c = self.flesh(x, y)
            if col in (2, 5) and row in (3, 4, 5, 6):
                c = shade(c, 0.75)  # lapels
            if col == 5 and row in (8, 10):
                c = grain(METAL, x, y, self.seed, 0.2)  # buttons
        # Ripped at its right shoulder, the flesh under it chewed
        if f == 'east' and row <= 3:
            g = gone(x, y, self.seed + 5, 0.6)
            if g:
                c = g
        return c

    def arm(self, f, col, row, x, y, fw):
        if f != 'up' and row == 9:
            return self.cloth(SHIRT_WHITE, x, y, 3, 0.9)  # shirt cuff
        return self.sleeve_arm(f, col, row, x, y, SUIT, 9)

    def leg(self, f, col, row, x, y, fw):
        if f == 'down':
            return grain((26, 22, 20), x, y, self.seed, 0.3)
        if row >= 10:
            c = grain((30, 24, 22), x, y, self.seed, 0.25)
            return shade(c, 1.4) if row == 10 and f == 'north' else c  # shoes, a dull shine on the toe
        c = self.cloth(shade(SUIT, 0.9), x, y, 2)
        if f == 'north' and col == 1:
            c = shade(c, 1.1)  # the crease
        return c


class Dress(Look):
    """A woman in a faded print dress: long matted hair, stockings laddered, a bite on her arm."""
    name, tone_name, blood = 'dress', 'pale', 0.45

    def hat(self, f, col, row, x, y, fw):
        hair = grain(HAIR_LONG, x, y, self.seed + 9, 0.35)
        if noise(x, y, self.seed + 21) < 0.08:
            return CLEAR  # torn out in clumps
        if f == 'up':
            return hair
        if f == 'down':
            return CLEAR
        if f == 'south':
            return hair  # down the back
        if f in ('east', 'west'):
            # down the sides, behind the face
            return hair if (row <= 1 or (col <= 4 if f == 'east' else col >= 3)) else CLEAR
        if f == 'north':
            # parted fringe, strands hanging down by the face
            if row == 0 and col not in (3, 4):
                return hair
            if col in (0, 7) and row <= 5:
                return hair
        return CLEAR

    def dress(self, x, y, salt=0):
        c = self.cloth(DRESS, x, y, salt, 0.7)
        if (x + 2 * y) % 5 == 0 and noise(x, y, self.seed + 32) < 0.7:
            c = grain(DRESS_DOT, x, y, self.seed, 0.2)  # the faded flower print
        return c

    def body(self, f, col, row, x, y, fw):
        if f in ('up', 'down'):
            return self.flesh(x, y) if f == 'up' and 2 <= col <= 5 else self.dress(x, y)
        c = self.dress(x, y)
        if f == 'north':
            if row == 0 and 2 <= col <= 5:
                c = grain(LACE, x, y, self.seed, 0.2) if col in (2, 5) else self.flesh(x, y)  # lace collar, the throat
            if row == 1 and col in (3, 4):
                c = self.flesh(x, y)
        if row == 7:
            c = shade(c, 0.7)  # a thin belt at the waist
        if f == 'east' and 2 <= row <= 7:
            g = gone(x, y, self.seed + 6, 0.5)  # torn through at the side
            if g:
                c = g
        return c

    def arm(self, f, col, row, x, y, fw):
        if f == 'up' or (row <= 2 and f != 'down'):
            c = self.dress(x, y, 1)
            return shade(c, 0.8) if row == 2 else c  # short puffed sleeves
        if f == 'down' or row >= 10:
            return self.hand(f, col, row, x, y)
        c = self.bare(x, y, 0.1)
        if f == 'north' and 5 <= row <= 6 and col in (1, 2):
            c = RAW if (row + col) % 2 else MOUTH  # a bite
        return c

    def leg(self, f, col, row, x, y, fw):
        if f == 'down':
            return grain((40, 30, 28), x, y, self.seed, 0.3)
        if row <= 5:
            c = self.dress(x, y, 2)
            return shade(c, 0.75) if row == 5 else c  # the hem
        if row >= 10:
            return grain((40, 30, 28), x, y, self.seed, 0.25)  # shoes
        # Stockings, laddered: bare bruised leg through the runs
        c = grain(STOCKING, x, y, self.seed + 2, 0.2)
        if noise(x, y // 3, self.seed + 33) < 0.3:
            c = self.flesh(x, y, 0.7)
        return c


class GasMask(Look):
    """A soldier in his gas mask: helmet, round lenses (the eyes glow behind them), webbing, gaiters."""
    name, tone_name, blood = 'gasmask', 'grey', 0.4

    def hat(self, f, col, row, x, y, fw):
        if f == 'up':
            return grain(HELMET, x, y, self.seed + 9, 0.14)
        if f == 'down':
            return CLEAR
        if row <= 1:
            c = grain(HELMET, x, y, self.seed + 9, 0.14)
            if noise(x, y, self.seed + 10) < 0.1:
                c = shade(c, 0.7)
            return shade(c, 0.75) if row == 1 else c
        rubber = grain(RUBBER, x, y, self.seed + 11, 0.18)
        if f == 'north':
            if row == 2 and col in (2, 5):
                return CLEAR  # behind the lens: the eye glows through
            if row in (1, 2, 3) and col in (1, 2, 3, 4, 5, 6) and (row == 2 or col in (2, 5)):
                return grain(METAL, x, y, self.seed, 0.25) if col in (1, 3, 4, 6) else shade(LENS + (255,), 1.0)
            if row in (5, 6) and col in (3, 4):
                return grain(METAL, x, y, self.seed + 12, 0.3) if row == 6 else shade(grain(METAL, x, y, self.seed), 0.7)  # filter
            if row >= 3:
                return rubber
            return CLEAR
        if f in ('east', 'west') and row in (3, 4) and 2 <= col <= 6:
            return grain(WEBBING, x, y, self.seed, 0.2)  # the straps
        if f == 'south' and row == 3:
            return grain(WEBBING, x, y, self.seed, 0.2)
        return CLEAR

    def body(self, f, col, row, x, y, fw):
        c = self.cloth(JACKET, x, y)
        if f in ('up', 'down'):
            return c
        if f in ('north', 'south') and col in (1, 6) and row < 8:
            c = grain(WEBBING, x, y, self.seed, 0.2)  # webbing straps
        if row == 8:
            c = grain(WEBBING, x, y, self.seed + 1, 0.2)
        if f == 'north' and row in (6, 7) and col in (2, 5):
            c = grain(shade(WEBBING, 0.8), x, y, self.seed, 0.2)  # pouches
        if f == 'west' and 7 <= row <= 10:
            c = grain((64, 66, 52), x, y, self.seed + 2, 0.2)  # the mask's bag on its hip
        if f == 'north' and 2 <= row <= 5 and 2 <= col <= 5:
            g = gone(x, y, self.seed + 4, 0.35)  # shot through the chest
            if g:
                c = g
        return c

    def arm(self, f, col, row, x, y, fw):
        return self.sleeve_arm(f, col, row, x, y, JACKET, 10)

    def leg(self, f, col, row, x, y, fw):
        if f == 'down':
            return grain(BOOT, x, y, self.seed, 0.3)
        if row >= 10:
            return grain(BOOT, x, y, self.seed, 0.25)
        if row >= 7:
            c = grain((86, 80, 62), x, y, self.seed + 3, 0.2)
            return shade(c, 0.8) if col in (0, fw - 1) else c  # canvas gaiters, buckled at the side
        return self.cloth((50, 52, 44), x, y, 2)


class Charred(Look):
    """Burnt black: skin split to the red underneath, the clothes burnt down to scraps, bald, teeth bared."""
    name, tone_name, rot, blood = 'charred', 'char', 0.3, 0.1

    def burnt(self, x, y, salt=0):
        c = self.flesh(x, y)
        n = noise(x, y // 2, self.seed + 60 + salt)
        if n < 0.06:
            c = mix(RAW, (120, 40, 20), 0.4)  # split open
        elif n > 0.93:
            c = shade(BONE_DARK, 0.7)  # scorched bone
        elif noise(x, y, self.seed + 61) > 0.85:
            c = (70, 62, 56, 255)  # ash
        return c

    def head(self, f, col, row, x, y, fw):
        if f == 'north':
            c = face(col, row, x, y, self.seed, self.name, self.tone)
            if col in (1, 6) and row in (3, 4):
                c = BONE_DARK if row == 4 else BONE  # cheekbones burnt bare
            return c
        return self.burnt(x, y, 1)

    def scraps(self, base, x, y):
        """What is left of the clothes: scorched scraps, None where burnt away."""
        if noise(x // 2, y // 2, self.seed + 62) < 0.45:
            return None
        c = grain(base, x, y, self.seed, 0.3)
        return shade(c, 0.6) if noise(x, y, self.seed + 63) < 0.3 else c

    def body(self, f, col, row, x, y, fw):
        c = self.scraps(CHARRED_CLOTH, x, y)
        if c is None or f == 'north' and 1 <= row <= 5 and 2 <= col <= 5:
            c = self.burnt(x, y)
            if f == 'north' and 1 <= row <= 5 and 2 <= col <= 5 and row % 2 == 1:
                c = shade(BONE_DARK, 0.8)  # the ribs
        return c

    def arm(self, f, col, row, x, y, fw):
        if f == 'down' or row >= 10:
            c = self.hand(f, col, row, x, y)
            return shade(c, 0.45)
        return self.burnt(x, y, 2)

    def leg(self, f, col, row, x, y, fw):
        if f == 'down' or row >= 10:
            return grain((22, 18, 16), x, y, self.seed, 0.3)  # boots melted on
        c = self.scraps((36, 32, 28), x, y) if row <= 7 else None
        return c if c else self.burnt(x, y, 3)


class Farmer(Look):
    """A farmer: straw hat with holes in it, plaid shirt with the sleeves rolled, denim bib overalls, mud."""
    name, tone_name, rot, blood = 'farmer', 'yellow', 0.7, 0.35

    def hat(self, f, col, row, x, y, fw):
        straw = grain(STRAW, x, y, self.seed + 9, 0.3)
        if (x + y) % 2 == 0:
            straw = shade(straw, 0.85)  # the weave
        if noise(x, y, self.seed + 13) < 0.1 or f == 'down':
            return CLEAR  # holes
        if f == 'up':
            return straw
        if row == 0:
            return straw
        if row == 1:
            return grain((70, 40, 30), x, y, self.seed, 0.2)  # band
        if row == 2:
            return shade(straw, 0.8)  # wide brim, all round
        return CLEAR

    def plaid(self, x, y, col, row):
        dark = col % 4 == 1 or row % 4 == 2
        c = grain(PLAID_DARK if dark else PLAID_RED, x, y, self.seed + 5, 0.2)
        if col % 4 == 1 and row % 4 == 2:
            c = shade(c, 0.7)
        return bloodied(c, x, y, self.seed + 5, self.blood)

    def body(self, f, col, row, x, y, fw):
        if f in ('up', 'down'):
            return self.plaid(x, y, col, row)
        c = self.plaid(x, y, col, row)
        bib = f == 'north' and 1 <= col <= 6 and row >= 3
        strap = f in ('north', 'south') and col in (1, 6) and row < 3
        if bib or strap or row >= 8 or (f == 'south' and row >= 6):
            c = self.cloth(DENIM, x, y, 2)
            if f == 'north' and row == 3 and col in (1, 6):
                c = grain(METAL, x, y, self.seed, 0.2)  # the buttons on the straps
            if f == 'north' and row in (4, 5) and 3 <= col <= 4:
                c = shade(c, 0.85 if row == 4 else 1.1)  # bib pocket
        if f == 'north' and row == 0 and col in (3, 4):
            c = self.flesh(x, y)
        return c

    def arm(self, f, col, row, x, y, fw):
        if f == 'up' or (row < 6 and f != 'down'):
            c = self.plaid(x, y, col, row)
            return shade(c, 1.15) if row == 5 else c  # rolled to the elbow
        if f == 'down' or row >= 10:
            return self.hand(f, col, row, x, y)
        return self.bare(x, y, 0.2)

    def leg(self, f, col, row, x, y, fw):
        if f == 'down':
            return grain(BOOT_BROWN, x, y, self.seed, 0.3)
        if row >= 10:
            return grain(BOOT_BROWN, x, y, self.seed, 0.25)
        c = self.cloth(DENIM, x, y, 3)
        if row >= 8 and noise(x, y, self.seed + 34) < 0.6:
            c = mix(c, DIRT, 0.7)  # caked in mud
        if f == 'north' and 5 <= row <= 6 and col in (1, 2):
            g = gone(x, y, self.seed + 7, 0.8)  # torn through at the knee
            if g:
                c = g
        return c


LOOKS = [LabCoat(61), Worker(67), Civilian(71), Dress(79), GasMask(83), Charred(89), Farmer(97)]

# Every look, in order: zombie_1..12 (the mod's ZombieModel.LOOKS and MZMovementPlugin's ZombieModelHook.LOOKS count them)
ALL = STYLES + LOOKS


def paint(style):
    px = [[CLEAR] * W for _ in range(H)]
    for x, y, f, col, row, fw in HEAD.texels():
        own = getattr(style, 'head', None)
        px[y][x] = own(f, col, row, x, y, fw) if own else head_texel(f, col, row, x, y, style.seed, style.name)
    for x, y, f, col, row, fw in HAT.texels():
        px[y][x] = style.hat(f, col, row, x, y, fw)
    for x, y, f, col, row, fw in BODY.texels():
        px[y][x] = style.body(f, col, row, x, y, fw)
    for x, y, f, col, row, fw in ARM.texels():
        px[y][x] = style.arm(f, col, row, x, y, fw)
    for x, y, f, col, row, fw in LEG.texels():
        px[y][x] = style.leg(f, col, row, x, y, fw)
    return px


def png(px):
    raw = b''.join(b'\0' + b''.join(bytes(tuple(c[:3]) + (c[3] if len(c) > 3 else 255,)) for c in row) for row in px)

    def chunk(kind, data):
        return struct.pack('>I', len(data)) + kind + data + struct.pack('>I', zlib.crc32(kind + data) & 0xffffffff)
    return (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', W, H, 8, 6, 0, 0, 0))
            + chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b''))


def skins():
    """[(name, png bytes)] for skins 1..12."""
    return [(st.name, png(paint(st))) for st in ALL]


if __name__ == '__main__':
    out = sys.argv[1]
    for i, (name, data) in enumerate(skins(), 1):
        p = os.path.join(out, 'zombie_%d.png' % i)
        with open(p, 'wb') as f:
            f.write(data)
        print('wrote', p, '(%s)' % name)
