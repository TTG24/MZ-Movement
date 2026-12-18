"""Zombie body language for mz_zombie.bbmodel: every pose and animation, sampled into keyframes by zombie_body.py.

A pose is {bone: {'rot': (x, y, z) Blockbench degrees, 'pos': (x, y, z) pixels, 'scale': (x, y, z)}}; bones or channels
left out stay at rest. Blockbench angles: X + swings an arm forward/up and tilts the head back, so X - on the torso leans
it forward. The front is north (-z), the zombie's right is +x.

Standing zombies: variant 1 of idle / walk / sprint is the original v1 animation (tools/models/reference), the others
are new styles made from the same pose function with different settings: idle_1..5, walk_1..11, sprint_1..11 (the mod's
ZombieModel and MZMovementPlugin's ZombieModelHook pick one per zombie, out of IDLE_COUNT / WALK_COUNT / SPRINT_COUNT). Crawlers (legs blown off by a grenade) lie on
their front with thigh stumps and pull themselves along with their arms.
"""
import math

D = 180.0 / math.pi
TWO_PI = 2 * math.pi
SPRINT_FROM, SPRINT_TO = 0.55, 0.80  # the mod's ZombieAnim.sprintFrom / sprintTo
STRIDE = TWO_PI / 0.6662  # walkAnimationPos per step cycle
WALK_SPD, SPRINT_SPD = 0.45, 0.90  # walkAnimationSpeed the walk / sprint loops are made at
WALK_LEN = 2 * STRIDE / WALK_SPD / 20  # two steps (the hip twist runs at half the step rate)
SPRINT_LEN = 2 * STRIDE / SPRINT_SPD / 20
IDLE_LEN = 4.5
# How many styles of each there are (the mod's ZombieModel and MZMovementPlugin's ZombieModelHook keep the same counts)
IDLE_COUNT, WALK_COUNT, SPRINT_COUNT, CRAWL_COUNT = 5, 11, 11, 5

# A dragged leg (drag_leg): how far behind it trails on average, and how far either way it is hauled (radians)
DRAG_BACK, DRAG_SWING = 0.34, 0.34

UPPER = ('torso', 'chest', 'hi_head', 'jaw', 'right_arm', 'right_forearm', 'right_hand', 'left_arm', 'left_forearm',
         'left_hand')
LEGS = ('right_leg', 'right_shin', 'right_foot', 'left_leg', 'left_shin', 'left_foot')


def smooth(x):
    x = min(1.0, max(0.0, x))
    return x * x * (3 - 2 * x)


def lerp(a, b, t):
    return a + (b - a) * t


def bb(vx, vy, vz):
    """The mod's model angles (vanilla ModelPart radians) as Blockbench degrees."""
    return (-vx * D, -vy * D, vz * D)


def add(a, b):
    return tuple(x + y for x, y in zip(a, b))


# --------------------------------------------------------------------------------------------------- standing zombies
# Settings of the standing pose. STYLE_1 is the original (v1) zombie; the variants override some of them.
STYLE_1 = {
    'lean': (0.22, 0.32, 0.62),            # idle, walk, sprint (radians forward)
    'roll': (0.05, 0.13, 0.06),            # side sway: idle, walk, sprint
    'twist': (0.10, 0.12),                 # hip twist: walk, sprint
    'idle_arms': (-0.30, -0.18),           # right, left (vanilla x: - = raised forward)
    'walk_arms': ((-1.40, 0.28), (-1.10, -0.34)),  # (base, swing * speed) right, left
    'sprint_arms': (-0.35, 1.55),          # base, thrust-stroke amplitude (opposite each other)
    'arm_out': ((0.10, -0.14), (0.05, -0.05), (0.30, -0.30)),  # arm z: idle, walk, sprint (right, left)
    'walk_arm_in': (-0.15, 0.18),
    'legs': ((1.0, 0.8), 1.35),            # walk (right, left: the left a shorter, dragging step), sprint
    'knee': ((0.28, 0.12), 0.45),          # knee lift: walk (right, left), sprint
    'head': (0.38, 0.18, -0.30),           # head drop: idle, walk, sprint (+ = looking down)
    'idle_head_roll': 0.16,
    'twitch': 0.25,
    'elbow': (0.1, 0.25),                  # elbow bend: base, + sprint
    'limp_arm': None,                      # 'right' / 'left': that arm hangs and swings loosely
    'head_loll': 0.0,                      # slow head roll side to side (radians)
    'stagger': 0.0,                        # extra side-to-side stagger while walking (radians of roll)
    'jaw': (0.12, 0.0),                    # jaw open (radians), chatter amplitude
    'flail': 0.0,                          # extra arm flailing at another rate (radians)
    'head_tilt': 0.0,                      # the head held over to one side the whole time (radians, + its left)
    'sprint_stagger': 0.0,                 # lurching from side to side while sprinting (radians of roll)
    # (walk_9..11, sprint_9..11; all off by default, so the older styles are unchanged)
    'drag_leg': None,                      # 'right' / 'left': that leg trails dead behind, the toe scraping along
    'lurch': 0.0,                          # pitching forward on every step and catching itself (radians of lean)
    'crouch': 0.0,                         # knees kept bent, the hips lowered (radians of knee bend)
    'leg_out': 0.0,                        # legs splayed wide for balance (radians)
    'arms_together': False,                # sprinting: both arms reach and pull together, like forelegs
    'body_yaw': 0.0,                       # sprinting: turned shoulder-first (radians; the head still faces ahead)
    'tuck_arm': None,                      # 'right' / 'left': that arm held folded across the chest
}


def style(**over):
    s = dict(STYLE_1)
    s.update(over)
    return s


IDLES = {
    'idle_1': STYLE_1,
    # Swaying on its feet, head lolling round, both arms hanging dead
    'idle_2': style(roll=(0.11, 0.13, 0.06), idle_arms=(-0.05, -0.02), arm_out=((0.06, -0.06), (0.05, -0.05), (0.3, -0.3)),
                    head=(0.25, 0.18, -0.30), idle_head_roll=0.0, head_loll=0.32, twitch=0.0, jaw=(0.30, 0.0)),
    # Bent right over, twitching: jerky head snaps, jaw chattering, one arm raised and trembling
    'idle_3': style(lean=(0.48, 0.32, 0.62), idle_arms=(-0.95, -0.10), head=(0.15, 0.18, -0.30), twitch=0.55,
                    jaw=(0.20, 0.10), flail=0.08),
    # Neck broken over to one side, both arms half raised and reaching, swaying slowly
    'idle_4': style(head_tilt=0.55, idle_arms=(-1.05, -0.95), roll=(0.09, 0.13, 0.06), idle_head_roll=0.0, twitch=0.15,
                    jaw=(0.35, 0.0), elbow=(0.3, 0.25)),
    # Slumped, arms dangling, jaw chattering away, the head snapping up now and then
    'idle_5': style(lean=(0.40, 0.32, 0.62), idle_arms=(0.05, 0.02), arm_out=((0.04, -0.04), (0.05, -0.05), (0.3, -0.3)),
                    head=(0.55, 0.18, -0.30), twitch=0.70, jaw=(0.15, 0.18), head_loll=0.08),
}
WALKS = {
    'walk_1': STYLE_1,
    # One arm reaching, the other hanging limp; the right leg drags instead of the left
    'walk_2': style(walk_arms=((-1.55, 0.20), (-0.10, -0.30)), limp_arm='left', legs=((0.8, 1.0), 1.35),
                    knee=((0.10, 0.30), 0.45), roll=(0.05, 0.17, 0.06), head=(0.38, 0.30, -0.30), jaw=(0.25, 0.0)),
    # Staggering drunkenly from side to side, arms low and swaying
    'walk_3': style(walk_arms=((-0.55, 0.45), (-0.45, -0.45)), stagger=0.16, roll=(0.05, 0.10, 0.06),
                    lean=(0.22, 0.20, 0.62), legs=((0.9, 0.9), 1.35), knee=((0.22, 0.22), 0.45), head_loll=0.18,
                    head=(0.38, 0.35, -0.30)),
    # Hunched low, lurching, arms swinging long and loose like an ape's
    'walk_4': style(lean=(0.22, 0.62, 0.62), walk_arms=((-0.35, 0.85), (-0.30, -0.85)), elbow=(0.05, 0.25),
                    head=(0.38, -0.25, -0.30), twist=(0.18, 0.12), legs=((1.1, 0.8), 1.35), knee=((0.35, 0.25), 0.45),
                    jaw=(0.35, 0.06)),
    # Broken neck: the head lying over on its shoulder, both arms hanging, a slow shuffle
    'walk_5': style(head_tilt=0.60, walk_arms=((-0.15, 0.30), (-0.10, -0.30)), legs=((0.75, 0.70), 1.35),
                    knee=((0.12, 0.10), 0.45), lean=(0.22, 0.26, 0.62), roll=(0.05, 0.10, 0.06), elbow=(0.02, 0.25),
                    jaw=(0.30, 0.0), head=(0.38, 0.10, -0.30)),
    # The classic: both arms held straight out in front, stiff, barely swinging, jaw working
    'walk_6': style(walk_arms=((-1.55, 0.06), (-1.50, -0.06)), elbow=(0.0, 0.25), lean=(0.22, 0.12, 0.62),
                    arm_out=((0.10, -0.14), (0.02, -0.02), (0.30, -0.30)), walk_arm_in=(-0.05, 0.05),
                    head=(0.38, 0.05, -0.30), jaw=(0.20, 0.10), roll=(0.05, 0.08, 0.06)),
    # One leg stiff and dragged: a heavy hitch on every step, rolling over onto the good side, an arm limp
    'walk_7': style(legs=((1.15, 0.70), 1.35), knee=((0.45, 0.0), 0.45), roll=(0.05, 0.24, 0.06), twist=(0.20, 0.12),
                    limp_arm='right', walk_arms=((-0.20, 0.25), (-1.25, -0.30)), lean=(0.22, 0.40, 0.62),
                    head=(0.38, 0.30, -0.30), jaw=(0.28, 0.0)),
    # Twitchy: the head snapping about, arms jerking, never quite walking straight
    'walk_8': style(twitch=0.85, flail=0.30, stagger=0.08, walk_arms=((-1.20, 0.35), (-0.90, -0.35)),
                    head=(0.38, 0.12, -0.30), jaw=(0.20, 0.16), head_loll=0.10),
    # Dragging a dead left leg behind it on its toe, hauling itself along on the right, dropping onto it every step, one
    # arm reaching
    'walk_9': style(drag_leg='left', legs=((1.25, 0.6), 1.35), knee=((0.40, 0.0), 0.45), lean=(0.22, 0.42, 0.62),
                    walk_arms=((-1.45, 0.18), (-0.25, -0.15)), arm_out=((0.10, -0.14), (0.08, -0.22), (0.30, -0.30)),
                    twist=(0.22, 0.12), head=(0.38, 0.25, -0.30), jaw=(0.30, 0.06)),
    # Hunched and crouching, pitching forward onto each step as if it would fall, arms flung forward with it
    'walk_10': style(lean=(0.22, 0.70, 0.62), lurch=0.30, crouch=0.45, walk_arms=((-0.55, 0.30), (-0.45, -0.30)),
                     elbow=(0.15, 0.25), head=(0.38, -0.15, -0.30), legs=((1.05, 0.95), 1.35), knee=((0.30, 0.25), 0.45),
                     roll=(0.05, 0.10, 0.06), jaw=(0.35, 0.10)),
    # Arms thrown out wide to the sides for balance, legs splayed, reeling from side to side, head rolling
    'walk_11': style(walk_arms=((-0.45, 0.12), (-0.40, -0.12)), arm_out=((0.10, -0.14), (1.05, -1.00), (0.30, -0.30)),
                     walk_arm_in=(0.0, 0.0), stagger=0.24, leg_out=0.12, roll=(0.05, 0.16, 0.06), lean=(0.22, 0.18, 0.62),
                     legs=((0.85, 0.80), 1.35), knee=((0.20, 0.18), 0.45), head_loll=0.30, head=(0.38, 0.20, -0.30),
                     flail=0.12, elbow=(0.02, 0.25), jaw=(0.25, 0.08)),
}
SPRINTS = {
    'sprint_1': STYLE_1,
    # Arms flung back behind it, head thrust forward
    'sprint_2': style(sprint_arms=(0.95, 0.45), arm_out=((0.10, -0.14), (0.05, -0.05), (0.18, -0.18)),
                      lean=(0.22, 0.32, 0.78), head=(0.38, 0.18, -0.55), elbow=(0.1, 0.05), jaw=(0.35, 0.0)),
    # Both arms clawing forward, reaching high, flailing
    'sprint_3': style(sprint_arms=(-1.65, 0.85), flail=0.35, lean=(0.22, 0.32, 0.50), head=(0.38, 0.18, -0.35),
                      jaw=(0.40, 0.12)),
    # Lopsided gallop: one arm clawing forward the whole time, the other thrust-stroking; uneven strides
    'sprint_4': style(sprint_arms=(-0.35, 1.55), limp_arm=None, legs=((1.0, 0.62), 1.15), knee=((0.28, 0.12), 0.60),
                      roll=(0.05, 0.13, 0.16), lean=(0.22, 0.32, 0.55), jaw=(0.30, 0.0), _claw='right'),
    # Berserk: arms windmilling wide, head thrown back, mouth wide open
    'sprint_5': style(sprint_arms=(-0.80, 1.20), flail=0.70, arm_out=((0.10, -0.14), (0.05, -0.05), (0.75, -0.75)),
                      lean=(0.22, 0.32, 0.45), head=(0.38, 0.18, -0.70), jaw=(0.55, 0.10)),
    # Bent double, running low, arms swinging loose under it, head craned up at its prey
    'sprint_6': style(lean=(0.22, 0.32, 0.85), sprint_arms=(-0.60, 0.55), arm_out=((0.10, -0.14), (0.05, -0.05), (0.12, -0.12)),
                      head=(0.38, 0.18, -0.75), elbow=(0.05, 0.0), legs=((1.0, 0.62), 1.45), knee=((0.28, 0.12), 0.65),
                      jaw=(0.30, 0.0)),
    # Lunging: both arms thrust out straight ahead, grabbing, the legs doing all the work
    'sprint_7': style(sprint_arms=(-1.50, 0.25), elbow=(0.0, 0.0), arm_out=((0.10, -0.14), (0.05, -0.05), (0.05, -0.05)),
                      lean=(0.22, 0.32, 0.55), head=(0.38, 0.18, -0.45), jaw=(0.45, 0.08), flail=0.10),
    # Reeling: lurching from side to side as it runs, arms flung about to keep its feet
    'sprint_8': style(sprint_stagger=0.22, sprint_arms=(-0.50, 1.10), flail=0.25, roll=(0.05, 0.13, 0.12),
                      arm_out=((0.10, -0.14), (0.05, -0.05), (0.45, -0.45)), lean=(0.22, 0.32, 0.58), head_loll=0.15,
                      jaw=(0.35, 0.0)),
    # Nearly on all fours: bent flat over, both arms clawing at the ground together like forelegs, knees deep, head up
    'sprint_9': style(lean=(0.22, 0.32, 1.10), arms_together=True, sprint_arms=(-1.05, 0.75), elbow=(0.2, 0.15),
                      arm_out=((0.10, -0.14), (0.05, -0.05), (0.22, -0.22)), crouch=0.35, head=(0.38, 0.18, -0.45),
                      legs=((1.0, 0.62), 1.50), knee=((0.28, 0.12), 0.80), jaw=(0.45, 0.10)),
    # Arms thrown up over its head, flailing wildly, upright, head whipping about, mouth wide
    'sprint_10': style(lean=(0.22, 0.32, 0.28), sprint_arms=(-2.80, 0.45), flail=0.65,
                       arm_out=((0.10, -0.14), (0.05, -0.05), (0.40, -0.40)), elbow=(0.05, 0.0), head=(0.38, 0.18, -0.15),
                       head_loll=0.30, sprint_stagger=0.10, roll=(0.05, 0.13, 0.10), jaw=(0.60, 0.12)),
    # A leaning charge: shoulder first, turned side-on, one arm folded across its chest, the other thrust-stroking, long strides
    'sprint_11': style(lean=(0.22, 0.32, 0.78), body_yaw=0.50, tuck_arm='right', sprint_arms=(-0.20, 1.60),
                       head=(0.38, 0.18, -0.40), legs=((1.0, 0.62), 1.55), knee=((0.28, 0.12), 0.60),
                       roll=(0.05, 0.13, 0.04), jaw=(0.30, 0.0)),
}


