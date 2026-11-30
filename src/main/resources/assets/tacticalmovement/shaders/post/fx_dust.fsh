#version 330
#extension GL_ARB_separate_shader_objects : require

#include <tacticalmovement:screenfx.glsl>

// In a dust area: a dry tan haze rolling by, grit in the air, colours washed out and the corners dimmed.

void main() {
    float t = seconds();
    float a = clamp(Strength, 0.0, 1.0) * areaShown(texCoord);
    vec2 p = square(texCoord);
    vec3 col = scene(texCoord);

    col = mix(col, vec3(grey(col)) * vec3(1.12, 0.97, 0.74), 0.48 * a);
    float haze = fbm(p * 2.6 + vec2(-t * 0.16, sin(t * 0.11)));
    float cover = a * (0.07 + 0.34 * smoothstep(0.30, 0.80, haze)) * (0.4 + 0.6 * edge(texCoord));
    col = mix(col, vec3(0.67, 0.55, 0.37), cover);

    for (int k = 0; k < 3; k++) {
        float size = 0.075 - 0.017 * float(k);
        vec2 q = p + vec2(-t * (0.05 + 0.04 * float(k)), sin(t * 0.7 + p.x * 4.0 + float(k)) * 0.025);
        vec2 c = floor(q / size);
        vec2 at = (c + 0.2 + 0.6 * vec2(hash(c + float(k) * 5.0), hash(c + 3.0 + float(k)))) * size;
        float grit = smoothstep(0.0028, 0.0006, length(q - at)) * step(0.72, hash(c + 21.0 + float(k)));
        col = mix(col, vec3(0.93, 0.82, 0.60), grit * a * 0.75);
    }

    col *= 1.0 - 0.38 * a * smoothstep(0.45, 1.0, edge(texCoord));
    col += (hash(p * 400.0 + fract(t) * 91.0) - 0.5) * 0.07 * a;
    fragColor = vec4(col, 1.0);
}
