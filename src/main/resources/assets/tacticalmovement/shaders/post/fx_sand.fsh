#version 330
#extension GL_ARB_separate_shader_objects : require

#include <tacticalmovement:screenfx.glsl>

// In a sandstorm area: a warm sand haze blowing through, sand driven sideways by the wind in long streaks, the odd
// gust sweeping a brighter band across, colours gone warm and the corners dimmed.

void main() {
    float t = seconds();
    float a = clamp(Strength, 0.0, 1.0) * areaShown(texCoord);
    vec2 p = square(texCoord);
    vec3 col = scene(texCoord);

    // the whole world seen through sand-coloured glass
    col = mix(col, vec3(grey(col)) * vec3(1.10, 0.93, 0.72), 0.42 * a);

    // the haze blowing by, streakier and faster than the dust's
    float haze = fbm(p * vec2(1.8, 2.4) + vec2(-t * 0.5, sin(t * 0.2) * 0.3));
    float gust = smoothstep(0.58, 0.95, fbm(p * 0.9 + vec2(-t * 0.85, t * 0.05)));
    float cover = a * (0.08 + 0.28 * smoothstep(0.35, 0.85, haze) + 0.30 * gust) * (0.45 + 0.55 * edge(texCoord));
    col = mix(col, vec3(0.86, 0.79, 0.59), clamp(cover, 0.0, 0.78));

    // sand driven by the wind: thin grains stretched into long horizontal streaks rushing across, the closer layers
    // faster, with only a slight downward drift
    for (int k = 0; k < 3; k++) {
        float size = 0.055 - 0.013 * float(k);
        vec2 q = p + vec2(t * (0.95 + 0.45 * float(k)), -t * (0.06 + 0.04 * float(k)) + sin(t * 0.8 + p.x * 3.0) * 0.02);
        vec2 c = floor(q / size);
        vec2 at = (c + 0.2 + 0.6 * vec2(hash(c + float(k) * 7.0), hash(c + 5.0 + float(k)))) * size;
        vec2 d = q - at;
        // less sensitive to the horizontal offset, so each grain is a streak laid along the wind
        float grain = smoothstep(0.0042, 0.0012, length(d * vec2(0.40, 2.4))) * step(0.62, hash(c + 31.0 + float(k)));
        col = mix(col, vec3(0.93, 0.85, 0.62), grain * a * 0.8);
    }

    col *= 1.0 - 0.42 * a * smoothstep(0.40, 1.0, edge(texCoord));
    col += (hash(p * 380.0 + fract(t) * 83.0) - 0.5) * 0.08 * a;
    fragColor = vec4(col, 1.0);
}