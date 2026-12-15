// A block of acrylic that is a light: the whole body glows from inside, in the colour of the zone it is in. It is fullest where
// the eye looks through most of it and near the source in the walls, and the polished edges gather it and shine.
//
// Lengths in the section are decimetres. Everything but the place along the lights is half precision.
precision mediump float;
in vec3 vD;
in vec2 vQ;
in vec3 vN;
in vec3 vMean;
in highp float vZone;
uniform float uSolid;       // how much a block hides what is behind it
out vec4 color;

const float IN = 0.85, OUT = 1.12, TOP = 0.85, UNDER = -0.28;
const vec2 AT = vec2(0.98, 0.20);

void main() {
    vec3 d = normalize(vD);
    vec3 n = normalize(vN);
    float toward = -dot(d, n);
    float facing = clamp(toward, 0.02, 1.0);
    float g = 1.0 - facing;
    float f = g * g;
    f = 0.04 + 0.96 * f * f * g;
    vec3 r = refract(d, n, 0.671);

    // How near the bent line of sight passes the source inside the nearer wall: a broad, soft heart of light.
    float side = abs(vQ.x) > 0.7 ? sign(vQ.x) : (r.y < 0.0 ? -1.0 : 1.0);
    vec2 o = vec2(side * AT.x, AT.y) - vQ;
    float h = max(dot(o, r.yz) / (dot(r.yz, r.yz) + 0.02), 0.0);
    vec2 e = o - r.yz * min(h, 1.6);
    float near = dot(e, e);
    vec3 here = mix(vMean, led(vZone + r.x * min(h, 1.0) * 0.56), 0.6);
    float heart = 1.0 / (1.0 + 11.0 * near);

    // The body: full all through, deeper in the hollow of the groove, so that the shape stays clear.
    float hollow = smoothstep(0.9, 0.2, abs(vQ.x)) * step(-0.2, vQ.y);
    float body = 0.50 + 0.30 * g - 0.22 * hollow + 0.95 * heart * heart;

    // The long edges, the foot and the joints.
    vec2 q = vec2(abs(vQ.x), vQ.y);
    vec2 a = abs(q - vec2(OUT, TOP));
    vec2 b = abs(q - vec2(IN, TOP));
    vec2 c = abs(q - vec2(OUT, UNDER));
    float rim = smoothstep(0.075, 0.018, min(a.x + a.y, b.x + b.y)) + 0.45 * smoothstep(0.06, 0.018, c.x + c.y) + 0.5 * abs(n.x);

    vec3 sum = here * (body + 1.5 * rim);
    // At its fullest the light runs a little towards white.
    float full = max(here.r, max(here.g, here.b));
    sum += full * (0.10 * heart * heart + 0.30 * rim) * vec3(0.9, 0.85, 0.8);
    // The polish: a faint sheen on faces seen aslant.
    sum += f * (0.35 * here + 0.012);
    float turned = smoothstep(0.03, 0.34, toward + abs(n.x));
    color = vec4(shown(sum) * uSolid, uSolid) * mix(1.0, turned, step(uSolid, 0.99));
}
