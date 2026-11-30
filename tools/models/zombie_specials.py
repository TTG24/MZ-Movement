"""The special zombies: the same jointed body as mz_zombie (the same bones, so every one of its animations plays on them),
each with its own look, extra parts and a few animations of its own. zombie_body.py builds them (--specials).

  screamer  gaunt, pale and half naked, ribs and spine showing, a swollen green throat sac and long black claws.
            Its own: scream (rears back, arms out, the sac swelling; alerts the zombies round it) and spit (a glob of
            bile at a player within 5 blocks). Never sprints.
  giant     a big scarred brute (drawn 1.2x by both renderers: the mod scales it, BetterModel's tracker does), bulked out:
            a heavy torso, thick arms and fists, an iron pauldron on its left shoulder, iron bracers. Its own walk (a slow,
            heavy, swaying stomp), idle (heaving breaths) and attack (both fists raised overhead and slammed down).
            Never sprints.
  soldier   an ordinary zombie in armour: steel helmet, gas mask, chest and back plates, shoulder and knee guards. Uses the
            ordinary animations (it can sprint).

Textures: the 64x64 humanoid layout of the ordinary skins (zombie_skins.py) for the body; the extra parts are solid-ish
4x4 swatches in the unused bottom half (y 32..63).
"""
import math
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import zombie_skins as S  # noqa: E402
import zombie_anims as A  # noqa: E402

KINDS = ('screamer', 'giant', 'soldier')
# How much bigger each is drawn (the mod's ZombieModel.KIND_SCALE and TacticalMovementPlugin's ZombieModelHook keep these)
SCALE = {'screamer': 1.0, 'giant': 1.2, 'soldier': 1.0}

# ------------------------------------------------------------------------------------------------------------ swatches
# Swatch n: 4x4 pixels at (n % 16 * 4, 32 + n // 16 * 4).
PALE = (150, 152, 128)
PALE_DARK = (112, 114, 96)
SAC = (156, 178, 58)
SAC_DARK = (104, 128, 38)
NAIL = (34, 28, 26)
RAG = (88, 82, 66)
GSKIN = (86, 94, 78)
GSKIN_DARK = (62, 68, 56)
STITCH = (36, 26, 26)
SCAR = (132, 84, 80)
IRON = (82, 84, 88)
IRON_DARK = (52, 54, 58)
RUST = (112, 68, 40)
STEEL = (86, 92, 86)
STEEL_DARK = (58, 62, 60)
RUBBER = (38, 38, 36)
LENS = (40, 52, 46)
WEBBING = (92, 84, 60)

SWATCHES = {
    # name: (slot, colour, grain)
    'sac': (0, SAC, 0.22), 'sac_dark': (1, SAC_DARK, 0.2), 'nail': (2, NAIL, 0.2), 'bone': (3, S.BONE, 0.12),
    'iron': (4, IRON, 0.16), 'iron_dark': (5, IRON_DARK, 0.16), 'rust': (6, RUST, 0.25), 'leather': (7, S.LEATHER, 0.2),
    'steel': (8, STEEL, 0.14), 'steel_dark': (9, STEEL_DARK, 0.14), 'rubber': (10, RUBBER, 0.12), 'lens': (11, LENS, 0.1),
    'webbing': (12, WEBBING, 0.18), 'gskin': (13, GSKIN, 0.18), 'pale': (14, PALE, 0.16),
}


def sw(name):
    """The UV (64-pixel units) of a swatch, inset half a pixel."""
    slot = SWATCHES[name][0]
    x, y = slot % 16 * 4, 32 + slot // 16 * 4
    return (x + 0.5, y + 0.5, x + 3.5, y + 3.5)


def paint_swatches(px, seed):
    for name, (slot, colour, amount) in SWATCHES.items():
        x0, y0 = slot % 16 * 4, 32 + slot // 16 * 4
        for y in range(y0, y0 + 4):
            for x in range(x0, x0 + 4):
                c = S.grain(colour + (255,), x, y, seed, amount)
                if name in ('iron', 'iron_dark') and S.noise(x, y, seed + 3) < 0.12:
                    c = S.mix(c, RUST, 0.6)  # rust spots
                px[y][x] = c


