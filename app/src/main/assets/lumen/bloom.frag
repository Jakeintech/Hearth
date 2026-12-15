// Laid over the picture: the glow round everything that is lit.
in vec2 vUv;
uniform sampler2D uFrom;
uniform float uMuch;
uniform float uDim;
out vec4 color;
void main() { color = vec4(texture(uFrom, vUv).rgb * uMuch, uDim); }
