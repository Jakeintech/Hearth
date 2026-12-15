// Laid over the picture: the glow round everything that is lit.
in vec2 vUv;
uniform sampler2D uFrom;
uniform float uMuch;
uniform float uDim;
out vec4 color;
void main() {
    // And the corners fall away into the dark.
    vec2 c = vUv - 0.5;
    color = vec4(texture(uFrom, vUv).rgb * uMuch, max(uDim, 0.62 * smoothstep(0.16, 0.62, dot(c, c) * 1.6)));
}
