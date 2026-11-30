"""The screen effects' post_effect files: one per effect per strength step (a post effect's settings are fixed in its
file, so the mod picks the file for the strength it wants: ScreenFx).

Usage: python -I tools/screenfx.py
"""
import json
import os

EFFECTS = ('bile', 'scream', 'snow', 'fire', 'water', 'dust', 'mist')
STEPS = 8  # must match ScreenFx.STEPS
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets',
                   'tacticalmovement', 'post_effect', 'screenfx')


def config(effect, strength):
    return {
        'targets': {'swap': {}},
        'passes': [
            {'vertex_shader': 'minecraft:core/screenquad', 'fragment_shader': 'tacticalmovement:post/fx_' + effect,
             'inputs': [{'sampler_name': 'In', 'target': 'minecraft:main'}], 'output': 'swap',
             'uniforms': {'FxConfig': [{'name': 'Strength', 'type': 'float', 'value': round(strength, 4)}]}},
            {'vertex_shader': 'minecraft:core/screenquad', 'fragment_shader': 'minecraft:post/blit',
             'inputs': [{'sampler_name': 'In', 'target': 'swap'}], 'output': 'minecraft:main',
             'uniforms': {'BlitConfig': [{'name': 'ColorModulate', 'type': 'vec4', 'value': [1.0, 1.0, 1.0, 1.0]}]}},
        ],
    }


os.makedirs(OUT, exist_ok=True)
for effect in EFFECTS:
    for step in range(1, STEPS + 1):
        with open(os.path.join(OUT, '%s_%d.json' % (effect, step)), 'w', newline='\n') as f:
            json.dump(config(effect, step / STEPS), f, indent=1)
print('wrote', len(EFFECTS) * STEPS, 'files')
