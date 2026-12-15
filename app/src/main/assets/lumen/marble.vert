// The marble is a square that always faces the eye; the ball in it is worked out per pixel.
in vec2 aCorner;
uniform mat4 uView;
uniform vec3 uEye;
uniform vec3 uBall;
uniform float uRadius;
out vec3 vAt;

void main() {
    vec3 w = normalize(uBall - uEye);
    vec3 x = normalize(cross(w, vec3(0.0, 0.0, 1.0)));
    vec3 y = cross(x, w);
    vAt = uBall + (x * aCorner.x + y * aCorner.y) * uRadius * 1.12 - w * uRadius;
    gl_Position = uView * vec4(vAt, 1.0);
}