# --------------------------------------------------------------------------------------------------------------- skins

def pale(x, y, s, rot=0.3):
    """The screamer's skin: sickly pale yellow-grey, dark veins standing out."""
    c = S.grain(PALE + (255,), x, y, s, 0.16)
    m = S.noise(x // 2, y // 2, s + 7)
    if m < 0.1 + rot * 0.08:
        c = S.mix(c, PALE_DARK, 0.45)
    if m > 0.94:
        c = S.mix(c, S.BRUISE, 0.4)
    if S.veins(x, y, s, 0.8):
        c = S.mix(c, S.VEIN, 0.6)
    if S.noise(x, y, s) > 0.975:
        c = S.SORE
    return c


def gskin(x, y, s):
    """The giant's skin: dark grey-green, scarred."""
    c = S.grain(GSKIN + (255,), x, y, s, 0.2)
    m = S.noise(x // 2, y // 2, s + 7)
    if m < 0.3:
        c = S.mix(c, GSKIN_DARK, 0.6)
    if m > 0.92:
        c = S.mix(c, SCAR, 0.5)
    if S.veins(x, y, s, 0.4):
        c = S.mix(c, S.VEIN, 0.6)
    return c


class Screamer:
    seed = 71

    def head(self, f, col, row, x, y):
        s = self.seed
        if f == 'north':
            c = pale(x, y, s, 0.5)
            if row in (1, 2, 3) and 1 <= col <= 6:
                c = S.mix(c, S.BRUISE, 0.55)  # sunken, dark round the eyes
            if row == 2 and col in (2, 5):
                c = S.SOCKET
            if row == 3 and col in (3, 4):
                c = S.SOCKET  # the nose gone
            # A wide, torn mouth from cheek to cheek
            if row >= 4 and 0 <= col <= 7:
                c = S.MOUTH if row in (5, 6) else S.mix(S.SORE, S.MOUTH, S.noise(x, y, s + 3) * 0.5)
                if row == 4 and col in (0, 7):
                    c = S.RAW
            return c
        c = pale(x, y, s, 0.4)
        if f == 'up' or (row <= 1 and f != 'down'):
            if S.noise(x, y, s + 21) > 0.72:
                c = S.grain(S.HAIR + (255,), x, y, s, 0.3)  # a few lank strands
        if f in ('east', 'west') and row == 3 and col in (3, 4):
            c = S.mix(c, S.SORE, 0.6)  # ears rotted to holes
        return c

    def hat(self, f, col, row, x, y):
        return S.CLEAR

    def body(self, f, col, row, x, y):
        s = self.seed
        c = pale(x, y, s)
        if f == 'north':
            # The ribs, every other row, over a sunken belly
            if 1 <= row <= 6 and 1 <= col <= 6:
                c = S.BONE if row % 2 == 1 and col not in (3, 4) else S.mix(c, S.SOCKET, 0.45)
            if row in (7, 8) and 2 <= col <= 5:
                c = S.mix(c, S.BRUISE, 0.5)
        if f == 'south' and col in (3, 4) and row <= 8:
            c = S.BONE_DARK if row % 2 == 0 else S.mix(c, S.SOCKET, 0.3)  # the spine
        if row >= 9:
            c = S.cloth(RAG + (255,), x, y, s + 2, 0.9)  # a rag round the waist
            if row == 11 and S.noise(x, y, s + 4) < 0.4:
                c = S.CLEAR if f in ('north', 'south') else c
        return c

    def arm(self, f, col, row, x, y):
        s = self.seed
        c = pale(x, y, s, 0.5)
        if f == 'down' or row >= 10:
            c = S.mix(c, NAIL + (255,), 0.55) if row == 11 or f == 'down' else c  # blackened fingertips
        if f == 'east' and row in (4, 5) and col in (1, 2):
            c = S.RAW
        return c

    def leg(self, f, col, row, x, y):
        s = self.seed
        if row <= 2 and f != 'down':
            return S.cloth(RAG + (255,), x, y, s + 2, 0.9)
        c = pale(x, y, s, 0.5)
        if f == 'down' or row == 11:
            c = S.mix(c, S.DIRT, 0.6)  # bare, filthy feet
        return c


class Giant:
    seed = 83

    def head(self, f, col, row, x, y):
        s = self.seed
        c = gskin(x, y, s)
        if f == 'north':
            if row == 1 and 1 <= col <= 6:
                c = S.mix(c, S.BRUISE, 0.5)  # heavy brow
            if row == 2 and col in (2, 5):
                c = S.SOCKET
            if row == 2 and col in (1, 6):
                c = S.mix(c, S.BRUISE, 0.6)
            if row == 4 and col in (3, 4):
                c = S.SOCKET
            if row in (5, 6) and 1 <= col <= 6:
                c = S.MOUTH if row == 5 else S.mix(S.SORE, S.MOUTH, 0.4)
            if row == 0 and col in (1, 3, 5) or (col == 6 and row in (3, 4, 5, 6)):
                c = STITCH + (255,)  # stitched scars: across the brow, down a cheek
        if f in ('up', 'east', 'west', 'south') and row <= 1 or f == 'up':
            if (col + row) % 3 == 0 and S.noise(x, y, s + 9) < 0.5:
                c = STITCH + (255,)  # a stitched skull
        return c

    def hat(self, f, col, row, x, y):
        return S.CLEAR

    def body(self, f, col, row, x, y):
        s = self.seed
        c = gskin(x, y, s)
        if f in ('north', 'south'):
            # A leather harness: a strap from each shoulder crossing on the chest
            if row < 8 and (abs(col - row * 0.75) < 0.6 or abs((7 - col) - row * 0.75) < 0.6):
                c = S.grain(S.LEATHER + (255,), x, y, s, 0.2)
                if abs(col - 3.5) < 0.6 and abs(row - 4.5) < 0.6:
                    c = IRON + (255,)  # the ring where they cross
        if f == 'north' and col in (3, 4) and 8 <= row <= 8:
            pass
        if f == 'north' and row in (1, 2) and col in (0, 7):
            c = STITCH + (255,)
        if row == 9:
            c = S.grain(S.BELT + (255,), x, y, s, 0.2)
            if f == 'north' and col in (3, 4):
                c = IRON + (255,)  # buckle
        if row >= 10:
            c = S.cloth((50, 46, 40, 255), x, y, s + 3, 0.9)  # the top of its trousers
        return c

    def arm(self, f, col, row, x, y):
        s = self.seed
        c = gskin(x, y, s)
        if row == 3 and f != 'up':
            c = STITCH + (255,) if (col + x) % 2 == 0 else S.mix(c, SCAR, 0.6)  # a stitched ring round the arm
        if f == 'down' or row >= 10:
            c = S.mix(c, S.FLESH_DARK, 0.4)
        return c

    def leg(self, f, col, row, x, y):
        s = self.seed
        if row >= 8 or f == 'down':
            c = S.grain(S.BOOT + (255,), x, y, s, 0.25)
            return S.shade(c, 1.3) if row == 8 else c  # heavy boots
        c = S.cloth((50, 46, 40, 255), x, y, s + 3, 0.9)
        if f == 'north' and row in (4, 5) and col in (1, 2):
            c = gskin(x, y, s) if row == 4 else S.RAW  # ripped at the knee
        return c


SOLDIER_STYLE = S.Style('rifleman', 61)


class Soldier:
    """The rifleman's uniform (zombie_skins), with no cap: the helmet is a part of its own."""
    seed = 61

    def head(self, f, col, row, x, y):
        return S.head_texel(f, col, row, x, y, self.seed, 'rifleman')

    def hat(self, f, col, row, x, y):
        return S.CLEAR

    def body(self, f, col, row, x, y):
        return SOLDIER_STYLE.body(f, col, row, x, y, 8 if f in ('north', 'south') else 4)

    def arm(self, f, col, row, x, y):
        return SOLDIER_STYLE.arm(f, col, row, x, y, 4)

    def leg(self, f, col, row, x, y):
        return SOLDIER_STYLE.leg(f, col, row, x, y, 4)


PAINTERS = {'screamer': Screamer(), 'giant': Giant(), 'soldier': Soldier()}


def skin(kind):
    """The kind's 64x64 skin, PNG bytes."""
    p = PAINTERS[kind]
    px = [[S.CLEAR] * S.W for _ in range(S.H)]
    for x, y, f, col, row, fw in S.HEAD.texels():
        px[y][x] = p.head(f, col, row, x, y)
    for x, y, f, col, row, fw in S.HAT.texels():
        px[y][x] = p.hat(f, col, row, x, y)
    for x, y, f, col, row, fw in S.BODY.texels():
        px[y][x] = p.body(f, col, row, x, y)
    for x, y, f, col, row, fw in S.ARM.texels():
        px[y][x] = p.arm(f, col, row, x, y)
    for x, y, f, col, row, fw in S.LEG.texels():
        px[y][x] = p.leg(f, col, row, x, y)
    paint_swatches(px, p.seed)
    return S.png(px)


# ------------------------------------------------------------------------------------------------------------ geometry

def bones(kind):
    """Bones the kind adds to mz_zombie's: name -> (pivot, parent)."""
    if kind == 'screamer':
        return {'sac': ((0, 23.6, -2.2), 'chest')}  # the throat sac, swelling when it screams
    return {}


def _side(el):
    """'right' (+x) or 'left' for an arm or leg cube, from where it is."""
    return 'right' if (el['from'][0] + el['to'][0]) / 2 > 0 else 'left'


def _shift(el, dx):
    el['from'][0] += dx
    el['to'][0] += dx


def geometry(kind, elements, add, cube, solid):
    """Reshapes the ordinary body for the kind and adds its parts. solid(uv) -> faces in texture 0."""
    def part(bone, name, frm, to, swatch, inflate=0.0):
        add(bone, cube(name, list(frm), list(to), solid(sw(swatch)), inflate=inflate))

    if kind == 'screamer':
        # Thin: the body, arms and legs drawn in; a longer chin
        for el in elements:
            n = el['name']
            if n in ('abdomen', 'chest'):
                el['inflate'] = -0.6
            elif n in ('arm', 'forearm', 'thigh', 'shin'):
                el['inflate'] = -0.45
            elif n == 'jaw':
                el['from'][1] -= 0.8
        # The throat sac, bulging under the jaw
        part('sac', 'sac', (-2.6, 22.2, -4.6), (2.6, 25.2, -1.0), 'sac')
        part('sac', 'sac_vein', (-0.4, 22.0, -4.8), (0.4, 25.0, -4.4), 'sac_dark')
        # The spine standing out along the back
        part('chest', 'spine', (-0.5, 17.5, 1.6), (0.5, 23.5, 2.4), 'bone')
        part('torso', 'spine_low', (-0.5, 12.5, 1.6), (0.5, 17.5, 2.3), 'bone')
        # Long black claws under each hand
        for x0 in (4, -8):
            for i in range(3):
                x = x0 + 0.5 + i * 1.2
                part(('right' if x0 > 0 else 'left') + '_hand', 'claw', (x, 9.6, -1.7), (x + 0.6, 12.0, -0.9), 'nail')
    elif kind == 'giant':
        for el in elements:
            n = el['name']
            if n in ('abdomen', 'chest'):
                el['inflate'] = 1.1
            elif n in ('arm', 'forearm'):
                el['inflate'] = 0.85
                _shift(el, 1.6 if _side(el) == 'right' else -1.6)
            elif n == 'hand':
                el['inflate'] = 1.25
                _shift(el, 1.6 if _side(el) == 'right' else -1.6)
            elif n in ('thigh', 'shin', 'foot', 'stump'):
                el['inflate'] = 0.6 if n != 'stump' else 0.55
                _shift(el, 0.6 if _side(el) == 'right' else -0.6)
        # An iron pauldron on its left shoulder, with a ridge
        part('left_arm', 'pauldron', (-11.2, 20.4, -3.6), (-3.8, 25.4, 3.6), 'iron')
        part('left_arm', 'pauldron_ridge', (-10.2, 25.4, -0.8), (-5.0, 26.4, 0.8), 'iron_dark')
        part('left_arm', 'pauldron_rim', (-11.4, 20.0, -3.8), (-3.6, 20.6, 3.8), 'rust')
        # Iron bracers on both forearms
        for sx, x0 in ((1, 4), (-1, -8)):
            x0 += 1.6 * sx
            part(('right' if sx > 0 else 'left') + '_forearm', 'bracer', (x0 - 1.1, 13.8, -3.1), (x0 + 5.1, 16.6, 3.1), 'iron')
        # A chain-link collar
        part('chest', 'collar', (-4.4, 23.6, -3.4), (4.4, 24.8, 3.4), 'iron_dark')
    elif kind == 'soldier':
        # Steel helmet: dome, brim and the flare over the neck
        part('hi_head', 'helmet', (-4.7, 30.4, -4.7), (4.7, 32.4, 4.7), 'steel')
        part('hi_head', 'helmet_top', (-3.9, 32.4, -3.9), (3.9, 33.4, 3.9), 'steel')
        part('hi_head', 'helmet_brim', (-5.3, 30.0, -5.3), (5.3, 30.6, 5.3), 'steel_dark')
        part('hi_head', 'helmet_flare', (-5.0, 28.0, 3.9), (5.0, 30.2, 5.2), 'steel_dark')
        # Gas mask over the mouth and nose, its filter canister, the strap round the head
        part('hi_head', 'mask', (-4.15, 22.8, -4.9), (4.15, 28.6, -3.6), 'rubber')
        part('hi_head', 'mask_side', (-4.15, 22.8, -3.6), (4.15, 24.2, 3.0), 'rubber')
        part('hi_head', 'filter', (-1.3, 23.0, -6.4), (1.3, 25.8, -4.9), 'steel_dark')
        part('hi_head', 'mask_strap', (-4.3, 27.6, -4.0), (4.3, 28.4, 4.3), 'rubber')
        # Chest and back plates, a plate over the belly, webbing
        part('chest', 'chest_plate', (-4.6, 17.8, -2.9), (4.6, 23.6, -2.0), 'steel')
        part('chest', 'back_plate', (-4.6, 17.8, 2.0), (4.6, 23.6, 2.8), 'steel_dark')
        part('torso', 'belly_plate', (-4.2, 13.4, -2.7), (4.2, 17.4, -2.0), 'steel')
        part('torso', 'belt', (-4.4, 12.0, -2.5), (4.4, 13.2, 2.5), 'webbing')
        part('torso', 'pouch_r', (1.6, 12.2, -3.1), (3.6, 14.0, -2.4), 'leather')
        part('torso', 'pouch_l', (-3.6, 12.2, -3.1), (-1.6, 14.0, -2.4), 'leather')
        # Shoulder and knee guards
        for side, x0 in (('right', 4), ('left', -8)):
            part(side + '_arm', 'shoulder_guard', (x0 - 0.5, 21.0, -2.6), (x0 + 4.5, 24.6, 2.6), 'steel')
            part(side + '_arm', 'shoulder_rim', (x0 - 0.7, 20.6, -2.8), (x0 + 4.7, 21.2, 2.8), 'steel_dark')
        for side, x0 in (('right', -0.1), ('left', -3.9)):
            part(side + '_shin', 'knee_guard', (x0 - 0.3, 4.4, -2.7), (x0 + 4.3, 6.8, -2.0), 'steel')


# ---------------------------------------------------------------------------------------------------------- animations
GIANT = A.style(lean=(0.30, 0.42, 0.42), roll=(0.05, 0.16, 0.16), twist=(0.16, 0.16), idle_arms=(0.02, 0.04),
                walk_arms=((-0.06, 0.50), (-0.04, -0.50)), arm_out=((0.22, -0.22), (0.26, -0.26), (0.26, -0.26)),
                walk_arm_in=(0.0, 0.0), legs=((0.75, 0.75), 0.75), knee=((0.40, 0.40), 0.40), head=(0.15, 0.10, 0.10),
                idle_head_roll=0.04, twitch=0.0, elbow=(0.25, 0.0), jaw=(0.18, 0.04))
# A second style: one fist dragging low, a lurch to its heavy side
GIANT_2 = A.style(**dict(GIANT, walk_arms=((0.05, 0.65), (-0.35, -0.35)), roll=(0.05, 0.22, 0.22), stagger=0.06,
                         lean=(0.34, 0.50, 0.50)))
SCREAMER = A.style(lean=(0.40, 0.48, 0.62), idle_arms=(-0.55, -0.45), walk_arms=((-0.85, 0.35), (-0.75, -0.35)),
                   arm_out=((0.18, -0.18), (0.14, -0.14), (0.30, -0.30)), head=(0.05, 0.0, -0.30), twitch=0.45,
                   jaw=(0.30, 0.12), flail=0.06, idle_head_roll=0.22)
SCREAMER_2 = A.style(**dict(SCREAMER, head_loll=0.28, twitch=0.2, idle_arms=(-0.25, -0.70), stagger=0.10))

SCREAM_LEN, SPIT_LEN, SMASH_LEN = 1.8, 0.7, 0.75


def _keys(fn, length, step):
    """Like zombie_body.sample (kept here so this module doesn't import zombie_body)."""
    frames = {}
    n = max(1, round(length / step))
    for i in range(n + 1):
        s = length * i / n
        for bone, ch in fn(s).items():
            for k, v in ch.items():
                frames.setdefault((bone, k), []).append((round(s, 4), tuple(round(a, 3) for a in v)))
    return frames


def _env(s, rise, hold, fall, length):
    """0 -> 1 over rise, held, back to 0 over the last fall seconds (smoothed)."""
    if s < rise:
        return A.smooth(s / rise)
    if s > length - fall:
        return A.smooth((length - s) / fall)
    return 1.0


def _blend(base, over, k):
    """base pose with the channels of `over` blended in by k."""
    out = {b: dict(v) for b, v in base.items()}
    for b, chans in over.items():
        for ch, v in chans.items():
            a = out.get(b, {}).get(ch, (1, 1, 1) if ch == 'scale' else (0, 0, 0))
            out.setdefault(b, {})[ch] = tuple(x + (y - x) * k for x, y in zip(a, v))
    return out


def scream_fn(s):
    """Rears back, arms flung out, head thrown back and jaw wide, the throat sac swelling; it shakes as it screams."""
    base = A.stand_pose(0, 0, 0, SCREAMER)
    k = _env(s, 0.35, 1.05, 0.4, SCREAM_LEN)
    shake = math.sin(s * 70) * 2.5 * k * (1 if 0.35 < s < 1.4 else 0)
    over = {
        'torso': {'rot': (12 + shake * 0.3, 0, 0)},
        'chest': {'rot': (18, 0, shake * 0.4)},
        'hi_head': {'rot': (50 + shake, shake * 0.6, 0)},
        'jaw': {'rot': (48, 0, 0)},
        'right_arm': {'rot': (40, 0, 75)}, 'left_arm': {'rot': (40, 0, -75)},
        'right_forearm': {'rot': (20, 0, 0)}, 'left_forearm': {'rot': (20, 0, 0)},
        'right_hand': {'rot': (-20, 0, 0)}, 'left_hand': {'rot': (-20, 0, 0)},
        'sac': {'scale': (1.55 + 0.1 * math.sin(s * 40), 1.45, 1.6)},
    }
    p = _blend(base, over, k)
    # the sac only swells: from its size at rest
    p['sac'] = {'scale': tuple(1 + (v - 1) * k for v in over['sac']['scale'])}
    return p


def spit_fn(s):
    """Pulls its head back, the sac bulging, then thrusts it forward, jaw wide, and spits."""
    base = A.stand_pose(0, 0, 0, SCREAMER)
    if s < 0.25:
        k = A.smooth(s / 0.25)
        over = {'hi_head': {'rot': (28, 0, 0)}, 'chest': {'rot': (12, 0, 0)}, 'jaw': {'rot': (12, 0, 0)},
                'sac': {'scale': (1.4, 1.3, 1.5)}}
    elif s < 0.4:
        k = 1.0
        f = A.smooth((s - 0.25) / 0.15)
        over = {'hi_head': {'rot': (28 - 60 * f, 0, 0)}, 'chest': {'rot': (12 - 30 * f, 0, 0)},
                'torso': {'rot': (-12 * f, 0, 0)}, 'jaw': {'rot': (12 + 40 * f, 0, 0)},
                'sac': {'scale': (1.4 - 0.4 * f, 1.3 - 0.3 * f, 1.5 - 0.5 * f)}}
    else:
        k = A.smooth((SPIT_LEN - s) / (SPIT_LEN - 0.4))
        over = {'hi_head': {'rot': (-32, 0, 0)}, 'chest': {'rot': (-18, 0, 0)}, 'torso': {'rot': (-12, 0, 0)},
                'jaw': {'rot': (52, 0, 0)}}
    p = _blend(base, over, k)
    upper = set(A.UPPER) | {'sac'}
    return {b: v for b, v in p.items() if b in upper}


def smash_fn(s):
    """Both fists raised high over its head, then slammed down in front of it."""
    base = A.stand_pose(0, 0, A.WALK_SPD, GIANT)
    u = s / SMASH_LEN
    if u < 0.5:   # raising them
        k = A.smooth(u / 0.5)
        arm, fore, lean, head = 70 + 95 * k, 10 + 30 * k, -10 * k, 15 * k
    elif u < 0.68:  # slamming them down
        k = A.smooth((u - 0.5) / 0.18)
        arm, fore, lean, head = 165 - 130 * k, 40 - 30 * k, -10 + 38 * k, 15 - 30 * k
    else:  # back up
        k = A.smooth((u - 0.68) / 0.32)
        arm, fore, lean, head = 35 - 15 * k, 10, 28 - 28 * k, -15 + 15 * k
    w = _env(s, 0.12, 0, 0.18, SMASH_LEN)
    over = {
        'right_arm': {'rot': (arm, 0, 12)}, 'left_arm': {'rot': (arm, 0, -12)},
        'right_forearm': {'rot': (fore, 0, 0)}, 'left_forearm': {'rot': (fore, 0, 0)},
        'torso': {'rot': (-lean * 0.6, 0, 0)}, 'chest': {'rot': (-lean * 0.4, 0, 0)},
        'hi_head': {'rot': (head, 0, 0)}, 'jaw': {'rot': (35 * w, 0, 0)},
    }
    p = _blend(base, over, w)
    return {b: v for b, v in p.items() if b in A.UPPER}


def animations(kind):
    """{name: (length, loop, keys, interpolation)} the kind adds, or replaces mz_zombie's with."""
    out = {}
    if kind == 'screamer':
        for i, st in enumerate((SCREAMER, SCREAMER_2, SCREAMER), 1):
            out['idle_%d' % i] = (A.IDLE_LEN, 'loop', _keys(A.idle_fn(st), A.IDLE_LEN, 0.25), 'catmullrom')
        for i, st in enumerate((SCREAMER, SCREAMER_2, SCREAMER, SCREAMER_2), 1):
            out['walk_%d' % i] = (A.WALK_LEN, 'loop', _keys(A.walk_fn(st), A.WALK_LEN, A.WALK_LEN / 16), 'catmullrom')
            # it never sprints: a fast screamer (knocked along) still only walks
            out['sprint_%d' % i] = (A.WALK_LEN, 'loop', _keys(A.walk_fn(st), A.WALK_LEN, A.WALK_LEN / 16), 'catmullrom')
        out['scream'] = (SCREAM_LEN, 'once', _keys(scream_fn, SCREAM_LEN, 0.05), 'catmullrom')
        out['spit'] = (SPIT_LEN, 'once', _keys(spit_fn, SPIT_LEN, 0.05), 'catmullrom')
    elif kind == 'giant':
        for i, st in enumerate((GIANT, GIANT_2, GIANT), 1):
            out['idle_%d' % i] = (A.IDLE_LEN, 'loop', _keys(A.idle_fn(st), A.IDLE_LEN, 0.25), 'catmullrom')
        for i, st in enumerate((GIANT, GIANT_2, GIANT, GIANT_2), 1):
            out['walk_%d' % i] = (A.WALK_LEN, 'loop', _keys(A.walk_fn(st), A.WALK_LEN, A.WALK_LEN / 16), 'catmullrom')
            out['sprint_%d' % i] = (A.WALK_LEN, 'loop', _keys(A.walk_fn(st), A.WALK_LEN, A.WALK_LEN / 16), 'catmullrom')
        out['attack'] = (SMASH_LEN, 'once', _keys(smash_fn, SMASH_LEN, SMASH_LEN / 15), 'catmullrom')
    return out
