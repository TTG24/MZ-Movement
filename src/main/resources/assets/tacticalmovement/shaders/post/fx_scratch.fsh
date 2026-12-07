#version 330
#extension GL_ARB_separate_shader_objects : require

#include <tacticalmovement:screenfx.glsl>

// A denizen on your head, raking your face: its shadow over the top of the view, dark red closing in, the claw marks of
// its last scratches across the screen; and with each scratch (Strength up past the steady 0.4) the view jolts and a fresh
// set of gashes tears across it.

// How much of a gash there is at p: three claws side by side from a to b (square units), each torn ragged, tapering at its
// ends
float gashes(vec2 p, vec2 a, vec2 b, float seed) {
    vec2 ab = b - a;
    float len = length(ab);
    vec2 dir = ab / len;
    vec2 nrm = vec2(-dir.y, dir.x);
    float best = 0.0;
    for (int i = -1; i <= 1; i++) {
        // the middle claw a little ahead of the other two
        vec2 q = p - (a + nrm * float(i) * 0.06 + dir * abs(float(i)) * 0.035);
        float t = dot(q, dir) / len;
        if (t < 0.0 || t > 1.0) {
            continue;
        }
        float across = dot(q, nrm) + (noise(vec2(t * 22.0, seed * 5.3 + float(i) * 7.1)) - 0.5) * 0.014;
        // (never quite 0 wide: smoothstep's edges must differ)
        float w = max(0.0002, 0.013 * pow(sin(t * 3.14159), 0.6) * (0.75 + 0.5 * hash(vec2(seed, float(i) + 2.0))));
        best = max(best, smoothstep(w, w * 0.25, abs(across)));
    }
    return best;
}

void main() {
    float t = seconds();
    float a = clamp(Strength, 0.0, 1.0);
    float on = smoothstep(0.0, 0.35, a);
    float hit = smoothstep(0.45, 0.95, a);

    float frame = floor(t * 30.0);
    vec2 jolt = (vec2(hash(vec2(frame, 3.0)), hash(vec2(frame, 4.0))) - 0.5) * 0.022 * hit;
    vec2 p = square(texCoord);
    float w = OutSize.x / OutSize.y;
    float old = max(gashes(p, vec2(0.14 * w, 0.95), vec2(0.36 * w, 0.40), 1.0),
                    gashes(p, vec2(0.88 * w, 0.90), vec2(0.70 * w, 0.30), 2.0));
    vec2 from = vec2(0.34 * w, 1.02), to = vec2(0.60 * w, 0.10);
    float fresh = gashes(p, from, to, 3.0);
    // the screen bends a little at the fresh gashes' torn edges
    vec2 e = vec2(0.004, 0.0);
    vec2 slope = (vec2(gashes(p + e.xy, from, to, 3.0), gashes(p + e.yx, from, to, 3.0)) - fresh) * hit;
    float g = max(old * on, fresh * hit);
    vec3 col = scene(texCoord + jolt - slope * 0.02);

    // its body over the top of your head: a shadow across the top of the view
    col *= 1.0 - 0.45 * on * smoothstep(0.55, 1.05, texCoord.y);
    // dark red closing in, more with each scratch
    float rim = smoothstep(0.3, 1.0, edge(texCoord));
    col = mix(col, vec3(0.20, 0.0, 0.0), rim * (0.35 * on + 0.45 * hit));
    vec3 blood = vec3(0.42, 0.02, 0.03) * (0.65 + 0.5 * fbm(p * 28.0));
    col = mix(col, blood, clamp(old, 0.0, 1.0) * 0.6 * on);
    col = mix(col, blood * 1.25, clamp(fresh, 0.0, 1.0) * 0.92 * hit);
    // a wet shine on the fresh ones
    col += vec3(0.5, 0.12, 0.1) * max(0.0, -slope.x - slope.y) * 6.0 * hit * (1.0 - g * 0.3);
    fragColor = vec4(col, 1.0);
}