def stand_pose(t, pos, spd, st=STYLE_1, swing=0.0):
    """A standing zombie at one moment: t = ageInTicks, pos/spd = walkAnimationPos/Speed, swing = attack 0..1."""
    move = smooth(spd / 0.15)
    sprint = smooth((spd - SPRINT_FROM) / max(0.01, SPRINT_TO - SPRINT_FROM))
    walk_w = move * (1 - sprint)
    idle = 1 - move
    c, sn = math.cos(pos * 0.6662), math.sin(pos * 0.6662)
    half = math.sin(pos * 0.3331)  # once every two steps

    lean = lerp(lerp(st['lean'][0], st['lean'][1], walk_w), st['lean'][2], sprint)
    # A lurch: pitched forward hard as each foot lands, caught again before the next
    pitch = abs(sn) ** 3 * st['lurch'] * move
    lean += pitch
    roll = (math.sin(t * 0.06) * st['roll'][0] * idle + sn * st['roll'][1] * walk_w + sn * st['roll'][2] * sprint
            + half * st['stagger'] * walk_w + half * st['sprint_stagger'] * sprint)
    twist = half * st['twist'][0] * walk_w + c * st['twist'][1] * sprint
    drag = st['drag_leg']
    if drag:
        # rolling down onto the dead leg's side as the good one steps
        roll += (0.12 if drag == 'right' else -0.12) * abs(sn) * move

    ia = st['idle_arms']
    (wr, wra), (wl, wla) = st['walk_arms']
    sa, samp = st['sprint_arms']
    r_arm = lerp(lerp(ia[0] + math.sin(t * 0.07) * 0.06, wr + c * wra * spd, move), sa - c * samp, sprint)
    l_arm = lerp(lerp(ia[1] + math.sin(t * 0.07 + 1.7) * 0.06, wl + c * wla * spd, move), sa + c * samp, sprint)
    if st.get('_claw') == 'right':
        r_arm = lerp(r_arm, -1.7 + c * 0.25, sprint)
    if st['arms_together']:
        r_arm = l_arm = lerp(l_arm, sa - c * samp, sprint)
    if st['lurch']:
        # the arms fling forward as it pitches
        r_arm -= pitch * 1.2
        l_arm -= pitch * 1.2
    if st['flail']:
        r_arm += math.sin(t * 0.83) * st['flail']
        l_arm += math.sin(t * 0.71 + 2.0) * st['flail']
    ao = st['arm_out']
    r_z = lerp(lerp(ao[0][0], ao[1][0], move), ao[2][0], sprint)
    l_z = lerp(lerp(ao[0][1], ao[1][1], move), ao[2][1], sprint)
    r_y = lerp(0.0, st['walk_arm_in'][0], walk_w)
    l_y = lerp(0.0, st['walk_arm_in'][1], walk_w)
    bend_arms = st['elbow'][0] + st['elbow'][1] * sprint
    limp = st['limp_arm']
    if limp:
        # Hangs straight down, swinging loosely with the body
        loose = 0.05 + 0.25 * c * move
        if limp == 'right':
            r_arm, r_y, r_z = loose, 0.0, 0.08 - roll * 0.5
        else:
            l_arm, l_y, l_z = -loose, 0.0, -0.08 - roll * 0.5
    tuck = st['tuck_arm']
    if tuck:
        # Folded across the chest, the shoulder leading
        k = move
        if tuck == 'right':
            r_arm, r_y, r_z = lerp(r_arm, -0.95, k), lerp(r_y, -0.55, k), lerp(r_z, 0.05, k)
        else:
            l_arm, l_y, l_z = lerp(l_arm, -0.95, k), lerp(l_y, 0.55, k), lerp(l_z, -0.05, k)
    body_yaw = st['body_yaw'] * sprint

    tw = st['twitch']
    twitch = math.sin(t * 0.9) * smooth((math.sin(t * 0.045) - 0.92) * 12) * tw
    head_drop = lerp(lerp(st['head'][0], st['head'][1], move), st['head'][2], sprint)
    head_roll = lerp(st['idle_head_roll'] + twitch, -roll * 0.7 + 0.10, move)
    head_roll += math.sin(t * 0.07) * st['head_loll'] + st['head_tilt']
    head_yaw = math.sin(t * 0.07 + 0.8) * st['head_loll'] * 0.6 - body_yaw
    jaw = st['jaw'][0] + st['jaw'][1] * max(0.0, math.sin(t * 1.3))

    if swing > 0:
        w = math.sin(swing * math.pi)
        claw = lerp(-1.4, -2.8, swing / 0.35) if swing < 0.35 else lerp(-2.8, -0.45, smooth((swing - 0.35) / 0.65))
        k = min(1.0, w * 2)
        r_arm = lerp(r_arm, claw, k)
        l_arm = lerp(l_arm, claw + 0.25, k)
        r_y = lerp(r_y, 0.35, w)
        l_y = lerp(l_y, -0.35, w)
        lean += 0.28 * w
        head_drop -= 0.25 * w
        bend_arms += 0.2 * w
        jaw += 0.35 * w

    p = {}
    bob = -0.03 * walk_w * abs(sn) + 0.05 * sprint * (abs(c) - 0.5) + math.sin(t * 0.08) * 0.008 * idle
    if drag:
        bob -= 0.035 * abs(sn) * move  # dropping onto the good leg
    crouch = st['crouch'] * move
    # bent knees lower the hips (thigh and shin are about 6 pixels each)
    sink = 12 * (1 - math.cos(crouch / 2))
    p['root'] = {'pos': (sn * 0.04 * walk_w * 16 + half * st['stagger'] * 10 * walk_w + half * st['sprint_stagger'] * 10 * sprint,
                         bob * 16 - sink, -pitch * 6 if pitch else 0)}
    # The lean is shared between the lower back and the chest (a curved spine); together they turn as v1's torso did
    p['torso'] = {'rot': bb(lean * 0.6, twist * 0.5 + body_yaw * 0.6, roll * 0.6)}
    p['chest'] = {'rot': bb(lean * 0.4, twist * 0.5 + body_yaw * 0.4, roll * 0.4)}
    # The head bounces the leaning torso: its own pitch is what the rig gives the world (drop, minus half the lean) less
    # the lean the torso already gave it.
    p['hi_head'] = {'rot': bb(head_drop - 1.5 * lean, head_yaw, head_roll)}
    p['jaw'] = {'rot': bb(-jaw, 0, 0)}

    # Elbows: the rig pulls the hand in by bend*0.3 of the 0.74 reach; the two 0.37 bones then fold by 2*acos(reach/0.74),
    # the upper arm swinging back half of that so the hand stays on the line.
    fold = 2 * math.acos(min(1.0, (0.74 - bend_arms * 0.3) / 0.74))
    for side, ax, ay, az in (('right', r_arm, r_y, r_z), ('left', l_arm, l_y, l_z)):
        f = 0.05 if limp == side else fold
        if tuck == side:
            f = lerp(f, 1.9, move)
        x, y, z = bb(ax, ay, az)
        p[side + '_arm'] = {'rot': (x - f / 2 * D, y, z)}
        p[side + '_forearm'] = {'rot': (f * D, 0, 0)}
        p[side + '_hand'] = {'rot': (12 + 10 * sprint, 0, 0)}  # fingers curled in a little

    # Legs: the limp, sprint strides; the leg swinging forward lifts its knee; the foot stays roughly flat
    leg_swing = 1.4 * spd
    (lr, ll), ls = st['legs']
    (kr, kl), ks = st['knee']
    for side, right in (('right', True), ('left', False)):
        x = (c if right else -c) * lerp(lr if right else ll, ls, sprint) * leg_swing
        x = max(-1.1, min(1.1, x))
        forward = max(0.0, -math.sin(x))
        lift = forward * (kr if right else kl) * walk_w + forward * ks * sprint
        knee = min(1.6, lift / 0.74 * 2.2) + 0.08 + 0.15 * sprint  # a slight bend always (it's hunched)
        knee += crouch
        toe = 0.0
        if drag == side:
            # Trailing behind, nearly straight, dragged along on the toe: left behind while the good leg steps, then
            # hauled forward under the body with a little bend at the knee (it must still swing: barely moving at all,
            # it read as a frozen leg)
            hauled = max(0.0, sn if right else -sn)
            x = lerp(x, DRAG_BACK + DRAG_SWING * (c if right else -c), move)
            knee = lerp(knee, 0.06 + 0.3 * hauled, move)
            toe = -25 * move
        thigh = -x * D + knee / 2 * D
        splay = st['leg_out'] * move * (1 if right else -1) * D or 0  # (a plain 0 when not splayed, as before)
        p[side + '_leg'] = {'rot': (thigh, 0, splay)}
        p[side + '_shin'] = {'rot': (-knee * D, 0, 0)}
        p[side + '_foot'] = {'rot': (-(thigh - knee * D) * 0.6 + toe, 0, -splay * 0.8 or 0)}
    return p


