// The acrylic. Besides its place, each corner carries the frame of the track there, its place in the cross-section (in
// decimetres from here on, which suits the half-precision sums of a small chip), which way the surface faces in that frame, and
// how far along the lights it is, counted in zones. What falls on it from the lit blocks is worked out here, corner by corner.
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
out mediump vec4 vOwn;      // its own light, and whether it has been lit
out mediump vec3 vGot;      // the light of others on it

void main() {
    vec4 p = uPlace * vec4(aPos, 1.0);
    vec3 t = mat3(uPlace) * aTan;
    vec3 l = mat3(uPlace) * aLeft;
    vec3 u = cross(t, l);
    vec3 w = normalize(p.xyz - uEye);
    vD = vec3(dot(w, t), dot(w, l), dot(w, u));
    vQ = aQ * 10.0;
    vN = aN;
    vOwn = texture(uZones, vec2((uZone + aZone) / 512.0, 0.5));
    vec3 n = t * aN.x + l * aN.y + u * aN.z;
    vec3 got = vec3(0.0);
    for (int i = 0; i < LAMPS; i++) {
        vec3 to = uLamp[i] - p.xyz;
        float far = dot(to, to) + 0.006;
        got += uGlow[i] * max(dot(n, to) * inversesqrt(far) + 0.25, 0.0) / far;
    }
    vGot = min(got * 0.016, vec3(3.0));
    gl_Position = uView * p;
}
