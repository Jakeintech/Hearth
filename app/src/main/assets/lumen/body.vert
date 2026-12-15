// The acrylic. Besides its place, each corner carries the frame of the track there, its place in the cross-section, which way
// the surface faces in that frame, and how far along the lights it is (counted in zones).
in vec3 aPos;
in vec3 aTan;
in vec3 aLeft;
in vec2 aQ;
in vec3 aN;
in float aZone;
uniform mat4 uView;
uniform mat4 uPlace;
uniform float uZone;
out vec3 vPos;
out vec3 vTan;
out vec3 vLeft;
out vec2 vQ;
out vec3 vN;
out float vZone;

void main() {
    vec4 p = uPlace * vec4(aPos, 1.0);
    vPos = p.xyz;
    vTan = mat3(uPlace) * aTan;
    vLeft = mat3(uPlace) * aLeft;
    vQ = aQ;
    vN = aN;
    vZone = uZone + aZone;
    gl_Position = uView * p;
}
