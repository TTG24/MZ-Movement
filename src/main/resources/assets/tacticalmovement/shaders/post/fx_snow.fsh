#version 330
#extension GL_ARB_separate_shader_objects : require

#include <tacticalmovement:screenfx.glsl>

// In a snow area: frost creeping in from the edges, a few flakes drifting across the glass, a cold cast.

// Sharp frost feathers: the distance to the nearest cell border of a jittered grid
float crystals(vec2 p) {
    vec2 i = floor(p);
    float near = 8.0, next = 8.0;
    for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
            vec2 c = i + vec2(float(x), float(y));
            float d = length(p - c - vec2(hash(c), hash(c + 19.7)));
            if (d < near) {
                next = near;
                near = d;
            } else if (d < next) {
                next = d;
            }
        }
    }
    return 1.0 - smoothstep(0.0, 0.18, next - near);
}

void main() {
    float t = seconds();
    float a = clamp(Strength, 0.0, 1.0);
    vec2 p = square(texCoord);
    vec2 warp = vec2(fbm(p * 6.0), fbm(p * 6.0 + 4.0)) - 0.5;

    // how far in from the nearest edge, ragged
    float inward = min(min(texCoord.x, 1.0 - texCoord.x) * OutSize.x / OutSize.y, min(texCoord.y, 1.0 - texCoord.y));
    float reach = 0.04 + 0.19 * a;
    a *= areaShown(texCoord);
    float frost = smoothstep(reach, 0.0, inward + (fbm(p * 7.0) - 0.5) * 0.22);

    float veins = max(crystals(p * 16.0 + warp * 2.5), 0.7 * crystals(p * 37.0 + warp * 4.0));
    vec2 uv = texCoord + warp * 0.018 * frost * a;
    vec3 col = scene(uv);

    col = mix(col, vec3(grey(col)) * vec3(0.86, 0.96, 1.12), 0.30 * a);
    vec3 ice = vec3(0.78, 0.88, 0.98);
    col = mix(col, ice, frost * a * (0.35 + 0.55 * veins));

    for (int k = 0; k < 3; k++) {
        float size = 0.20 - 0.05 * float(k);
        vec2 q = p + vec2(sin(t * 0.4 + float(k) * 2.0) * 0.08 + t * 0.015, t * (0.05 + 0.025 * float(k)));
        vec2 c = floor(q / size);
        vec2 at = (c + 0.2 + 0.6 * vec2(hash(c + float(k)), hash(c + 5.0 + float(k)))) * size;
        float flake = smoothstep(0.006, 0.001, length(q - at)) * step(0.55, hash(c + 9.0 + float(k)));
        col = mix(col, vec3(0.95), flake * a * 0.8);
    }
    fragColor = vec4(col, 1.0);
}
