// Shared by the screen effects (shaders/post/fx_*.fsh): the inputs every one has, and noise.
// Each pass reads the finished world picture (before the HUD) and writes it back changed. Strength 0..1 comes from the
// post_effect file in use (tools/screenfx.py writes one per strength step).

#include <minecraft:globals.glsl>

uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
};

layout(std140) uniform FxConfig {
    float Strength;
};

layout(location = 0) out vec4 fragColor;

// Seconds (the game's day clock: it wraps once every 20 minutes)
float seconds() {
    return GameTime * 1200.0;
}

// Screen position with square units: y 0 (bottom) to 1 (top), x 0 to the aspect ratio
vec2 square(vec2 uv) {
    return vec2(uv.x * OutSize.x / OutSize.y, uv.y);
}

float hash(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x),
               mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
}

float fbm(vec2 p) {
    float sum = 0.0;
    float amp = 0.5;
    for (int i = 0; i < 4; i++) {
        sum += amp * noise(p);
        p = p * 2.03 + vec2(17.1, 9.2);
        amp *= 0.5;
    }
    return sum;
}

// 0 in the middle of the screen, 1 at the corners
float edge(vec2 uv) {
    return clamp(length(uv - 0.5) * 1.414, 0.0, 1.0);
}

// How much of an effect shows here, so that it stays off what you are looking at: none in an oval around the middle of the
// screen (CLEAR of the way out to the sides), rising to all of it at the sides, top, bottom and corners
const float CLEAR = 0.60;

float outer(vec2 uv) {
    float d = length((uv - 0.5) * 2.0); // 0 in the middle, 1 halfway along each side of the screen
    return smoothstep(CLEAR, 1.10, d);
}

// The same for the area effects (snow, fire, water, dust, mist, sand), which stay on for as long as you are in one: a narrower
// band, none inside AREA_CLEAR (nearly out to the middle of each side), all of it only out in the corners
const float AREA_CLEAR = 0.86;
const float AREA_FULL = 1.32;

float areaShown(vec2 uv) {
    float d = length((uv - 0.5) * 2.0);
    return smoothstep(AREA_CLEAR, AREA_FULL, d);
}

vec3 scene(vec2 uv) {
    return texture(InSampler, clamp(uv, vec2(0.001), vec2(0.999))).rgb;
}

float grey(vec3 c) {
    return dot(c, vec3(0.299, 0.587, 0.114));
}