def idle_fn(st):
    def f(s):
        # one cycle of the 0.07 sway per loop so it repeats seamlessly (the others are close enough)
        t = s * 20
        return stand_pose(t * (TWO_PI / (IDLE_LEN * 20)) / 0.07, 0, 0, st)
    return f


def walk_fn(st):
    return lambda s: stand_pose(s * 20, s * 20 * WALK_SPD, WALK_SPD, st)


def sprint_fn(st):
    return lambda s: stand_pose(s * 20, s * 20 * SPRINT_SPD, SPRINT_SPD, st)


ATTACK_LEN = 0.4


def attack_fn(s):
    # Only the upper body: the legs keep whatever walk/idle is playing underneath
    p = stand_pose(0, 0, WALK_SPD, swing=min(0.999, s / ATTACK_LEN))
    return {b: v for b, v in p.items() if b in UPPER}


# ----------------------------------------------------------------------------------------------------------- crawlers
# Lying on its front: the root is tipped forward PRONE degrees about the feet and moved back so the body lies centred
# over where the zombie stands. The legs are blown off at the thigh: the thighs shrink to stumps, the rest is gone.
PRONE = -84.0
PRONE_POS = (0, 1.0, 17.0)
STUMP = (1, 0.45, 1)
GONE = (0, 0, 0)


ARM_UPPER, ARM_LOWER = 4.0, 4.5  # shoulder -> elbow, elbow -> wrist (pixels)
WRIST_Y = 1.6                     # wrist height with the hand flat on the ground


def turn(y, z, deg):
    """Turns the point (y, z) about the X axis by a Blockbench X angle."""
    a = math.radians(deg)
    return y * math.cos(a) - z * math.sin(a), y * math.sin(a) + z * math.cos(a)


def shoulder(p):
    """Where the shoulders are in the side view (y up, z back), and the X angle the arms hang from (root+torso+chest)."""
    rx, tx, cx = p['root']['rot'][0], p['torso']['rot'][0], p['chest']['rot'][0]
    y, z = turn(22 - 17.5, 0, cx)
    y, z = turn(y + 17.5 - 12, z, tx)
    y, z = turn(y + 12, z, rx)
    pos = p['root']['pos']
    return (y + pos[1], z + pos[2]), rx + tx + cx


def place_arm(p, side, sx, target, flare=10.0, curl=0.0):
    """Two-bone IK in the side view: shoulder and elbow angles that put the wrist on `target` (y, z), the elbow bending
    down (propped on the forearm, like a soldier crawling), the hand turned flat along the ground."""
    (sy, sz), base = shoulder(p)
    dy, dz = target[0] - sy, target[1] - sz
    r = min(ARM_UPPER + ARM_LOWER - 0.01, max(abs(ARM_UPPER - ARM_LOWER) + 0.01, math.hypot(dy, dz)))
    line = math.degrees(math.atan2(-dz, -dy))  # 0 = straight down, 90 = straight ahead
    a = math.degrees(math.acos((ARM_UPPER ** 2 + r * r - ARM_LOWER ** 2) / (2 * ARM_UPPER * r)))
    b = math.degrees(math.acos((ARM_LOWER ** 2 + r * r - ARM_UPPER ** 2) / (2 * ARM_LOWER * r)))
    upper, lower = line - a, line + b
    p[side + '_arm'] = {'rot': (upper - base, 0, flare * sx)}
    p[side + '_forearm'] = {'rot': (lower - upper, 0, 0)}
    p[side + '_hand'] = {'rot': (90 - lower + curl, 0, 0)}


def crawl_body():
    """Lying flat, stumps trailing, head up (arms not placed yet)."""
    p = {'root': {'rot': (PRONE, 0, 0), 'pos': PRONE_POS},
         'torso': {'rot': (0, 0, 0)}, 'chest': {'rot': (10, 0, 0)},
         'hi_head': {'rot': (60, 0, 0)}, 'jaw': {'rot': (14, 0, 0)}}
    for side, sx in (('right', 1), ('left', -1)):
        p[side + '_leg'] = {'rot': (8, 0, 6 * sx), 'scale': STUMP}
        p[side + '_shin'] = {'scale': GONE}
        p[side + '_foot'] = {'scale': GONE}
    return p


ANCHOR = shoulder(crawl_body())[0]  # the shoulders at rest: hand paths are measured from here, fixed in the world


def ahead(dz, h=0.0):
    """A wrist target `dz` pixels ahead of the resting shoulders, `h` above the ground."""
    return WRIST_Y + h, ANCHOR[1] - dz


def crawl_base():
    """The pose every crawler animation starts from: lying flat, head up, both hands planted ahead."""
    p = crawl_body()
    for side, sx in (('right', 1), ('left', -1)):
        place_arm(p, side, sx, ahead(4.5))
    return p


def hand_path(phase, reach_part, near=1.5, far=7.0, lift=3.0):
    """One arm's pull cycle, phase 0..1: lift and reach forward, plant, then drag the body up to the planted hand (it
    slides back relative to the body). Returns (distance ahead, height, how far into the reach 0..1)."""
    phase %= 1.0
    if phase < reach_part:
        k = smooth(phase / reach_part)
        return lerp(near, far, k), lift * math.sin(k * math.pi), math.sin(k * math.pi)
    k = smooth((phase - reach_part) / (1 - reach_part))
    return lerp(far, near, k), 0.0, 0.0


CRAWLS = {
    # name: (loop seconds, kind, intensity)
    'crawl_1': (1.6, 'alternate', 1.0),
    'crawl_2': (1.4, 'together', 1.0),
    'crawl_3': (1.5, 'one_arm', 1.0),
    'crawl_fast_1': (0.7, 'alternate', 1.6),
    'crawl_fast_2': (0.55, 'scramble', 1.8),
    'crawl_fast_3': (0.8, 'lunge', 1.8),
    # Hauling itself along with both arms at once, slowly
    'crawl_4': (1.8, 'together', 0.8),
    # Scrabbling at the ground, quick little pulls
    'crawl_5': (1.1, 'scramble', 1.2),
    # One arm doing all the work, frantically
    'crawl_fast_4': (0.6, 'one_arm', 1.8),
    # Big heaves with both arms, throwing itself forward
    'crawl_fast_5': (0.65, 'together', 2.0),
}


def crawl_fn(length, kind, power):
    both = kind in ('together', 'lunge')
    reach_part = 0.3 if kind in ('lunge', 'scramble') else 0.35

    def f(s):
        ph = s / length
        w = ph * TWO_PI
        p = crawl_body()
        phases = (ph, ph) if both else (ph, None) if kind == 'one_arm' else (ph, ph + 0.5)
        reaching = [hand_path(x, reach_part)[2] if x is not None else 0.0 for x in phases]
        # The body heaves up on each pull and rolls away from the reaching arm; the stumps twitch
        heave = 0.5 - 0.5 * math.cos(w if both or kind == 'one_arm' else w * 2)
        roll = (reaching[1] - reaching[0]) * (14 if kind == 'scramble' else 8)
        surge = (0.9 if kind == 'lunge' else 0.4) * power
        p['root']['pos'] = (PRONE_POS[0], PRONE_POS[1] + 0.4 * heave * power, PRONE_POS[2] - surge * math.sin(w))
        p['torso']['rot'] = (0, 0, roll * 0.5)
        chest = 10 + (16 if kind == 'lunge' else 6) * power * heave
        p['chest']['rot'] = (chest, 0, roll * 0.5)
        p['hi_head']['rot'] = (60 - (chest - 10) * 0.6 + 5 * math.sin(w * 2), -roll * 0.4, 0)
        p['jaw']['rot'] = (14 + 12 * heave * power / 1.8, 0, 0)
        far = 7.0 + 0.5 * (power - 1)
        flare = 22.0 if kind == 'scramble' else 10.0
        for (side, sx), phase in zip((('right', 1), ('left', -1)), phases):
            if phase is None:
                # Dragged along its side, flopping (straight back from the shoulder, a little down)
                base = shoulder(p)[1]
                p[side + '_arm'] = {'rot': (-75 - base + 5 * math.sin(w), 0, -14 * sx + 5 * math.sin(w * 2))}
                p[side + '_forearm'] = {'rot': (8, 0, 0)}
                p[side + '_hand'] = {'rot': (10, 0, 0)}
                continue
            dz, h, up = hand_path(phase, reach_part, far=far)
            place_arm(p, side, sx, ahead(dz, h), flare + 8 * up, curl=25 * up)
        for side, sx in (('right', 1), ('left', -1)):
            p[side + '_leg']['rot'] = (8 + 10 * math.sin(w + (0 if sx > 0 else math.pi)), 0, 6 * sx)
        return p
    return f


