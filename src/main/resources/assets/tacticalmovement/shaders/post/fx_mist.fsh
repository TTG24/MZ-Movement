#version 330
#extension GL_ARB_separate_shader_objects : require

#include <tacticalmovement:screenfx.glsl>

// In a mist area: pale wisps drifting across, thickest low and at the sides, the view gone soft and flat.

void main() {
    float t = seconds();
    float a = clamp(Strength, 0.0, 1.0) * areaShown(texCoord);
    vec2 p = square(texCoord);
    vec3 col = scene(texCoord);

    float side = edge(texCoord);
    // soft focus away from the middle
    vec2 r = vec2(OutSize.y / OutSize.x, 1.0) * 0.006 * a * side;
    vec3 soft = (scene(texCoord + vec2(r.x, 0.0)) + scene(texCoord - vec2(r.x, 0.0))
               + scene(texCoord + vec2(0.0, r.y)) + scene(texCoord - vec2(0.0, r.y))
               + scene(texCoord + r) + scene(texCoord - r)) / 6.0;
    col = mix(col, soft, a * smoothstep(0.2, 0.9, side));

    vec2 swirl = vec2(fbm(p * 2.0 + t * 0.07), fbm(p * 2.0 + 5.0 - t * 0.05));
    float wisps = fbm(p * vec2(1.7, 3.2) + swirl * 1.6 + vec2(t * 0.09, 0.0));
    float low = 1.0 - smoothstep(0.05, 0.75, texCoord.y);
    float cover = a * smoothstep(0.28, 0.78, wisps) * (0.16 + 0.42 * low + 0.24 * side);
    col = mix(col, vec3(grey(col)), 0.30 * a);
    col = mix(col, vec3(0.78, 0.81, 0.84), clamp(cover + 0.05 * a, 0.0, 0.72));
    fragColor = vec4(col, 1.0);
}
