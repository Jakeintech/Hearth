// A block: frosted plastic over a lamp, in a black frame, cell by cell. Until the marble has struck it the lamp is turned down to a tenth. Nothing
// is seen through it.
//
// The place in the section is in decimetres, the rest in metres; all of it is half precision.
precision mediump float;
in vec3 vD;
in vec2 vQ;
in vec3 vN;
in vec4 vOwn;
in vec2 vEnd;
in vec3 vBefore;
in vec3 vAfter;
in vec3 vGot;
out vec4 color;

const float IN = 0.85, OUT = 1.50, TOP = 0.50, UNDER = -1.20;
const float CELL = 0.17;

// A line of half width w where d is nought, as sharp as the picture allows.
float line(float d, float w) {
    float f = fwidth(d) * 0.8 + 0.0004;
    return 1.0 - smoothstep(w - f, w + f, d);
}

void main() {
    vec3 d = normalize(vD);
    vec3 n = normalize(vN);
    float g = 1.0 - clamp(-dot(d, n), 0.02, 1.0);
    float f = g * g;
    f = 0.04 + 0.96 * f * f * g;

    // The frame: along the edges of the section, round the ends, and between one cell and the next.
    vec2 q = vec2(abs(vQ.x), vQ.y);
    vec2 a = abs(q - vec2(OUT, TOP));
    vec2 b = abs(q - vec2(IN, TOP));
    vec2 c = abs(q - vec2(OUT, UNDER));
    float edge = min(a.x + a.y, min(b.x + b.y, c.x + c.y)) * 0.1;
    float outside = step(1.0, q.x);
    float frame = line(edge, 0.0065);
    vec2 cell = vec2(0.5);
    if (vEnd.x < 5.0) {
        float size = vEnd.x + vEnd.y;
        float many = max(floor(size / CELL + 0.5), 1.0);
        float at = vEnd.x / size * many;
        float near = abs(fract(at + 0.5) - 0.5) * size / many;
        frame = max(frame, max(line(min(vEnd.x, vEnd.y), 0.0065), line(near, 0.0030) * outside));
        cell.x = fract(at);
    }
    cell.y = clamp((vQ.y - UNDER) / (TOP - UNDER), 0.0, 1.0);

    // The plastic: one even colour, with the lamp to be guessed at in the middle of each cell, and a little less towards the foot.
    vec2 o = (cell - vec2(0.5, 0.45)) * vec2(1.0, outside);
    float lamp = exp(-dot(o, o) * 9.0);
    float shape = 0.80 + 0.20 * n.z - 0.10 * abs(n.x);
    // The sides of letters are kept dark, so that their faces read.
    shape *= 1.0 - 0.68 * step(2.0, q.x);
    float fill = (0.50 + 0.42 * lamp * outside + 0.12 * cell.y) * shape;
    float full = max(vOwn.r, max(vOwn.g, vOwn.b));
    vec3 own = vOwn.rgb * fill + full * 0.07 * lamp * lamp * outside * vOwn.a;
    vec3 plastic = own + vec3(0.010) * (0.5 + 0.5 * n.z) + vGot * (0.16 + 0.10 * n.z) * (1.0 - 0.7 * vOwn.a) + f * 0.035;
    // A lit neighbour shines in through the end they share, and along the plastic, dying away.
    vec3 spill = vEnd.x < 5.0 ? vBefore * (0.50 * exp(-vEnd.x * 13.0) + 0.10 * exp(-vEnd.x * 4.0)) + vAfter * (0.50 * exp(-vEnd.y * 13.0) + 0.10 * exp(-vEnd.y * 4.0)) : vec3(0.0);
    plastic += spill * shape * (1.0 - 0.8 * vOwn.a);
    // The frame is black and polished: it shows only what shines on it.
    vec3 black = vec3(0.0035) + vGot * 0.035 + vOwn.rgb * 0.030 + f * 0.06 + spill * 0.10;
    color = vec4(shown(mix(plastic, black, frame)), 1.0);
}
