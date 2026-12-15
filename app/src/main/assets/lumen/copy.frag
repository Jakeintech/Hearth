in vec2 vUv;
uniform sampler2D uFrom;
out vec4 color;
void main() { color = vec4(texture(uFrom, vUv).rgb, 1.0); }
