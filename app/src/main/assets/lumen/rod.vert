// A tower under the track: an upright strip that faces the eye and is shaded as a stack of round sections.
in vec3 aFoot;
in vec3 aHead;
in vec2 aCorner;
in float aZone;
uniform mat4 uView;
out float vAcross;
out float vDown;
out float vZone;
void main() {
    vec3 p = mix(aFoot, aHead, aCorner.y);
    vec3 side = normalize(cross(p, vec3(0.0, 0.0, 1.0)));
    vAcross = aCorner.x;
    vDown = aHead.z - p.z;
    vZone = aZone;
    gl_Position = uView * vec4(p + side * aCorner.x * 0.036, 1.0);
}