CRAWL_IDLE_LEN = 4.0


def crawl_idle_fn(variant):
    def f(s):
        w = s / CRAWL_IDLE_LEN * TWO_PI
        p = crawl_body()
        p['root']['pos'] = (0, PRONE_POS[1] + 0.25 * math.sin(w * 2), PRONE_POS[2])  # breathing
        if variant == 1:
            # Propped up on its forearms, head slowly scanning round, jaw working
            p['chest']['rot'] = (22 + 3 * math.sin(w), 0, 0)
            p['hi_head']['rot'] = (50 + 4 * math.sin(w * 2), 28 * math.sin(w), 6 * math.sin(w))
            p['jaw']['rot'] = (14 + 10 * max(0.0, math.sin(w * 6)), 0, 0)
            for side, sx in (('right', 1), ('left', -1)):
                place_arm(p, side, sx, ahead(5.0), 14)
        else:
            # Flat on the ground, one hand clawing at the dirt, head twitching
            p['chest']['rot'] = (6, 0, -4)
            twitch = math.sin(w * 9) * smooth((math.sin(w) - 0.6) * 4) * 14
            p['hi_head']['rot'] = (50, 10 + twitch, 10 + twitch * 0.5)
            claw = 0.5 + 0.5 * math.sin(w * 2)
            place_arm(p, 'right', 1, ahead(lerp(5.5, 7.5, claw), 1.2 * math.sin(w * 2) ** 2), 14, curl=40 * claw)
            place_arm(p, 'left', -1, ahead(3.0), 26)
        return p
    return f


def keys_crawl_fall():
    """Grenade blast: the legs blow off, the body drops and tips forward onto its hands, then lies in the crawl pose."""
    k = {}

    def key(bone, ch, t, v):
        k.setdefault((bone, ch), []).append((t, v))

    stand = stand_pose(0, 0, 0)
    end = crawl_base()
    for b in UPPER:
        key(b, 'rot', 0, stand.get(b, {}).get('rot', (0, 0, 0)))
    key('root', 'rot', 0, (0, 0, 0))
    key('root', 'pos', 0, (0, 0, 0))
    for side, sx in (('right', 1), ('left', -1)):
        # Blown off at once: the stumps stay, kicked out by the blast
        key(side + '_leg', 'scale', 0, STUMP)
        key(side + '_shin', 'scale', 0, GONE)
        key(side + '_foot', 'scale', 0, GONE)
        key(side + '_leg', 'rot', 0, (-35, 0, 25 * sx))
        key(side + '_leg', 'rot', 0.5, end[side + '_leg']['rot'])
    # Thrown up and back by the blast, arms flung out
    key('torso', 'rot', 0.12, (18, 0, 0))
    key('hi_head', 'rot', 0.12, (35, 0, 8))
    key('right_arm', 'rot', 0.12, (70, 0, 45))
    key('left_arm', 'rot', 0.12, (80, 0, -45))
    key('root', 'pos', 0.12, (0, -4, 0))
    # Falls (nothing under the hips any more) and tips forward, throwing the arms out to catch itself
    key('root', 'pos', 0.3, (0, -7, 4))
    key('root', 'rot', 0.3, (-30, 0, 4))
    key('torso', 'rot', 0.3, (-10, 0, 0))
    key('right_arm', 'rot', 0.3, (120, 0, 20))
    key('left_arm', 'rot', 0.3, (125, 0, -20))
    key('root', 'pos', 0.5, (0, 1.5, 14))
    key('root', 'rot', 0.5, (PRONE - 4, 0, 2))
    # Slams down, bounces once, then settles with its head coming up
    key('root', 'rot', 0.62, (PRONE + 5, 0, 1))
    key('root', 'pos', 0.62, add(PRONE_POS, (0, 1.5, 0)))
    key('hi_head', 'rot', 0.5, (10, 0, 0))
    key('root', 'rot', 0.75, (PRONE, 0, 0))
    key('root', 'pos', 0.75, PRONE_POS)
    for b in UPPER:
        key(b, 'rot', 1.1, end[b]['rot'])
    return k


CRAWL_ATTACK_LEN = 0.45


def crawl_attack_fn(s):
    """From the ground: rears up on the left arm and claws the right one down at the target's legs."""
    sw = min(0.999, s / CRAWL_ATTACK_LEN)
    w = math.sin(sw * math.pi)
    p = crawl_base()
    claw = lerp(150, 205, sw / 0.35) if sw < 0.35 else lerp(205, 120, smooth((sw - 0.35) / 0.65))
    p['right_arm'] = {'rot': (lerp(150, claw, min(1.0, w * 2)), 0, 18)}
    p['right_forearm'] = {'rot': (lerp(35, 10, w), 0, 0)}
    p['chest']['rot'] = (10 + 22 * w, 0, -6 * w)
    place_arm(p, 'left', -1, ahead(4.0), 14)
    p['hi_head']['rot'] = (62 - 15 * w, 0, 0)
    p['jaw']['rot'] = (14 + 25 * w, 0, 0)
    return {b: v for b, v in p.items() if b in UPPER}


def keys_crawl_death():
    """A crawler dies: one last heave up, then it collapses face down, arms spread."""
    k = {}
    base = crawl_base()

    def key(bone, ch, t, v):
        k.setdefault((bone, ch), []).append((t, v))

    for b in UPPER:
        key(b, 'rot', 0, base[b]['rot'])
    key('root', 'rot', 0, (PRONE, 0, 0))
    key('root', 'pos', 0, PRONE_POS)
    key('chest', 'rot', 0.2, (24, 0, 0))
    key('hi_head', 'rot', 0.2, (70, 0, 10))
    key('chest', 'rot', 0.55, (-4, 0, 0))
    key('hi_head', 'rot', 0.55, (-10, 25, 0))
    key('jaw', 'rot', 0.55, (30, 0, 0))
    key('root', 'rot', 0.55, (PRONE - 6, 0, 0))
    key('root', 'pos', 0.55, add(PRONE_POS, (0, -1, 0)))
    for side, sx in (('right', 1), ('left', -1)):
        key(side + '_arm', 'rot', 0.55, (165, 0, 45 * sx))
        key(side + '_forearm', 'rot', 0.55, (5, 0, 0))
        for b in ('_leg', '_shin', '_foot'):
            key(side + b, 'scale', 0, base[side + b]['scale'])
    return k


# ------------------------------------------------------------------------------------------------------------ shocked
# The Wunderwaffe's lightning: the zombie convulses where it stands (shock_1..3, looping, the server picks one) until it
# drops. Fast juddering keys (random but the same every build, the last key = the first: a seamless loop). These are
# written in the file's own angles (what BetterModel and the mod read: X and Y the other way round from Blockbench's;
# there a head thrown back is + X, an arm raised forward - X, a lean forward + X on the torso),
# so keys_shock turns X and Y back for zombie_body, which turns them again as it writes.
import random as _random

SHOCK_STEP, SHOCK_LEN = 0.05, 0.6


# ----------------------------------------------------------------------------------------------------------- ducking
# Getting under something low (MinecraftZombies' ZombieDuck shrinks its body to under a block; both renderers draw it
# full size playing these): a crouch on its feet, knees bent, hunched over with its head up and its arms hanging out in
# front. Nothing but the feet touches the ground, so it doesn't read as a crawler. It stands about 1.35 blocks tall: in a
# gap only a block high its head and back pass through the block above for the moment it takes.
DUCK_HIPS = 7.8                   # hip height (pixels; 12 standing)
DUCK_BACK = 5.5                   # how far the hips sit behind the entity, so the body is centred over it
DUCK_TORSO, DUCK_CHEST = -42, -30 # how far over it is hunched (degrees, lower back and upper)
DUCK_HEAD = 60                    # the head tipped back up, looking ahead
THIGH, SHIN, ANKLE_Y = 6.0, 4.0, 2.0
DUCK_WALK_LEN, DUCK_IDLE_LEN = 0.6, 3.0


def place_leg(p, side, sx, ahead_px, lift=0.0):
    """Two-bone IK in the side view: the ankle `ahead_px` in front of the hip and `lift` off the ground, knee forward.
    (Keep the ankle no further back than 1: beyond that, the knee goes into the ground.)"""
    down, fwd = p['root']['pos'][1] + 12 - ANKLE_Y - lift, ahead_px
    r = min(THIGH + SHIN - 0.01, max(THIGH - SHIN + 0.01, math.hypot(down, fwd)))
    line = math.degrees(math.atan2(fwd, down))  # 0 = straight down, 90 = straight ahead
    a = math.degrees(math.acos((THIGH ** 2 + r * r - SHIN ** 2) / (2 * THIGH * r)))
    b = math.degrees(math.acos((SHIN ** 2 + r * r - THIGH ** 2) / (2 * SHIN * r)))
    thigh, shin = line + a, line - b
    p[side + '_leg'] = {'rot': (thigh, 0, 5 * sx)}
    p[side + '_shin'] = {'rot': (shin - thigh, 0, 0)}
    p[side + '_foot'] = {'rot': (-shin, 0, 0)}


def hang_arm(p, side, sx, upper, lower, flare):
    """An arm held clear of the ground: `upper` and `lower` are how far forward of straight down the upper arm and the
    forearm point (degrees), whatever the body is doing."""
    base = p['root']['rot'][0] + p['torso']['rot'][0] + p['chest']['rot'][0]
    p[side + '_arm'] = {'rot': (upper - base, 0, flare * sx)}
    p[side + '_forearm'] = {'rot': (lower - upper, 0, 0)}
    p[side + '_hand'] = {'rot': (14, 0, 0)}  # fingers curled in a little


def duck_body(bob=0.0, roll=0.0, sway=0.0, twist=0.0):
    return {'root': {'rot': (0, 0, 0), 'pos': (sway, DUCK_HIPS - 12 + bob, DUCK_BACK)},
            'torso': {'rot': (DUCK_TORSO, twist, roll * 0.5)}, 'chest': {'rot': (DUCK_CHEST, twist, roll * 0.5)},
            'hi_head': {'rot': (DUCK_HEAD, -twist * 2, -roll * 0.6)}, 'jaw': {'rot': (14, 0, 0)}}


