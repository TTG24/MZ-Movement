#version 330
#extension GL_ARB_separate_shader_objects : require

#include <tacticalmovement:screenfx.glsl>

// The screamer's scream hitting you: pressure rings pushing out from the middle, the colours splitting apart, the view
// rattling and closing in dark red.

void main() {
    float t = seconds();
    float a = clamp(Strength, 0.0, 1.0) * outer(texCoord);
    vec2 p = square(texCoord) - square(vec2(0.5));
    float d = length(p);
    vec2 out_ = d > 0.001 ? p / d : vec2(0.0);

    float ring = sin(d * 38.0 - t * 26.0) * smoothstep(0.05, 0.35, d) * exp(-d * 0.9);
    float step_ = floor(t * 28.0);
    vec2 rattle = (vec2(hash(vec2(step_, 1.0)), hash(vec2(step_, 2.0))) - 0.5) * 0.016 * a;
    vec2 push = out_ * ring * 0.022 * a;
    push.x *= OutSize.y / OutSize.x;
    vec2 uv = texCoord + rattle + push;

    vec2 split = (texCoord - 0.5) * (0.012 + 0.02 * edge(texCoord)) * a;
    vec3 col = vec3(scene(uv + split).r, scene(uv).g, scene(uv - split).b);
    // a smear towards the middle, further out
    vec3 smear = (scene(uv - (texCoord - 0.5) * 0.025 * a) + scene(uv - (texCoord - 0.5) * 0.05 * a)) * 0.5;
    col = mix(col, smear, a * 0.55 * smoothstep(0.2, 0.9, edge(texCoord)));

    col += vec3(0.10, 0.09, 0.09) * max(0.0, ring) * a;
    float dark = smoothstep(0.35, 1.0, edge(texCoord)) * a;
    col = mix(col, vec3(0.16, 0.0, 0.0), dark * 0.75);
    fragColor = vec4(col, 1.0);
}
