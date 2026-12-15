// A block of acrylic. Until the marble has run over it, it is plain grey and shows only the light that falls on it; from then on it is a
// lamp, the whole body full of its colour, fullest in the walls and along the polished edges.
//
// Lengths in the section are decimetres, and everything is half precision.
precision mediump float;
in vec3 vD;
in vec2 vQ;
in vec3 vN;
in vec4 vOwn;
in vec3 vGot;
uniform float uSolid;       // how much a block hides what is behind it
out vec4 color;

const float IN = 0.85, OUT = 1.12, TOP = 0.85, UNDER = -0.28;

void main() {
    vec3 d = normalize(vD);
    vec3 n = normalize(vN);
    float toward = -dot(d, n);
    float g = 1.0 - clamp(toward, 0.02, 1.0);
    float f = g * g;
    f = 0.04 + 0.96 * f * f * g;

    // A broad, soft heart of light in the walls; the hollow of the groove a little deeper, so that the shape stays clear.
    vec2 q = vec2(abs(vQ.x), vQ.y);
    vec2 e = q - vec2(0.98, 0.25);
    float heart = 1.0 / (1.0 + 5.0 * dot(e, e));
    float hollow = smoothstep(0.9, 0.2, q.x) * step(-0.2, vQ.y);
    float body = 0.42 + 0.34 * g - 0.20 * hollow + 0.80 * heart * heart;

    // The long edges, the foot and the joints.
    vec2 a = abs(q - vec2(OUT, TOP));
    vec2 b = abs(q - vec2(IN, TOP));
    vec2 c = abs(q - vec2(OUT, UNDER));
    float rim = smoothstep(0.075, 0.018, min(a.x + a.y, b.x + b.y)) + 0.45 * smoothstep(0.06, 0.018, c.x + c.y) + 0.5 * abs(n.x);

    float over = 0.45 + 0.55 * n.z;
    vec3 grey = vec3(0.060, 0.062, 0.068) * (0.35 + 0.9 * over * over + 0.9 * rim) + f * 0.05 + vGot * (0.42 + 0.55 * rim + 0.8 * f);
    float full = max(vOwn.r, max(vOwn.g, vOwn.b));
    vec3 own = vOwn.rgb * (body + 1.3 * rim + 0.35 * f) + full * (0.06 * heart + 0.25 * rim) * vec3(0.9, 0.85, 0.8);
    vec3 sum = grey * (1.0 - 0.75 * vOwn.a) + own;
    float turned = smoothstep(0.03, 0.30, toward + abs(n.x));
    color = vec4(shown(sum) * uSolid, uSolid) * mix(1.0, turned, step(uSolid, 0.99));
}