def duck_walk_fn(s):
    ph = s / DUCK_WALK_LEN
    w = ph * TWO_PI
    p = duck_body(bob=0.45 * (abs(math.sin(w)) - 0.5), roll=6 * math.sin(w), sway=0.5 * math.sin(w),
                  twist=4 * math.cos(w))
    p['hi_head']['rot'] = (DUCK_HEAD + 3 * math.sin(w * 2), -8 * math.cos(w), -4 * math.sin(w))
    p['jaw']['rot'] = (14 + 8 * max(0.0, math.sin(w * 2)), 0, 0)
    # One arm reaches further than the other, and each swings against the leg on its side
    for side, sx, off in (('right', 1, 0.0), ('left', -1, 0.5)):
        foot, up, _ = hand_path(ph + off, 0.45, near=-1.0, far=5.4, lift=2.0)
        place_leg(p, side, sx, foot, up)
        swing = math.cos((ph + off) * TWO_PI) * 14
        hang_arm(p, side, sx, (66 if sx > 0 else 48) + swing, (98 if sx > 0 else 80) + swing, 12)
    return p


def duck_idle_fn(s):
    w = s / DUCK_IDLE_LEN * TWO_PI
    p = duck_body(bob=0.3 * math.sin(w * 2), roll=3 * math.sin(w))
    p['hi_head']['rot'] = (DUCK_HEAD + 3 * math.sin(w * 2), 24 * math.sin(w), 6 * math.sin(w))
    p['jaw']['rot'] = (14 + 9 * max(0.0, math.sin(w * 5)), 0, 0)
    for side, sx in (('right', 1), ('left', -1)):
        place_leg(p, side, sx, 4.2 if sx > 0 else 1.2)
        sway = 5 * math.sin(w * 2 + sx)
        hang_arm(p, side, sx, (60 if sx > 0 else 40) + sway, (94 if sx > 0 else 72) + sway, 12)
    return p


def _shock_1(t, j):
    """Arms thrown out stiff to the sides, head back, the whole body shaking where it stands."""
    return {
        'torso': (-6 + j(4), j(3), j(5)), 'chest': (-8 + j(4), j(4), j(4)),
        'hi_head': (30 + j(10), j(12), j(10)), 'jaw': (30 + j(10), 0, 0),
        'right_arm': (-15 + j(10), j(8), 80 + j(12)), 'left_arm': (-15 + j(10), j(8), -80 + j(12)),
        'right_forearm': (-6 + j(8), 0, j(6)), 'left_forearm': (-6 + j(8), 0, j(6)),
        'right_hand': (j(25), 0, j(15)), 'left_hand': (j(25), 0, j(15)),
        'right_leg': (j(5), 0, 4 + j(3)), 'left_leg': (j(5), 0, -4 + j(3)),
        'right_shin': (4 + j(4), 0, 0), 'left_shin': (4 + j(4), 0, 0),
        'root': ('pos', j(0.4), j(0.5), j(0.4)),
    }


def _shock_2(t, j):
    """Hunched over, arms clutched in to the chest, knees buckling, juddering."""
    return {
        'torso': (28 + j(6), j(5), j(6)), 'chest': (16 + j(6), j(5), j(5)),
        'hi_head': (18 + j(12), j(15), j(10)), 'jaw': (25 + j(12), 0, 0),
        'right_arm': (-45 + j(10), 25 + j(8), -12 + j(8)), 'left_arm': (-45 + j(10), -25 + j(8), 12 + j(8)),
        'right_forearm': (-105 + j(12), 0, 0), 'left_forearm': (-105 + j(12), 0, 0),
        'right_hand': (j(30), 0, 0), 'left_hand': (j(30), 0, 0),
        'right_leg': (-28 + j(6), 0, 3), 'left_leg': (-28 + j(6), 0, -3),
        'right_shin': (48 + j(8), 0, 0), 'left_shin': (48 + j(8), 0, 0),
        'root': ('pos', j(0.4), -2.5 + j(0.6), j(0.4)),
    }


def _shock_3(t, j):
    """Back arched, head thrown back, arms jerking up and down."""
    up = (int(round(t / SHOCK_STEP)) % 2) * 2 - 1
    return {
        'torso': (-20 + j(5), j(4), j(5)), 'chest': (-16 + j(5), j(4), j(5)),
        'hi_head': (45 + j(10), j(12), j(12)), 'jaw': (40 + j(8), 0, 0),
        'right_arm': (-120 + 30 * up + j(10), j(10), 25 + j(10)), 'left_arm': (-120 - 30 * up + j(10), j(10), -25 + j(10)),
        'right_forearm': (-30 + j(20), 0, 0), 'left_forearm': (-30 + j(20), 0, 0),
        'right_hand': (j(30), 0, 0), 'left_hand': (j(30), 0, 0),
        'right_leg': (8 + j(5), 0, 3 + j(3)), 'left_leg': (8 + j(5), 0, -3 + j(3)),
        'right_shin': (6 + j(6), 0, 0), 'left_shin': (6 + j(6), 0, 0),
        'root': ('pos', j(0.3), 0.6 + j(0.5), j(0.3)),
    }


SHOCKS = {'shock_1': _shock_1, 'shock_2': _shock_2, 'shock_3': _shock_3}


def keys_shock(name):
    """{(bone, 'rot' / 'pos'): [(t, (x, y, z))]} for zombie_body (rotations in Blockbench terms)."""
    fn = SHOCKS[name]
    n = int(round(SHOCK_LEN / SHOCK_STEP))
    keys = {}
    for i in range(n + 1):
        t = round(i * SHOCK_STEP, 3)
        r = _random.Random(name + str(i % n))
        pose = fn((i % n) * SHOCK_STEP, lambda amp, r=r: r.uniform(-amp, amp))
        for bone, v in pose.items():
            if v[0] == 'pos':
                keys.setdefault((bone, 'pos'), []).append((t, (round(v[1], 3), round(v[2], 3), round(v[3], 3))))
            else:
                keys.setdefault((bone, 'rot'), []).append((t, (round(-v[0], 3), round(-v[1], 3), round(v[2], 3))))
    return keys


# ------------------------------------------------------------------------------------------------------------ burning
# The Nuke sets every zombie alight one after another: it burns where it stands for a couple of seconds (burn_1..3,
# looping, the server picks one), then drops. Written like the shocks, in the file's own angles (head back + X, an arm
# raised forward - X, a lean forward + X on the torso, a right arm out to the side + Z); smooth flailing with a tremble
# on top (random but the same every build). The loop is seamless (whole turns of every wave).
BURN_STEP, BURN_LEN = 0.05, 1.2
# Which way (Blockbench X, crawl pose) raises a crawler's arm off the ground
ARM_LIFT = 1


def _burn_1(t, j):
    """Flailing: arms beating up and down at the flames, head shaking, stamping where it stands."""
    w = t / BURN_LEN * TWO_PI
    up, down = max(0.0, math.sin(w)), max(0.0, -math.sin(w))
    return {
        'torso': (6 + 6 * math.sin(2 * w) + j(2), 15 * math.sin(w) + j(3), 8 * math.sin(w) + j(2)),
        'chest': (4 + 5 * math.sin(2 * w + 1), 10 * math.sin(w + 0.5), 6 * math.sin(w)),
        'hi_head': (25 + 12 * math.sin(3 * w) + j(4), 30 * math.sin(2 * w) + j(5), 12 * math.sin(w)),
        'jaw': (38 + 8 * math.sin(4 * w) + j(4), 0, 0),
        'right_arm': (-110 + 55 * math.sin(2 * w) + j(6), 15 * math.sin(w), 35 + 25 * math.sin(2 * w + 1) + j(5)),
        'left_arm': (-110 - 55 * math.sin(2 * w) + j(6), -15 * math.sin(w), -35 - 25 * math.sin(2 * w + 1) + j(5)),
        'right_forearm': (-45 + 35 * math.sin(2 * w + 0.8), 0, 0), 'left_forearm': (-45 - 35 * math.sin(2 * w + 0.8), 0, 0),
        'right_hand': (20 * math.sin(4 * w) + j(10), 0, 0), 'left_hand': (-20 * math.sin(4 * w) + j(10), 0, 0),
        'right_leg': (6 - 22 * up, 0, 4), 'left_leg': (6 - 22 * down, 0, -4),
        'right_shin': (30 * up, 0, 0), 'left_shin': (30 * down, 0, 0),
        'root': ('pos', 0.8 * math.sin(w), 0.6 * abs(math.sin(w)), 0.4 * math.sin(2 * w)),
    }


def _burn_2(t, j):
    """Doubled over, both hands clawing at its face, knees buckling, stumbling from side to side."""
    w = t / BURN_LEN * TWO_PI
    return {
        'torso': (28 + 8 * math.sin(w) + j(3), 12 * math.sin(w), 10 * math.sin(w + 0.5) + j(3)),
        'chest': (18 + 6 * math.sin(2 * w), 8 * math.sin(w), 6 * math.sin(w)),
        'hi_head': (-10 + 14 * math.sin(3 * w) + j(5), 25 * math.sin(2 * w) + j(6), 15 * math.sin(w)),
        'jaw': (30 + 10 * math.sin(5 * w) + j(5), 0, 0),
        'right_arm': (-95 + 10 * math.sin(3 * w) + j(5), 22, -8 + j(4)),
        'left_arm': (-95 + 10 * math.sin(3 * w + 1) + j(5), -22, 8 + j(4)),
        'right_forearm': (-115 + 12 * math.sin(4 * w) + j(6), 0, 0), 'left_forearm': (-115 + 12 * math.sin(4 * w + 2) + j(6), 0, 0),
        'right_hand': (j(20), 0, 0), 'left_hand': (j(20), 0, 0),
        'right_leg': (-25 + 12 * math.sin(w), 0, 5), 'left_leg': (-25 - 12 * math.sin(w), 0, -5),
        'right_shin': (45 + 10 * math.sin(w), 0, 0), 'left_shin': (45 - 10 * math.sin(w), 0, 0),
        'root': ('pos', 1.4 * math.sin(w), -2.0 + 0.8 * math.sin(2 * w), 0.6 * math.sin(w + 1)),
    }


def _burn_3(t, j):
    """Staggering about, head thrown back screaming, one arm swatting at the flames on the other, flung out."""
    w = t / BURN_LEN * TWO_PI
    return {
        'torso': (-14 + 8 * math.sin(2 * w) + j(3), 25 * math.sin(w) + j(4), 10 * math.sin(w)),
        'chest': (-10 + 6 * math.sin(2 * w), 15 * math.sin(w), 6 * math.sin(w)),
        'hi_head': (42 + 10 * math.sin(2 * w) + j(5), -20 * math.sin(w) + j(6), 10 * math.sin(2 * w)),
        'jaw': (45 + 6 * math.sin(6 * w) + j(4), 0, 0),
        'right_arm': (-75 + 40 * math.sin(4 * w) + j(6), 35 + 15 * math.sin(4 * w), -25 + j(5)),
        'right_forearm': (-70 + 30 * math.sin(4 * w + 1), 0, 0),
        'left_arm': (-40 + 30 * math.sin(w) + j(6), 0, -85 + 20 * math.sin(2 * w) + j(6)),
        'left_forearm': (-20 + 15 * math.sin(2 * w), 0, 0),
        'right_hand': (j(25), 0, 0), 'left_hand': (j(25), 0, 0),
        'right_leg': (8 + 18 * math.sin(w), 0, 4), 'left_leg': (8 - 18 * math.sin(w), 0, -4),
        'right_shin': (12 + 12 * max(0.0, math.sin(w + 1)), 0, 0), 'left_shin': (12 + 12 * max(0.0, -math.sin(w + 1)), 0, 0),
        'root': ('pos', 1.0 * math.sin(w), 0.4 * abs(math.sin(w)), -0.8 * math.sin(w)),
    }


