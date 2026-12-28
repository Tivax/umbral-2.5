#version 150

uniform sampler2D DiffuseSampler;
uniform vec2 InSize;
uniform float Time;
uniform float Strength;

in vec2 texCoord;
out vec4 fragColor;

float grey(vec2 uv) {
    return dot(texture(DiffuseSampler, uv).rgb, vec3(0.299, 0.587, 0.114));
}

void main() {
    float t = Time * 6.28318;
    vec2 uv = texCoord;
    uv.x += sin(uv.y * 28.0 + t * 3.0) * 0.006 * Strength;
    uv.y += cos(uv.x * 19.0 + t * 2.0) * 0.006 * Strength;
    float line = step(0.985 - 0.02 * Strength, fract(sin(floor(uv.y * 90.0) + floor(t * 9.0)) * 43758.5453));
    uv.x += line * 0.03 * Strength;
    vec2 px = (uv - 0.5) * 0.018 * Strength;
    float g = (grey(uv) * 2.0 + grey(uv - px) + grey(uv - px * 2.0) + grey(uv + px)) / 5.0;
    float colourLeft = 1.0 - clamp(Strength * 1.4, 0.0, 1.0);
    vec3 col = mix(vec3(g), texture(DiffuseSampler, uv).rgb, colourLeft);
    col = (col - 0.5) * (1.0 + 0.5 * Strength) + 0.5;
    float grain = fract(sin(dot(texCoord * InSize + t, vec2(12.9898, 78.233))) * 43758.5453) - 0.5;
    fragColor = vec4(col + grain * 0.18 * Strength, 1.0);
}
