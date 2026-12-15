// A line of light in the room, as a strip that faces the eye: a laser, or a piece of a ring round the wall.
in vec3 aFrom;
in vec3 aTo;
in vec2 aCorner;
in vec4 aLight;         // its light, and how wide it is
uniform mat4 uView;
out mediump float vAcross;
out mediump vec3 vLight;
void main() {
    vec3 p = mix(aFrom, aTo, aCorner.y);
    vec3 side = normalize(cross(aTo - aFrom, p));
    vAcross = aCorner.x;
    vLight = aLight.rgb;
    gl_Position = uView * vec4(p + side * aCorner.x * aLight.w, 1.0);
}
