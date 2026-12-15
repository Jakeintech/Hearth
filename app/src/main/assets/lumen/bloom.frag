// Laid over the picture: the glare close round the brightest light, and the glow that hangs in the air about every block, as if there
// were a little mist.
in vec2 vUv;
uniform sampler2D uFrom;
uniform sampler2D uMist;
uniform float uMuch;
uniform float uDim;
out vec4 color;
void main() {
    vec3 mist = texture(uMist, vUv).rgb;
    color = vec4(texture(uFrom, vUv).rgb * uMuch + mist * (0.55 + 0.25 * mist) * (1.0 - uDim), uDim);
}
