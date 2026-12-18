"""The screen effects' post_effect files: one per effect per strength step (a post effect's settings are fixed in its
file, so the mod picks the file for the strength it wants: ScreenFx).

The fog (SmokeFog) is different: one file per rung of a ladder of view distances, and it reads the depth buffer. Two
sets: fog_N for when it does all the fogging itself, fogv_N for when the game's own fog was set to the smoke too (Vanilla).

Usage: python -I tools/screenfx.py
"""
import json
import math
import os

EFFECTS = ('bile', 'scream', 'scratch', 'snow', 'fire', 'water', 'dust', 'mist', 'sand')
STEPS = 20  # must match ScreenFx.STEPS
# must match SmokeFog.RUNGS, LADDER_FAR and LADDER_NEAR
FOG_RUNGS = 201
FOG_FAR = 512.0
FOG_NEAR = 5.2
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets',
                   'tacticalmovement', 'post_effect', 'screenfx')

BLIT = {'vertex_shader': 'minecraft:core/screentriangle', 'fragment_shader': 'minecraft:post/blit',
        'inputs': [{'sampler_name': 'In', 'target': 'swap'}], 'output': 'minecraft:main',
        'uniforms': {'BlitConfig': [{'name': 'ColorModulate', 'type': 'vec4', 'value': [1.0, 1.0, 1.0, 1.0]}]}}


def config(effect, strength):
    return {
        'targets': {'swap': {}},
        'passes': [
            {'vertex_shader': 'minecraft:core/screentriangle', 'fragment_shader': 'tacticalmovement:post/fx_' + effect,
             'inputs': [{'sampler_name': 'In', 'target': 'minecraft:main'}], 'output': 'swap',
             'uniforms': {'FxConfig': [{'name': 'Strength', 'type': 'float', 'value': round(strength, 4)}]}},
            BLIT,
        ],
    }


def fog(rung, vanilla):
    """Rung 1 sees FOG_FAR blocks, the last FOG_NEAR; Strength (the smoke on the screen) goes 0 to 1 up the ladder.

    First the picture is averaged down to one pixel (picture -> 64x36 -> 1x1, fx_fog_light), for how bright the smoke is.
    """
    up = (rung - 1) / (FOG_RUNGS - 1)
    far = FOG_FAR * math.pow(FOG_NEAR / FOG_FAR, up)
    return {
        'targets': {'swap': {}, 'light_small': {'width': 64, 'height': 36}, 'light': {'width': 1, 'height': 1}},
        'passes': [
            {'vertex_shader': 'minecraft:core/screentriangle', 'fragment_shader': 'tacticalmovement:post/fx_fog_light',
             'inputs': [{'sampler_name': 'In', 'target': 'minecraft:main', 'bilinear': True}], 'output': 'light_small'},
            {'vertex_shader': 'minecraft:core/screentriangle', 'fragment_shader': 'tacticalmovement:post/fx_fog_light',
             'inputs': [{'sampler_name': 'In', 'target': 'light_small', 'bilinear': True}], 'output': 'light'},
            {'vertex_shader': 'minecraft:core/screentriangle', 'fragment_shader': 'tacticalmovement:post/fx_fog',
             'inputs': [{'sampler_name': 'In', 'target': 'minecraft:main'},
                        {'sampler_name': 'Depth', 'target': 'minecraft:main', 'use_depth_buffer': True},
                        {'sampler_name': 'Light', 'target': 'light'}],
             'output': 'swap',
             'uniforms': {'FxConfig': [{'name': 'Strength', 'type': 'float', 'value': round(up, 4)}],
                          'FogConfig': [{'name': 'Far', 'type': 'float', 'value': round(far, 3)},
                                        {'name': 'Vanilla', 'type': 'float', 'value': 1.0 if vanilla else 0.0}]}},
            BLIT,
        ],
    }


def write(name, data):
    with open(os.path.join(OUT, name + '.json'), 'w', newline='\n') as f:
        json.dump(data, f, indent=1)


os.makedirs(OUT, exist_ok=True)
for effect in EFFECTS:
    for step in range(1, STEPS + 1):
        write('%s_%d' % (effect, step), config(effect, step / STEPS))
for rung in range(1, FOG_RUNGS + 1):
    write('fog_%d' % rung, fog(rung, False))
    write('fogv_%d' % rung, fog(rung, True))
print('wrote', len(EFFECTS) * STEPS + 2 * FOG_RUNGS, 'files')