BURNS = {'burn_1': _burn_1, 'burn_2': _burn_2, 'burn_3': _burn_3}


def keys_burn(name):
    """{(bone, 'rot' / 'pos'): [(t, (x, y, z))]} for zombie_body (rotations in Blockbench terms), like keys_shock."""
    fn = BURNS[name]
    n = int(round(BURN_LEN / BURN_STEP))
    keys = {}
    for i in range(n + 1):
        t = round(i * BURN_STEP, 3)
        r = _random.Random(name + str(i % n))
        pose = fn((i % n) * BURN_STEP, lambda amp, r=r: r.uniform(-amp, amp))
        for bone, v in pose.items():
            if v[0] == 'pos':
                keys.setdefault((bone, 'pos'), []).append((t, (round(v[1], 3), round(v[2], 3), round(v[3], 3))))
            else:
                keys.setdefault((bone, 'rot'), []).append((t, (round(-v[0], 3), round(-v[1], 3), round(v[2], 3))))
    return keys


def crawl_burn_fn(base):
    """A crawler burning where it lies (crawl_burn): its resting crawl pose (base(0), in Blockbench terms), rolling from
    side to side, thrashing its arms, kicking, head whipping about, mouth wide."""
    rest = base(0)

    def add(p, bone, ch, d):
        cur = p.setdefault(bone, {}).get(ch, (0, 0, 0))
        p[bone][ch] = tuple(c + e for c, e in zip(cur, d))

    def f(s):
        w = s / BURN_LEN * TWO_PI
        p = {b: dict(ch) for b, ch in rest.items()}
        r = _random.Random('crawl_burn' + str(int(round(s / BURN_STEP)) % int(round(BURN_LEN / BURN_STEP))))
        j = lambda amp: r.uniform(-amp, amp)
        add(p, 'root', 'rot', (0, 0, 14 * math.sin(w)))
        add(p, 'root', 'pos', (0, 0.5 * abs(math.sin(2 * w)), 0))
        add(p, 'chest', 'rot', (12 * math.sin(2 * w) + j(3), 0, 8 * math.sin(w)))
        add(p, 'hi_head', 'rot', (10 * math.sin(2 * w) + j(4), 30 * math.sin(3 * w) + j(5), 0))
        add(p, 'jaw', 'rot', (18 + 10 * math.sin(5 * w), 0, 0))
        # the arms lift off the ground and beat at it, swinging out to the sides (never down through it)
        up_r, up_l = abs(math.sin(2 * w)), abs(math.sin(2 * w + 1.6))
        add(p, 'right_arm', 'rot', (ARM_LIFT * 28 * up_r + j(4), 0, 25 * math.sin(w)))
        add(p, 'left_arm', 'rot', (ARM_LIFT * 28 * up_l + j(4), 0, -25 * math.sin(w)))
        add(p, 'right_forearm', 'rot', (ARM_LIFT * 20 * up_r, 0, 0))
        add(p, 'left_forearm', 'rot', (ARM_LIFT * 20 * up_l, 0, 0))
        add(p, 'right_leg', 'rot', (30 * math.sin(2 * w), 0, 0))
        add(p, 'left_leg', 'rot', (-30 * math.sin(2 * w), 0, 0))
        return p
    return f


# ------------------------------------------------------------------------------------------------------------- the bus
# Breaking into MinecraftZombies' bus (its BusSiege): hanging on its side at a boarded window (bus_hang), gripping the sill
# with the left hand; tearing a plank off with the right (bus_tear_1..5: plank 1 the lowest, each reached at its own
# height); and, the boards gone, climbing in over the sill (bus_climb). The server holds the zombie where these were made
# for: its feet BUS_HULL pixels out from the side, at the bus's height 0.95; it moves it along BUS_CLIMB_PATH as bus_climb
# plays. The numbers come from the bus (tools/vehicle_models/bus.py in MinecraftZombies): keep the two in step.
BUS_FEET = 0.95                                   # where the feet hang (bus space, blocks up)
BUS_HULL = 0.6 * 16                               # the side, ahead of the feet (pixels)
BUS_BOARD = 0.565 * 16                            # the planks' faces, ahead of the feet
BUS_SILL = (1.95 - BUS_FEET) * 16                 # the window sill, above the feet
BUS_PLANKS = [(y - BUS_FEET) * 16 for y in (2.04, 2.21, 2.38, 2.55, 2.72)]
BUS_HANG_LEN, BUS_TEAR_LEN, BUS_CLIMB_LEN = 2.4, 1.0, 1.2
BUS_TEAR_FREE = 0.6                               # when in bus_tear the plank comes away (the server takes it off then)
# bus_climb's path: (seconds, how far out from the side the feet are (blocks, - inside), the feet's height in the bus)
BUS_CLIMB_PATH = [(0.0, 0.6, 0.95), (0.35, 0.4, 1.6), (0.55, 0.05, 2.1), (0.9, -0.65, 2.1), (1.2, -0.9, 1.0)]


def keyed(keys, s):
    """A value eased between (time, value) keys."""
    if s <= keys[0][0]:
        return keys[0][1]
    for (t0, a), (t1, b) in zip(keys, keys[1:]):
        if s <= t1:
            return lerp(a, b, smooth((s - t0) / (t1 - t0)))
    return keys[-1][1]


def climb_at(s):
    """Where bus_climb has the feet at time s: (blocks out from the side, height in the bus)."""
    return (keyed([(t, o) for t, o, _ in BUS_CLIMB_PATH], s), keyed([(t, y) for t, _, y in BUS_CLIMB_PATH], s))


def mix(a, b, t):
    """Pose a turning into pose b (t 0..1), bone by bone and channel by channel."""
    out = {}
    for bone in set(a) | set(b):
        ca, cb = a.get(bone, {}), b.get(bone, {})
        out[bone] = {}
        for ch in set(ca) | set(cb):
            rest = (1, 1, 1) if ch == 'scale' else (0, 0, 0)
            va, vb = ca.get(ch, rest), cb.get(ch, rest)
            out[bone][ch] = tuple(lerp(x, y, t) for x, y in zip(va, vb))
    return out


def lerp2(a, b, t):
    return (lerp(a[0], b[0], t), lerp(a[1], b[1], t))


def bus_hang_body(s, lift=0.0, lean=0.0):
    """Hanging on the side: leaning in, the left hand on the sill, the right knee up with its foot against the side, the
    left leg hanging with its toes on it, swaying with the bus. lift: hauled up (pixels); lean: back from the side
    (degrees)."""
    w = s / BUS_HANG_LEN * TWO_PI
    p = {'root': {'rot': (-6, 0, 3 * math.sin(w)), 'pos': (0, lift, 0)},
         'torso': {'rot': (-6 + lean, 0, 2 * math.sin(w + 1))}, 'chest': {'rot': (-4 + lean * 0.5, 3 * math.sin(w), 0)},
         'hi_head': {'rot': (12 + 3 * math.sin(w * 2) - lean * 0.6, 6 * math.sin(w), 0)},
         'jaw': {'rot': (10 + 8 * max(0.0, math.sin(w * 3)), 0, 0)}}
    place_arm(p, 'left', -1, (BUS_SILL + 1.0, -(BUS_HULL - 0.8)), flare=14, curl=-25)
    place_leg(p, 'right', 1, BUS_HULL - 1.4, 4.5 + 0.4 * math.sin(w))
    place_leg(p, 'left', -1, BUS_HULL - 2.6, 0.8 + 0.4 * math.sin(w + 2))
    return p


def bus_hang_fn(s):
    w = s / BUS_HANG_LEN * TWO_PI
    p = bus_hang_body(s)
    # the free arm hanging, swinging a little, clawing at the boards now and then
    hang_arm(p, 'right', 1, 30 + 6 * math.sin(w + 0.5), 58 + 10 * math.sin(w * 2), 10)
    return p


def bus_tear_fn(k):
    """Tearing plank k (0 the lowest) off: the right hand reaches up to it, grips, yanks it away (it comes free at
    BUS_TEAR_FREE) and flings it aside, then drops back; hauled up on the sill for the high ones."""
    h = BUS_PLANKS[k]
    haul = max(0.0, h - 21.0) * 0.5

    def f(s):
        u = s / BUS_TEAR_LEN
        yank = smooth((u - 0.42) / 0.18) * (1 - smooth((u - 0.6) / 0.25))
        up = smooth(u / 0.3) * (1 - smooth((u - 0.65) / 0.3))
        p = bus_hang_body(s, lift=haul * up, lean=14 * yank)
        rest = (13.0 + haul * up, -4.0)
        plank = (h - 0.4, -(BUS_BOARD - 0.9))
        pulled = (h - 3.0, 2.0)
        flung = (9.0, 3.0)
        if u < 0.3:
            t = smooth(u / 0.3)
            target, flare, curl = lerp2(rest, plank, t), 8, lerp(0, 40, t)
        elif u < 0.42:
            target, flare, curl = plank, 8, 70
        elif u < BUS_TEAR_FREE:
            target, flare, curl = lerp2(plank, pulled, smooth((u - 0.42) / 0.18)), 8, 70
        elif u < 0.85:
            t = smooth((u - BUS_TEAR_FREE) / 0.25)
            target, flare, curl = lerp2(pulled, flung, t), lerp(8, 55, t), lerp(70, 0, t)
        else:
            t = smooth((u - 0.85) / 0.15)
            target, flare, curl = lerp2(flung, rest, t), lerp(55, 8, t), 0
        place_arm(p, 'right', 1, target, flare=flare, curl=curl)
        p['jaw'] = {'rot': (18 + 16 * yank, 0, 0)}
        return p
    return f


def bus_climb_fn(s):
    """Through the window: hauling up on the sill with both hands, a knee up, then tipping forward over it and sliding in
    head first, arms out ahead, and dropping onto the floor inside, landing in a crouch."""
    out, y = climb_at(s)
    ahead, sill = out * 16, (1.95 - y) * 16
    pitch = keyed([(0.0, 0), (0.3, -15), (0.55, -75), (0.9, -80), (1.05, -25), (1.2, 0)], s)
    crouch = keyed([(0.0, 0), (1.0, 0), (1.1, -3.0), (1.2, -1.5)], s)
    base = {'root': {'rot': (pitch, 0, 0), 'pos': (0, crouch, 0)}, 'torso': {'rot': (-8, 0, 0)}, 'chest': {'rot': (-6, 0, 0)},
            'hi_head': {'rot': (12 + min(55.0, -pitch * 0.7), 0, 0)}, 'jaw': {'rot': (24, 0, 0)}}
    # hauling on the sill
    a = {k: dict(v) for k, v in base.items()}
    for side, sx in (('right', 1), ('left', -1)):
        place_arm(a, side, sx, (sill + 1.0, -max(1.0, ahead - 0.8)), flare=16, curl=-25)
    place_leg(a, 'right', 1, BUS_HULL - 1.4, 5.5)
    place_leg(a, 'left', -1, BUS_HULL - 2.0, 2.5)
    # diving through, arms ahead, legs trailing
    b = {k: dict(v) for k, v in base.items()}
    for side, sx in (('right', 1), ('left', -1)):
        hang_arm(b, side, sx, 105 + 8 * sx, 115, 12)
        b[side + '_leg'] = {'rot': (-6, 0, 4 * sx)}
        b[side + '_shin'] = {'rot': (12, 0, 0)}
        b[side + '_foot'] = {'rot': (-20, 0, 0)}
    # landed: crouched, arms out in front
    c = {k: dict(v) for k, v in base.items()}
    for side, sx in (('right', 1), ('left', -1)):
        hang_arm(c, side, sx, 55, 80, 12)
        place_leg(c, side, sx, 2.5 if sx > 0 else 0.5)
    if s < 0.55:
        return mix(a, b, smooth((s - 0.35) / 0.2))
    return mix(b, c, smooth((s - 0.95) / 0.25))


