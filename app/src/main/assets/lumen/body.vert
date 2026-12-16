// The acrylic. Besides its place, each corner carries the frame of the track there, its place in the cross-section (in
// decimetres from here on, which suits the half-precision sums of a small chip), which way the surface faces in that frame, and
// how far along the lights it is, counted in zones. What falls on it from the lit blocks is worked out here, corner by corner.
in vec3 aPos;
in vec3 aTan;
in vec3 aLeft;
in vec2 aQ;
in vec3 aN;
in float aZone;
in vec2 aEnd;            // how far it is from the two ends of its block
uniform mat4 uView;
uniform mat4 uPlace;
uniform vec3 uEye;
uniform vec3 uBall;
uniform float uZone;
uniform float uKeys;     // 1 for tiles, which go down when they are struck
uniform vec4 uOwn;       // the light of something that is not track, or a last number below nought
uniform highp sampler2D uZones;
uniform highp sampler2D uRail;     // how high the far rail stands, four places to a zone
out mediump vec3 vD;        // the line of sight, in the frame of the track
out mediump vec2 vQ;
out mediump vec3 vN;
out mediump vec4 vOwn;      // its own light, and whether it has been lit
out highp vec2 vEnd;
out highp float vAlong;
uniform highp sampler2D uLong;     // how far each block is from the start of each of two lines of words, in metres
out highp vec2 vLong;
uniform vec3 uWay;          // the way the marble is going
out mediump vec3 vBall;     // from the marble to here
out mediump vec3 vWorld;    // the way it faces, in the room
out mediump vec3 vBefore;   // the light of the blocks before it and after it in the run
out mediump vec3 vAfter;
out mediump vec3 vGot;      // the light of others on it

void main() {
    vec4 p = uPlace * vec4(aPos, 1.0);
    vOwn = uOwn.a < 0.0 ? texture(uZones, vec2((uZone + aZone) / 512.0, 0.5)) : uOwn;
    if (uOwn.a < 0.0 && aEnd.x > 8.5) p.z -= uKeys * 0.026 * max(vOwn.a - 1.0, 0.0);
    vOwn.a = min(vOwn.a, 1.0);
    vLong = uOwn.a < 0.0 && aEnd.x < 5.0 ? texture(uLong, vec2((uZone + aZone) / 512.0, 0.5)).rg + aEnd.x : vec2(-9.0);
    // A key that only lies beside the one that is struck.
    if (aEnd.x > 7.5 && aEnd.x < 8.5) vOwn = vec4(0.0);
    vec3 t = mat3(uPlace) * aTan;
    vec3 l = mat3(uPlace) * aLeft;
    vec3 u = cross(t, l);
    // The far rail is the song, written down as the marble goes by.
    // Far is wherever the eye is not; from straight behind neither stands up much.
    if (uOwn.a < 0.0 && aEnd.x < 5.0 && uKeys < 0.5 && abs(aQ.x) > 0.080 && aQ.y > 0.035)
        p.xyz += u * smoothstep(0.10, -0.45, dot(normalize(uEye - p.xyz), l) * sign(aQ.x)) * texture(uRail, vec2((uZone + aZone - 0.5 + aEnd.x / (aEnd.x + aEnd.y)) / 512.0, 0.5)).r;
    vec3 w = normalize(p.xyz - uEye);
    vD = vec3(dot(w, t), dot(w, l), dot(w, u));
    vQ = aQ * 10.0;
    vN = aN;
    vEnd = aEnd;
    vBefore = vec3(0.0);
    vAfter = vec3(0.0);
    if (uOwn.a < 0.0 && aEnd.x < 5.0) {
        vec4 b = texture(uZones, vec2((uZone + aZone - 1.0) / 512.0, 0.5));
        vec4 a = texture(uZones, vec2((uZone + aZone + 1.0) / 512.0, 0.5));
        vBefore = b.rgb * clamp(b.a, 0.0, 1.0);
        vAfter = a.rgb * clamp(a.a, 0.0, 1.0);
    }
    vec3 n = t * aN.x + l * aN.y + u * aN.z;
    vWorld = n;
    vBall = clamp(p.xyz - uBall, -1.0, 1.0);
    vAlong = clamp(dot(p.xyz - uBall, uWay), -4.0, 4.0);
    vec3 got = vec3(0.0);
    for (int i = 0; i < LAMPS; i++) {
        vec3 to = uLamp[i] - p.xyz;
        float far = dot(to, to) + 0.006;
        got += uGlow[i] * max(dot(n, to) * inversesqrt(far) + 0.25, 0.0) / far;
    }
    vGot = min(got * 0.016, vec3(3.0));
    gl_Position = uView * p;
}
