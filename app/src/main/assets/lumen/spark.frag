precision mediump float;
in vec3 vLight;
out vec4 color;
void main() {
    vec2 p = gl_PointCoord * 2.0 - 1.0;
    float k = max(1.0 - dot(p, p), 0.0);
    color = vec4(sqrt(vLight) * smoothstep(0.0, 0.7, k), 0.0);
}
