#version 330
#extension GL_ARB_separate_shader_objects : require

#include <tacticalmovement:screenfx.glsl>

// In a water area: drops landing on the glass, each a little lens, some sliding down, and a damp blue cast.

void main() {
    float t = seconds();
    float a = clamp(Strength, 0.0, 1.0);
    vec2 p = square(texCoord);
    vec2 bend = vec2(0.0);
    float rim = 0.0, shine = 0.0, wet = 0.0;

    for (int layer = 0; layer < 3; layer++) {
        float size = 0.23 - 0.065 * float(layer);
        vec2 cell = floor(p / size);
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                vec2 c = cell + vec2(float(x), float(y));
                float h = hash(c + float(layer) * 23.0);
                // each place gets a drop now and then: it lands, stays, fades
                float life = fract(t * (0.10 + 0.12 * h) + h * 7.0);
                float cycle = floor(t * (0.10 + 0.12 * h) + h * 7.0);
                vec2 at = (c + 0.25 + 0.5 * vec2(hash(c + cycle), hash(c + cycle + 4.0))) * size;
                vec2 uvAt = vec2(at.x * OutSize.y / OutSize.x, at.y);
                if (hash(c + cycle * 3.0 + 8.0) > 0.58 * areaShown(uvAt) * a) {
                    continue;
                }
                float r = size * (0.10 + 0.14 * hash(c + 2.0));
                float slide = layer == 0 && h > 0.55 ? smoothstep(0.35, 1.0, life) * size * 1.2 : 0.0;
                vec2 d = p - at + vec2(0.0, slide);
                d.y *= d.y > 0.0 && slide > 0.0 ? 0.55 : 1.0; // stretched out behind as it slides
                float fade = smoothstep(0.0, 0.03, life) * smoothstep(1.0, 0.7, life);
                float q = length(d) / r;
                float inside = smoothstep(1.0, 0.82, q) * fade;
                bend -= d * inside * (1.6 - q * 0.6);
                rim = max(rim, smoothstep(0.62, 0.92, q) * inside);
                shine = max(shine, smoothstep(0.32, 0.05, length(d / r - vec2(-0.3, 0.38))) * fade);
                wet = max(wet, inside);
            }
        }
    }

    float shown = areaShown(texCoord);
    a *= shown;
    bend *= shown;
    rim *= shown;
    shine *= shown;
    wet *= shown;
    bend.x *= OutSize.y / OutSize.x;
    vec2 ripple = (vec2(noise(p * 5.0 + t * 0.5), noise(p * 5.0 - t * 0.4)) - 0.5) * 0.002 * a;
    vec3 col = scene(texCoord + bend + ripple);
    col *= mix(vec3(1.0), vec3(0.90, 0.98, 1.08), a * (0.5 + 0.5 * edge(texCoord)));
    col *= 1.0 - 0.28 * rim;
    col += vec3(0.015, 0.025, 0.035) * wet;
    col += vec3(0.7, 0.8, 0.9) * shine * 0.32;
    fragColor = vec4(col, 1.0);
}
