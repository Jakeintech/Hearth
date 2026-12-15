precision mediump float;
in float vAcross;
in vec3 vLight;
out vec4 color;
void main() {
    float d = abs(vAcross);
    float core = smoothstep(0.16, 0.06, d);
    float round = (1.0 - d) * (1.0 - d);
    color = vec4(sqrt(min(vLight, vec3(1.5))) * (0.75 * core + 0.22 * round * round) + core * 0.12 * dot(vLight, vec3(0.33)), 0.0);
}
