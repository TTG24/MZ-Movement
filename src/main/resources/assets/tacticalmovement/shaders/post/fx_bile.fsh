#version 330
#extension GL_ARB_separate_shader_objects : require

#include <tacticalmovement:screenfx.glsl>

// The screamer's bile: thick green splats over the screen, running slowly down it, bending what is behind them.

// How thick the bile lies at p (square units): round splats with ragged rims, each with a run below it
float bile(vec2 p, float t) {
    float thick = 0.0;
    for (int layer = 0; layer < 2; layer++) {
        float size = layer == 0 ? 0.34 : 0.17;
        vec2 cell = floor(p / size);
        for (int x = -1; x <= 1; x++) {
            for (int y = 0; y <= 3; y++) { // cells above too: their runs reach down here
                vec2 c = cell + vec2(float(x), float(y));
                float h = hash(c + float(layer) * 31.7);
                vec2 centre = (c + 0.25 + 0.5 * vec2(hash(c + 3.1), hash(c + 7.9))) * size;
                vec2 uv = vec2(centre.x * OutSize.y / OutSize.x, centre.y);
                // they land in the outer parts of the screen, more of them towards the top
                if (h > 0.55 * smoothstep(0.35, 1.0, outer(uv)) + 0.15 * uv.y - 0.08) {
                    continue;
                }
                float r = size * (0.22 + 0.2 * hash(c + 11.3));
                vec2 d = p - centre;
                float ragged = 1.0 + 0.55 * (noise(d / r * 2.2 + c) - 0.5);
                thick = max(thick, smoothstep(1.0, 0.45, length(d) / (r * ragged)));
                // the run: a thinning trail downwards with a drop at its end
                float run = size * (0.5 + 1.8 * hash(c + 5.5)) * (0.35 + 0.65 * fract(t * 0.07 + h));
                float below = -d.y;
                if (below > 0.0 && below < run) {
                    float wiggle = (noise(vec2(below * 22.0, h * 40.0)) - 0.5) * r * 0.35;
                    float w = r * mix(0.52, 0.14, sqrt(below / run));
                    thick = max(thick, smoothstep(w, w * 0.35, abs(d.x + wiggle)) * 0.85);
                }
                float drop = length(d + vec2((noise(vec2(run * 22.0, h * 40.0)) - 0.5) * r * 0.35, run));
                thick = max(thick, smoothstep(r * 0.22, r * 0.08, drop) * 0.9);
            }
        }
    }
    return thick;
}

void main() {
    float t = seconds();
    vec2 p = square(texCoord);
    float a = clamp(Strength, 0.0, 1.0) * outer(texCoord);
    float thick = bile(p, t);
    vec2 e = vec2(0.006, 0.0);
    vec2 slope = vec2(bile(p + e.xy, t) - thick, bile(p + e.yx, t) - thick);

    // the whole view swims a little, and what is under the bile is bent by it
    vec2 swim = vec2(sin(texCoord.y * 11.0 + t * 2.1), cos(texCoord.x * 9.0 + t * 1.7)) * 0.004 * a;
    vec2 uv = texCoord + swim - slope * 0.045 * a;
    vec3 col = scene(uv);

    vec3 sick = mix(col, vec3(grey(col)) * vec3(0.72, 1.08, 0.38), 0.45);
    col = mix(col, sick, a * (0.55 + 0.45 * edge(texCoord)));

    float body = smoothstep(0.02, 0.5, thick);
    float mottle = fbm(p * 14.0 + vec2(0.0, t * 0.15));
    vec3 goo = mix(vec3(0.20, 0.31, 0.03), vec3(0.55, 0.70, 0.12), mottle);
    goo = mix(goo, col * vec3(0.7, 1.1, 0.3), 0.25);
    float shine = pow(clamp(dot(normalize(vec3(-slope * 3.0, 0.35)), normalize(vec3(-0.5, 0.7, 0.5))), 0.0, 1.0), 14.0);
    col = mix(col, goo, body * a * 0.9);
    col += vec3(0.65, 0.85, 0.35) * shine * body * a * 0.45;
    fragColor = vec4(col, 1.0);
}
