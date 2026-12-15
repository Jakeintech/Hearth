precision mediump float;
in vec3 vLight;
in float vSoft;
out vec4 color;
void main() {
    vec2 p = gl_PointCoord * 2.0 - 1.0;
    float k = max(1.0 - dot(p, p), 0.0);
    color = vec4(sqrt(vLight) * mix(k * k * k, 0.42 * k * k, vSoft), 0.0);
}
