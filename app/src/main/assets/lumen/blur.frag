// One way of a blur in two: across, then down. The first pass keeps only what is bright.
in vec2 vUv;
uniform sampler2D uFrom;
uniform vec2 uStep;
uniform float uKeep;
out vec4 color;
vec3 at(float k) {
    vec3 c = texture(uFrom, vUv + uStep * k).rgb;
    return uKeep > 0.0 ? c * smoothstep(0.45, 0.95, max(c.r, max(c.g, c.b))) : c;
}
void main() {
    color = vec4(at(0.0) * 0.20 + (at(1.4) + at(-1.4)) * 0.17 + (at(3.3) + at(-3.3)) * 0.12 + (at(5.2) + at(-5.2)) * 0.07 + (at(7.5) + at(-7.5)) * 0.04, 1.0);
}
