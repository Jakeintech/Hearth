in float vAcross;
in float vDown;
in float vZone;
out vec4 color;
void main() {
    float edge = smoothstep(0.55, 0.95, abs(vAcross));
    vec3 c = led(vZone) * (0.30 * edge + 0.05) * exp(-vDown * 1.6) + vec3(0.012) * edge;
    color = vec4(shown(c) * (1.0 - smoothstep(0.97, 1.0, abs(vAcross))), 0.06);
}