# Up onto the bus's roof (bus_leap), at a player up there: from the ground beside it, a crouch, a spring up catching the
# roof's edge with both hands, a moment hanging there, a knee over it, hauled up, and standing on the roof. The server
# moves it along BUS_LEAP_PATH (as BUS_CLIMB_PATH: seconds, blocks out from the side, the feet's height in the bus).
BUS_TOP = 3.28
BUS_LEAP_LEN = 1.3
BUS_LEAP_PATH = [(0.0, 0.6, 0.0), (0.25, 0.6, 0.0), (0.55, 0.45, 1.6), (0.8, 0.35, 1.45), (1.1, -0.2, BUS_TOP),
                 (1.3, -0.5, BUS_TOP)]


def leap_at(s):
    return (keyed([(t, o) for t, o, _ in BUS_LEAP_PATH], s), keyed([(t, y) for t, _, y in BUS_LEAP_PATH], s))


def bus_leap_fn(s):
    out, y = leap_at(s)
    ahead, edge = out * 16, (BUS_TOP - y) * 16
    crouch = keyed([(0.0, 0), (0.12, -4.0), (0.25, -4.5), (0.35, 0), (1.0, 0), (1.12, -2.0), (1.3, 0)], s)
    pitch = keyed([(0.0, 0), (0.25, -14), (0.4, 0), (0.8, 0), (0.95, -38), (1.1, -15), (1.3, 0)], s)
    base = {'root': {'rot': (pitch, 0, 0), 'pos': (0, crouch, 0)}, 'torso': {'rot': (-6, 0, 0)}, 'chest': {'rot': (-4, 0, 0)},
            'hi_head': {'rot': (14 + min(40.0, -pitch * 0.6), 0, 0)}, 'jaw': {'rot': (22, 0, 0)}}

    def copy():
        return {k: dict(v) for k, v in base.items()}
    # crouched to spring: arms swung back, knees bent
    a = copy()
    for side, sx in (('right', 1), ('left', -1)):
        hang_arm(a, side, sx, -35, -15, 10)
        place_leg(a, side, sx, 2.0 if sx > 0 else 0.5)
    # up at the edge: both hands on it, legs hanging
    b = copy()
    for side, sx in (('right', 1), ('left', -1)):
        place_arm(b, side, sx, (edge + 0.5, -max(1.0, ahead - 0.6)), flare=14, curl=-25)
        b[side + '_leg'] = {'rot': (6 if sx > 0 else -4, 0, 4 * sx)}
        b[side + '_shin'] = {'rot': (-14 if sx > 0 else -6, 0, 0)}
    # hauling over: hands pushing down on the roof, the right knee up onto it
    c = copy()
    for side, sx in (('right', 1), ('left', -1)):
        place_arm(c, side, sx, (max(edge, -2.0) + 1.0, -max(2.0, ahead + 4.0)), flare=16, curl=-25)
    place_leg(c, 'right', 1, 5.0, 5.0)
    place_leg(c, 'left', -1, -0.5, 0.5)
    # standing on the roof
    d = copy()
    for side, sx in (('right', 1), ('left', -1)):
        hang_arm(d, side, sx, 40 if sx > 0 else 28, 62 if sx > 0 else 50, 10)
        place_leg(d, side, sx, 1.0 if sx > 0 else 0.2)
    if s < 0.45:
        return mix(a, b, smooth((s - 0.25) / 0.2))
    if s < 1.1:
        return mix(b, c, smooth((s - 0.8) / 0.3))
    return mix(c, d, smooth((s - 1.1) / 0.2))


# --------------------------------------------------------------------------------------------------------- barriers
# In over an arena barrier's fence, its boards torn off (MinecraftZombies' BarrierClimbs). The fence stands in the bottom
# block of a window two blocks high (its top rail at FENCE_TOP), so the way in is the one-block gap over it, under the
# lintel (GAP_TOP). barrier_climb_1..3 (below): over it side on, a leg at a time. barrier_vault (sprinters): a dive
# through the gap, hands planted on the rail, body flat, knees tucked over it, landing running on the inside.
# The server moves the zombie along these paths as they play: (seconds, blocks out from the middle of the fence on the
# zombies' side (- inside), the feet's height above the floor). Keep them in step with BarrierClimbs in MinecraftZombies.
FENCE_TOP = 16.0
GAP_TOP = 32.0
BARRIER_VAULT_LEN = 0.8
BARRIER_VAULT_PATH = [(0.0, 1.9, 0.0), (0.15, 1.25, 0.12), (0.32, 0.5, 0.55), (0.48, -0.3, 0.6), (0.65, -1.05, 0.05),
                      (0.8, -1.6, 0.0)]


def path_at(path, s):
    return (keyed([(t, o) for t, o, _ in path], s), keyed([(t, y) for t, _, y in path], s))


def about_hips(pitch, lift=0.0, roll=0.0):
    """The root turned `pitch` about the hips (not the feet, its pivot), the hips `lift` pixels up."""
    y, z = turn(12, 0, pitch)
    return {'rot': (pitch, 0, roll), 'pos': (0, 12 - y + lift, -z)}


def leg(p, side, sx, thigh, shin, out=6.0, foot=None):
    """A leg by its angles: thigh forward of straight down, the shin bent back from it (degrees), `out` to the side."""
    p[side + '_leg'] = {'rot': (thigh, 0, out * sx)}
    p[side + '_shin'] = {'rot': (-shin, 0, 0)}
    p[side + '_foot'] = {'rot': (-(thigh - shin) if foot is None else foot, 0, 0)}


def rail(s, path, ahead=0.0):
    """The top of the rail from the feet at time s (y, z in the side view: z back), `ahead` pixels nearer than its middle."""
    out, y = path_at(path, s)
    return FENCE_TOP - y * 16 + 1.8, -(out * 16 - ahead)


def barrier_vault_fn(s):
    P = BARRIER_VAULT_PATH

    def body(pitch, torso, chest, head, jaw=26):
        return {'root': about_hips(pitch), 'torso': {'rot': (torso, 0, 0)}, 'chest': {'rot': (chest, 0, 0)},
                'hi_head': {'rot': (head, 0, 0)}, 'jaw': {'rot': (jaw, 0, 0)}}

    # running in: leant right over, arms thrust-stroking back
    a = body(-18, -14, -6, 34)
    for side, sx in (('right', 1), ('left', -1)):
        hang_arm(a, side, sx, -40 if sx > 0 else 25, -10 if sx > 0 else 70, 12)
    leg(a, 'right', 1, 38, 50, out=4)
    leg(a, 'left', -1, -30, 40, out=4)
    # take-off: crouched over, both arms flung forward at the rail
    b = body(-34, -12, -6, 50)
    for side, sx in (('right', 1), ('left', -1)):
        hang_arm(b, side, sx, 120, 135, 14)
    leg(b, 'right', 1, 50, 70, out=6)
    leg(b, 'left', -1, -12, 30, out=6)
    # flat out through the gap, hands planted on the rail, legs trailing
    c = body(-84, 0, -4, 72)
    for side, sx in (('right', 1), ('left', -1)):
        place_arm(c, side, sx, rail(s, P, 0.0), flare=22, curl=-30)
    leg(c, 'right', 1, 4, 8, out=8)
    leg(c, 'left', -1, -4, 4, out=8)
    # over the rail: knees tucked up under it, arms swinging through ahead
    d = body(-62, -6, -4, 62)
    for side, sx in (('right', 1), ('left', -1)):
        hang_arm(d, side, sx, 118, 128, 16)
    leg(d, 'right', 1, 110, 140, out=10)
    leg(d, 'left', -1, 100, 140, out=10)
    # landing: feet out front, crouched
    e = body(-14, -16, -8, 34)
    for side, sx in (('right', 1), ('left', -1)):
        hang_arm(e, side, sx, 70, 95, 22)
    leg(e, 'right', 1, 58, 70, out=8)
    leg(e, 'left', -1, 42, 62, out=8)
    # running on
    f = body(-16, -14, -6, 34)
    for side, sx in (('right', 1), ('left', -1)):
        hang_arm(f, side, sx, 25 if sx > 0 else -40, 70 if sx > 0 else -10, 12)
    leg(f, 'right', 1, -30, 40, out=4)
    leg(f, 'left', -1, 38, 50, out=4)
    if s < 0.15:
        return mix(a, b, smooth(s / 0.15))
    if s < 0.32:
        return mix(b, c, smooth((s - 0.15) / 0.17))
    if s < 0.48:
        return mix(c, d, smooth((s - 0.32) / 0.16))
    if s < 0.65:
        return mix(d, e, smooth((s - 0.48) / 0.17))
    return mix(e, f, smooth((s - 0.65) / 0.15))


# --------------------------------------------------------------------------------------------- over the fence side on
# barrier_climb_1..3: over the fence side on, as one steps over a rail, not bent over it. Turned side on to it, one hand
# on the rail, leaning away from the window and the near leg swung up sideways over the rail and down inside; astride it,
# ducking under the window's top as the weight goes over onto that leg; leaning the other way, the other hand on the
# rail, the other leg swung over; turned back to face in, and away at the players. (Leaning out to the side also takes
# the head out from under the window's top: the gap over the fence is only a block.) 1 leads with the right leg, 2 is its
# mirror (the left), 3 a quicker, wilder one: a hop up onto it, a deeper lean, the free arm clawing.
# The server moves the zombie along BARRIER_CLIMB_PATH (1 and 2) or BARRIER_CLIMB3_PATH (3), as before.
SIDE_LEN = 1.7
SIDE_PATH = [(0.0, 0.85, 0.0), (0.3, 0.68, 0.33), (0.45, 0.6, 0.39), (0.6, 0.5, 0.4), (0.9, 0.08, 0.39),
             (1.05, -0.08, 0.37), (1.2, -0.3, 0.35), (1.35, -0.55, 0.3), (1.5, -0.68, 0.12), (1.7, -0.92, 0.0)]
HOP = 0.82  # how much quicker 3 is
BARRIER_CLIMB_PATH = SIDE_PATH
BARRIER_CLIMB3_PATH = [(round(t * HOP, 3), o, y) for t, o, y in SIDE_PATH]
BARRIER_CLIMB_LEN, BARRIER_CLIMB3_LEN = SIDE_LEN, round(SIDE_LEN * HOP, 3)
TURN = 90.0  # side on: the right side to the fence


