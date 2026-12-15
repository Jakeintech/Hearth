// The black satin floor, far below: it mirrors the run, softly, more the flatter one looks along it.
in vec2 vUv;
uniform sampler2D uMirror;
uniform mat4 uBack;         // from the screen to a direction in the world
uniform float uDown;        // how far the floor is under the eye
out vec4 color;
void main() {
    vec4 h = uBack * vec4(vUv * 2.0 - 1.0, 1.0, 1.0);
    vec3 d = normalize(h.xyz / h.w);
    vec3 room = vec3(0.020, 0.018, 0.022) * (0.5 + 0.5 * smoothstep(0.25, -0.15, d.z));
    float dip = -d.z;
    float f = dip > 0.0 ? 0.26 + 0.70 * pow(1.0 - min(dip, 1.0), 3.0) : 0.0;
    float away = uDown / max(dip, 0.02);
    f *= smoothstep(0.0, 0.06, dip) * exp(-away * 0.06);
    vec3 m = textureLod(uMirror, vUv, 1.0).rgb * 0.45 + textureLod(uMirror, vUv, 2.5).rgb * 0.55;
    color = vec4(room + m * f, 1.0);
}
