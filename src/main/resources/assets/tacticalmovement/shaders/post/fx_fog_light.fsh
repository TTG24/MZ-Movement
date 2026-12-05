#version 330
#extension GL_ARB_separate_shader_objects : require

// The smoke's first passes (SmokeFog): how bright the picture is on average, so the smoke is as dark as what is around
// it. Each output pixel is the average of the part of the input it covers, from a grid of TAPS x TAPS bilinear samples
// (each of those already averages four pixels). Run twice, picture -> 64x36 -> 1x1, it averages the whole picture, so it
// changes smoothly as you look around, rather than jumping as a few single pixels land on something else.

uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
};

layout(location = 0) out vec4 fragColor;

const int TAPS = 16;

void main() {
    vec2 cell = 1.0 / OutSize;
    vec2 corner = texCoord - 0.5 * cell;
    vec3 sum = vec3(0.0);
    for (int i = 0; i < TAPS; i++) {
        for (int j = 0; j < TAPS; j++) {
            sum += texture(InSampler, corner + (vec2(i, j) + 0.5) / float(TAPS) * cell).rgb;
        }
    }
    fragColor = vec4(sum / float(TAPS * TAPS), 1.0);
}