def _rotz(x, y, deg, pivot_y):
    """(x, y) turned about z through (0, pivot_y) by a Blockbench Z angle (positive takes the top towards -x)."""
    a = math.radians(deg)
    y -= pivot_y
    return x * math.cos(a) - y * math.sin(a), x * math.sin(a) + y * math.cos(a) + pivot_y


def side_arm(p, side, target, lift):
    """Two-bone IK across the body (x, y: x to its right, y up from the feet): the shoulder's arm reaching `target`,
    turned out to the side (the body's lean, torso and chest Z, taken into account). The hand on whatever it holds."""
    sx = 1 if side == 'right' else -1
    roll_t, roll_c = p['torso']['rot'][2], p['chest']['rot'][2]
    x, y = _rotz(5 * sx, 22, roll_c, 17.5)
    x, y = _rotz(x, y, roll_t, 12)
    y += lift
    dx, dy = target[0] - x, target[1] - y
    r = min(ARM_UPPER + ARM_LOWER - 0.01, max(abs(ARM_UPPER - ARM_LOWER) + 0.01, math.hypot(dx, dy)))
    line = math.degrees(math.atan2(dx, -dy))  # 0 straight down, + towards +x
    a = math.degrees(math.acos((ARM_UPPER ** 2 + r * r - ARM_LOWER ** 2) / (2 * ARM_UPPER * r)))
    b = math.degrees(math.acos((ARM_LOWER ** 2 + r * r - ARM_UPPER ** 2) / (2 * ARM_LOWER * r)))
    # the elbow bending out, away from the body
    upper, lower = (line + a, line - b) if sx > 0 else (line - a, line + b)
    p[side + '_arm'] = {'rot': (0, 0, upper - roll_t - roll_c)}
    p[side + '_forearm'] = {'rot': (0, 0, lower - upper)}
    p[side + '_hand'] = {'rot': (0, 0, 0)}


def mirror(p):
    """The same pose the other way round: right and left swapped, turned and leaning the other way."""
    out = {}
    for bone, ch in p.items():
        name = bone.replace('right', '#').replace('left', 'right').replace('#', 'left')
        out[name] = {}
        for k, v in ch.items():
            if k == 'rot':
                out[name][k] = (v[0], -v[1], -v[2])
            elif k == 'pos':
                out[name][k] = (-v[0], v[1], v[2])
            else:
                out[name][k] = v
    return out


def side_climb_fn(wild=False):
    path = BARRIER_CLIMB3_PATH if wild else SIDE_PATH
    k = HOP if wild else 1.0
    lean = 52 if wild else 44

    def f(s):
        u = s / k  # (the moments below are 1's: 3 runs them quicker)
        out, y = path_at(path, s)
        lift = y * 16
        fence = out * 16          # the fence, across the body (side on, its right side to it)
        rail_y = FENCE_TOP - lift  # the top of the rail, from the hips' feet

        def body(turn, pitch, roll, head_turn, head=10, jaw=22):
            return {'root': {'rot': (0, turn, 0), 'pos': (0, 0, 0)},
                    'torso': {'rot': (pitch, 0, roll)}, 'chest': {'rot': (pitch * 0.4, 0, roll * 0.35)},
                    'hi_head': {'rot': (head, head_turn, -roll * 0.5)}, 'jaw': {'rot': (jaw, 0, 0)}}

        def claw(p, side, up):
            sx = 1 if side == 'right' else -1
            hang_arm(p, side, sx, up, up + 25, 22)

        def free(p, side):
            if wild:
                w = math.sin(u * 14)
                claw(p, side, 95 + 25 * w)
            else:
                claw(p, side, 60)

        # walking up to it, still facing in, the right hand going to the rail
        a = body(0, -10, 0, 0)
        place_arm(a, 'right', 1, rail(s, path, 1.5), flare=14, curl=-25)
        free(a, 'left')
        place_leg(a, 'right', 1, 1.2, 0.0)
        place_leg(a, 'left', -1, 0.0, 0.0)
        # pulled up on the rail as it turns side on, the right knee tucked up (forward, along the window, clear of the
        # rail) until its hips are over the rail's top
        a2 = body(TURN * 0.85, -8, lean * 0.5, -30)
        side_arm(a2, 'right', (fence, rail_y + 1.5), 0)
        free(a2, 'left')
        a2['right_leg'] = {'rot': (95, 0, 20)}
        a2['right_shin'] = {'rot': (-110, 0, 0)}
        a2['right_foot'] = {'rot': (15, 0, 0)}
        a2['left_leg'] = {'rot': (-10, 0, -6)}
        a2['left_shin'] = {'rot': (-20, 0, 0)}
        # swinging out to the side, the shin still folded under it
        a3 = body(TURN, -7, lean * 0.8, -36)
        side_arm(a3, 'right', (fence, rail_y + 1.5), 0)
        free(a3, 'left')
        a3['right_leg'] = {'rot': (55, 0, 75)}
        a3['right_shin'] = {'rot': (-100, 0, 0)}
        a3['right_foot'] = {'rot': (10, 0, 0)}
        a3['left_leg'] = {'rot': (-6, 0, -8)}
        a3['left_shin'] = {'rot': (-14, 0, 0)}
        # side on, the right hand on the rail beside it, leaning away, the right leg swung out sideways over the rail
        b = body(TURN, -6, lean, -40)
        side_arm(b, 'right', (fence, rail_y + 1.5), 0)
        free(b, 'left')
        b['right_leg'] = {'rot': (0, 0, 95)}
        b['right_shin'] = {'rot': (0, 0, 0)}
        b['right_foot'] = {'rot': (0, 0, 0)}
        b['left_leg'] = {'rot': (0, 0, -8)}
        b['left_shin'] = {'rot': (-10, 0, 0)}
        b['left_foot'] = {'rot': (10, 0, 0)}
        # astride it, still leaning away: the right leg down inside, the left out behind
        c = body(TURN, -8, lean * 0.9, -50)
        side_arm(c, 'right', (fence + 1.5, rail_y + 1.5), 0)
        free(c, 'left')
        c['right_leg'] = {'rot': (0, 0, 32)}
        c['right_shin'] = {'rot': (-12, 0, 0)}
        c['left_leg'] = {'rot': (0, 0, -32)}
        c['left_shin'] = {'rot': (-12, 0, 0)}
        # ducking under the window's top as the weight goes over onto the right leg, both hands down on the rail
        d = body(TURN, -62, 0, -30, head=40)
        side_arm(d, 'right', (fence + 3, rail_y + 1.5), 0)
        side_arm(d, 'left', (fence - 3, rail_y + 1.5), 0)
        d['right_leg'] = {'rot': (0, 0, 26)}
        d['left_leg'] = {'rot': (0, 0, -40)}
        d['left_shin'] = {'rot': (-20, 0, 0)}
        # leaning the other way, in over the right leg, the left hand on the rail: the left leg swung up over it
        e = body(TURN, -6, -lean, -60)
        side_arm(e, 'left', (fence, rail_y + 1.5), 0)
        free(e, 'right')
        e['right_leg'] = {'rot': (0, 0, 10)}
        e['right_shin'] = {'rot': (-8, 0, 0)}
        e['left_leg'] = {'rot': (0, 0, -95)}
        e['left_shin'] = {'rot': (0, 0, 0)}
        # turning on the right foot to face in, the left leg carried round high, over the rail, knee up in front
        f2 = body(TURN * 0.25, -32, -14, -10, head=24)  # (still ducked under the window's top)
        claw(f2, 'right', 60)
        claw(f2, 'left', 50)
        place_leg(f2, 'right', 1, 0.5, -lift)
        f2['left_leg'] = {'rot': (95, 0, -15)}
        f2['left_shin'] = {'rot': (-85, 0, 0)}
        f2['left_foot'] = {'rot': (-10, 0, 0)}
        # facing in, the left foot coming down in front
        g = body(0, -14, 0, 0)
        claw(g, 'right', 55)
        claw(g, 'left', 45)
        place_leg(g, 'right', 1, 0.5, -lift)
        place_leg(g, 'left', -1, 3.0, -lift + 2.0)
        # away at the players, leaning into a run
        h = body(0, -20, 0, 0, head=24, jaw=30)
        claw(h, 'right', 70)
        claw(h, 'left', 55)
        place_leg(h, 'right', 1, -0.5)
        place_leg(h, 'left', -1, 3.5, 1.0)
        if wild:
            # a hop up onto it: crouched to spring as it turns; the head lolling about all the way; landing in a stumble,
            # down on one knee for a moment, lurching on
            b['torso']['rot'] = (-14, 0, lean)
            loll = 14 * math.sin(u * 9)
            for pose in (a2, a3, b, c, e, f2):
                hx, hy, hz = pose['hi_head']['rot']
                pose['hi_head'] = {'rot': (hx, hy + loll, hz + loll * 0.8)}
            g['torso'] = {'rot': (-30, 0, 12)}
            place_leg(g, 'right', 1, 0.5, -lift)
            place_leg(g, 'left', -1, 4.5, -lift + 4.0)
            h['torso'] = {'rot': (-28, 0, -8)}
        if u < 0.3:
            return mix(a, a2, smooth(u / 0.3))
        if u < 0.45:
            return mix(a2, a3, smooth((u - 0.3) / 0.15))
        if u < 0.6:
            return mix(a3, b, smooth((u - 0.45) / 0.15))
        if u < 0.9:
            return mix(b, c, smooth((u - 0.6) / 0.3))
        # (still leaning out as it starts to duck, and already leaning the other way as it comes up: the head goes down
        # and round under the window's top, never straight up through it)
        cd = mix(c, d, 0.5)
        cd['torso'] = {'rot': (-56, 0, lean * 0.6)}
        cd['chest'] = {'rot': (-22, 0, lean * 0.2)}
        de = mix(d, e, 0.5)
        de['torso'] = {'rot': (-56, 0, -lean * 0.6)}
        de['chest'] = {'rot': (-22, 0, -lean * 0.2)}
        if u < 0.97:
            return mix(c, cd, smooth((u - 0.9) / 0.07))
        if u < 1.05:
            return mix(cd, d, smooth((u - 0.97) / 0.08))
        if u < 1.12:
            return mix(d, de, smooth((u - 1.05) / 0.07))
        if u < 1.2:
            return mix(de, e, smooth((u - 1.12) / 0.08))
        if u < 1.35:
            return mix(e, f2, smooth((u - 1.2) / 0.15))
        if u < 1.5:
            return mix(f2, g, smooth((u - 1.35) / 0.15))
        return mix(g, h, smooth((u - 1.5) / 0.2))
    return f


def barrier_climb_variants():
    """(name, length, the pose at time s) of the three ways over (and barrier_climb, for mods before 1.8.18: 1's)."""
    one = side_climb_fn()
    return [('barrier_climb', SIDE_LEN, one), ('barrier_climb_1', SIDE_LEN, one),
            ('barrier_climb_2', SIDE_LEN, lambda s: mirror(one(s))),
            ('barrier_climb_3', BARRIER_CLIMB3_LEN, side_climb_fn(True))]
