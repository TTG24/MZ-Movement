#version 330
#extension GL_ARB_separate_shader_objects : require

#include <tacticalmovement:screenfx.glsl>

// In a fog area: thick smoke from a fire (SmokeFog). Everything fades into the smoke with distance, read from the depth
// buffer, so you can only see Far blocks (with a shader pack too, which ignores the game's own fog). Big dark billows roll
// slowly through it with lighter shreds in front, the picture goes dull and warm, a dim glow comes up from below as if
// something burns nearby, and now and then an ember drifts up. Strength (0..1) is how thick it is: 0 at the far end of
// SmokeFog's ladder, 1 at the near end.
//
// Through a window the depth is the glass's, so with Vanilla on (SmokeFog's fogv_ files) the game's own fog has already
// fogged everything by its own distance as it was drawn, behind glass too: from START to REACH times Far, in about the
// smoke's colour, faded in the same way. Then only what the smoke has on top of that is added here.

uniform sampler2D DepthSampler;
// The average colour of the whole picture, one pixel (fx_fog_light.fsh)
uniform sampler2D LightSampler;

layout(std140) uniform FogConfig {
    float Far;
    // 1 if the game's fog was set to the smoke too (SmokeFog.intoGameFog), else 0
    float Vanilla;
};

const vec3 SMOKE = vec3(0.42, 0.38, 0.34);
const vec3 GLOW = vec3(1.00, 0.42, 0.12);
const vec3 EMBER = vec3(1.00, 0.55, 0.18);
// The game's near plane; its depth is reversed (1 there, 0 at the far end), so distance is about NEAR / depth
const float NEAR = 0.05;
// The game's fog (SmokeFog.START, REACH): from START * REACH * Far to REACH * Far
const float START = 0.08;
const float REACH = 1.15;

// How far away the thing at this pixel is, in blocks (along the ray, as the game's own fog measures it)
float distanceAt(vec2 uv) {
    float depth = texture(DepthSampler, uv).r;
    float along = NEAR / max(depth, 1.0e-7);
    // the ray to a pixel off the middle is longer than its depth (the usual 70 degree view)
    vec2 off = (uv * 2.0 - 1.0) * vec2(0.70 * OutSize.x / OutSize.y, 0.70);
    return along * sqrt(1.0 + dot(off, off));
}

void main() {
    float t = seconds();
    float a = clamp(Strength, 0.0, 1.0);
    vec2 p = square(texCoord);
    vec3 col = scene(texCoord);

    // how much light is about, from the whole picture on average: the smoke is as dark as the night around it
    vec3 around = texture(LightSampler, vec2(0.5)).rgb;
    float light = clamp(0.30 + 1.2 * grey(around), 0.15, 1.0);

    // the far layer: big slow billows, folded into each other
    vec2 warp = vec2(fbm(p * 0.9 + vec2(t * 0.020, 0.0)), fbm(p * 0.9 + vec2(3.7, t * 0.015)));
    float billow = fbm(p * 1.1 + warp * 1.8 + vec2(t * 0.045, t * 0.010));
    // the near layer: smaller shreds going faster, the other way
    vec2 warp2 = vec2(fbm(p * 2.2 - vec2(t * 0.05, 1.3)), fbm(p * 2.2 + vec2(7.1, -t * 0.04)));
    float shred = fbm(p * vec2(2.6, 3.4) + warp2 * 1.2 + vec2(-t * 0.11, t * 0.03));
    float far = smoothstep(0.25, 0.80, billow);
    float near = smoothstep(0.45, 0.85, shred);
    vec3 smoke = SMOKE * light * (0.80 + 0.30 * far + 0.12 * near);

    // dull, warm and a little darker, as through smoke
    col = mix(col, vec3(grey(col)) * vec3(1.06, 0.98, 0.90), 0.40 * a);
    col *= 1.0 - 0.15 * a;

    // fading into the smoke with distance, as the game's fog does: from a little way out to all of it at Far. The billows
    // move the edge in and out a little, so it isn't a flat wall
    float reach = Far * (0.85 + 0.30 * far);
    float start = reach * START;
    float d = distanceAt(texCoord);
    float fadeIn = smoothstep(0.0, 0.3, a);
    float fogged = clamp((d - start) / (reach - start), 0.0, 1.0) * fadeIn;
    if (Vanilla > 0.5 && fogged < 0.9999) {
        // as much as the game's fog already did here (never more than the smoke wants: REACH is the billows' farthest)
        float game = Far * REACH;
        float done = clamp((d - game * START) / (game - game * START), 0.0, 1.0) * fadeIn;
        fogged = clamp((fogged - done) / max(1.0 - done, 1.0e-4), 0.0, 1.0);
    }
    col = mix(col, smoke, fogged);

    // the veil right in front of you, thicker where the billows roll, a touch thinner in the very middle so you can aim
    float cover = (0.12 + 0.22 * far + 0.14 * near) * (0.88 + 0.12 * edge(texCoord));
    col = mix(col, smoke, clamp(cover * a, 0.0, 0.6));

    // the glow of fire below, flickering
    float low = 1.0 - smoothstep(0.0, 0.55, texCoord.y);
    float flicker = 0.75 + 0.25 * noise(vec2(t * 2.3, 0.0)) + 0.15 * noise(vec2(t * 7.0, 4.0));
    col += GLOW * low * low * flicker * (0.08 + 0.06 * far) * a * light;

    // embers: a sparse grid moving up and sideways, one spark in a few of its cells
    vec2 drift = vec2(t * 0.05 + 0.03 * sin(t * 0.4 + p.y * 3.0), -t * 0.12);
    vec2 grid = (p + drift) * vec2(11.0, 7.0);
    vec2 cell = floor(grid);
    float pick = hash(cell);
    if (pick > 0.90) {
        vec2 spot = vec2(hash(cell + 13.1), hash(cell + 41.7)) * 0.6 + 0.2;
        float d = length((fract(grid) - spot) * vec2(11.0, 7.0) / 7.0);
        float blink = 0.5 + 0.5 * sin(t * (3.0 + pick * 9.0) + pick * 40.0);
        col += EMBER * smoothstep(0.035, 0.0, d) * blink * 0.9 * a * (0.6 + 0.4 * low);
    }

    fragColor = vec4(col, 1.0);
}
