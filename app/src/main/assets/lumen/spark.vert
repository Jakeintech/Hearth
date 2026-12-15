// A spark, or a breath of the light the marble leaves behind: a soft round point.
in vec3 aAt;
in vec4 aLight;     // its light, and its size in metres
uniform mat4 uView;
uniform float uPixels;
out mediump vec3 vLight;
out mediump float vSoft;    // 1 for the streak behind the marble, 0 for a spark
void main() {
    gl_Position = uView * vec4(aAt, 1.0);
    gl_PointSize = clamp(aLight.w * uPixels / max(gl_Position.w, 0.05), 1.5, 90.0);
    vLight = aLight.rgb;
    vSoft = step(0.012, aLight.w);
}
