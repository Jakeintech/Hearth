// The acrylic. Besides its place, each corner carries the frame of the track there, its place in the cross-section (in
// decimetres from here on, which suits the half-precision sums of a small chip), which way the surface faces in that frame, and
// how far along the lights it is, counted in zones.
in vec3 aPos;
in vec3 aTan;
in vec3 aLeft;
in vec2 aQ;
in vec3 aN;
in float aZone;
uniform mat4 uView;
uniform mat4 uPlace;
uniform vec3 uEye;
uniform float uZone;
uniform highp sampler2D uZones;
out mediump vec3 vD;        // the line of sight, in the frame of the track
out mediump vec2 vQ;
out mediump vec3 vN;
out mediump vec3 vMean;     // the light of the strips alongside
out highp float vZone;

void main() {
    vec4 p = uPlace * vec4(aPos, 1.0);
    vec3 t = mat3(uPlace) * aTan;
    vec3 l = mat3(uPlace) * aLeft;
    vec3 w = normalize(p.xyz - uEye);
    vD = vec3(dot(w, t), dot(w, l), dot(w, cross(t, l)));
    vQ = aQ * 10.0;
    vN = aN;
    vZone = uZone + aZone;
    vMean = texture(uZones, vec2((vZone) / 512.0, 0.5)).rgb;
    gl_Position = uView * p;
}
