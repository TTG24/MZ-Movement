#version 330
#extension GL_ARB_separate_shader_objects : require

#include <tacticalmovement:screenfx.glsl>

// In a fire area: the air shimmering with heat, a flickering orange glow from below, sparks rising past.

void main() {
    float t = seconds();
    float a = clamp(Strength, 0.0, 1.0) * areaShown(texCoord);
    vec2 p = square(texCoord);

    float low = 1.0 - smoothstep(0.0, 0.85, texCoord.y);
    vec2 wave = vec2(noise(p * 13.0 - vec2(0.0, t * 3.2)), noise(p * 13.0 + 7.0 - vec2(0.0, t * 2.7))) - 0.5;
    vec2 uv = texCoord + wave * a * (0.0025 + 0.011 * low);
    vec3 col = scene(uv);

    col *= mix(vec3(1.0), vec3(1.09, 0.98, 0.86), a);
    float flicker = 0.82 + 0.18 * noise(vec2(t * 7.0, 0.5));
    float flames = fbm(vec2(p.x * 4.0, p.y * 5.0 - t * 1.5));
    float glow = smoothstep(0.45, 0.0, texCoord.y - 0.18 * flames) + 0.55 * smoothstep(0.55, 1.0, edge(texCoord));
    vec3 fire = mix(vec3(0.75, 0.14, 0.0), vec3(1.0, 0.55, 0.08), flames);
    col += fire * glow * a * flicker * 0.30;

    for (int k = 0; k < 3; k++) {
        float size = 0.17 - 0.035 * float(k);
        vec2 q = p + vec2(sin(p.y * 9.0 + t * 1.6 + float(k) * 3.0) * 0.02, -t * (0.11 + 0.05 * float(k)));
        vec2 c = floor(q / size);
        vec2 at = (c + 0.2 + 0.6 * vec2(hash(c + float(k) * 3.0), hash(c + 2.0 + float(k)))) * size;
        vec2 d = (q - at) * vec2(1.0, 0.55);
        float spark = smoothstep(0.0045, 0.0007, length(d)) * step(0.62, hash(c + 13.0 + float(k)));
        spark *= 0.5 + 0.5 * sin(t * 11.0 + hash(c) * 40.0);
        col += vec3(1.0, 0.6, 0.15) * spark * a * (0.35 + 0.65 * low) * 1.3;
    }
    fragColor = vec4(col, 1.0);
}
