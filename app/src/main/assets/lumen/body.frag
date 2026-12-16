// A block: frosted plastic over a lamp, with a dark trim along its edges. Until the marble has struck it the lamp is turned down to a tenth. Nothing
// is seen through it.
//
// The place in the section is in decimetres, the rest in metres; but for the grain all of it is half precision.
precision mediump float;
in vec3 vD;
in vec2 vQ;
in vec3 vN;
in vec4 vOwn;
in highp vec2 vEnd;
in vec3 vBall;
in vec3 vWorld;
in vec3 vBefore;
in vec3 vAfter;
in vec3 vGot;
uniform highp vec3 uString[6];     // how far each string swings, how short its waves are, and where they are in their turn
in highp float vAlong;             // how far along the run it is from the marble, in metres
uniform highp float uKeys;
in highp vec2 vLong;
uniform sampler2D uLine;            // two lines of the song, one over the other
uniform highp vec4 uLines;          // how long each is, and how much of each has been sung
uniform vec3 uInk;
uniform float uLined;
out vec4 color;

const float IN = 0.85, OUT = 1.50, TOP = 0.50, UNDER = -1.20;
const float CELL = 0.17;

// A line of half width w where d is nought, as sharp as the picture allows.
float line(float d, float w) {
    float f = fwidth(d) * 0.8 + 0.0004;
    return 1.0 - smoothstep(w - f, w + f, d);
}

void main() {
    float lit = max(vOwn.a, 0.0);
    float cue = max(-vOwn.a, 0.0);
    vec3 d = normalize(vD);
    vec3 n = normalize(vN);
    float g = 1.0 - clamp(-dot(d, n), 0.02, 1.0);
    float f = g * g;
    f = 0.04 + 0.96 * f * f * g;

    // The trim runs along the edges only; one block goes over into the next without a line.
    vec2 q = vec2(abs(vQ.x), vQ.y);
    vec2 a = abs(q - vec2(OUT, TOP));
    vec2 b = abs(q - vec2(IN, TOP));
    vec2 c = abs(q - vec2(OUT, UNDER));
    float edge = min(a.x + a.y, min(b.x + b.y, c.x + c.y)) * 0.1;
    float outside = step(1.0, q.x);
    float track = step(vEnd.x, 5.0);
    float bed = track * step(q.x, 0.86) * step(0.2, n.z) * step(abs(n.x), 0.5);
    float trim = line(edge, 0.0050);

    // The lamps, one behind each hand's breadth of the side.
    vec2 cell = vec2(0.5, clamp((vQ.y - UNDER) / (TOP - UNDER), 0.0, 1.0));
    float size = vEnd.x + vEnd.y;
    float many = max(floor(size / CELL + 0.5), 1.0);
    cell.x = mix(0.5, fract(vEnd.x / size * many), track);
    vec2 o = (cell - vec2(0.5, 0.45)) * vec2(1.0, outside);
    float lamp = exp(-dot(o, o) * 9.0);

    float shape = 0.80 + 0.20 * n.z - 0.10 * abs(n.x);
    // The sides of letters are kept dark, so that their faces read.
    shape *= 1.0 - 0.68 * step(2.0, q.x);
    // Shade: in the bed of the slide towards its foot and its walls, low on the sides, and under the marble.
    shape *= mix(1.0, 0.70 + 0.30 * smoothstep(0.0, 0.62, q.x) - 0.22 * smoothstep(0.60, 0.84, q.x), bed);
    shape *= 1.0 - 0.28 * outside * (1.0 - cell.y) * track;
    float under = length(vBall + vec3(0.0, 0.0, 0.045));
    shape *= 1.0 - 0.60 * smoothstep(0.075, 0.015, under) - 0.14 * smoothstep(0.20, 0.05, under);
    // The bed is strung like a guitar, E A D G B E from the left. A note sets the string it is played on swinging: a wave that runs out along it from
    // where the marble is, shorter the higher the note, and dies away.
    float lane = clamp(floor((0.60 - vQ.x) * 5.0), 0.0, 5.0);
    int which = int(lane);
    float swing = uString[which].x * exp(-2.2 * abs(vAlong)) * sin(vAlong * uString[which].y - uString[which].z);
    float wire = abs(vQ.x - (0.50 - lane * 0.20) - swing * 0.085);
    float thick = 0.017 - lane * 0.0018;
    float fine = fwidth(vQ.x) * 0.8 + 0.002;
    float string = bed * (1.0 - smoothstep(thick - fine, thick + fine, wire)) * clamp(1.5 - fine * 18.0, 0.0, 1.0);
    const float rough = 1.0;

    // Brightest where the marble is: the light goes along with it.
    float by = dot(vBall, vBall);
    float pool = 0.72 + 0.50 * exp(-by * 14.0);
    float fill = (0.40 + 0.46 * lamp * outside + 0.10 * cell.y) * shape * rough * mix(1.0, pool, lit);
    float full = max(vOwn.r, max(vOwn.g, vOwn.b));
    vec3 own = vOwn.rgb * fill + full * 0.05 * lamp * lamp * outside * lit;
    // A soft lamp high up that has nothing to do with the music keeps the shape of it all to be seen.
    vec3 plastic = own + vec3(0.017, 0.018, 0.021) * (0.30 + 0.70 * max(n.z, 0.0)) * rough + vGot * (0.16 + 0.10 * n.z) * (1.0 - 0.7 * lit) * rough;
    // A lit neighbour shines in through the end they share, and along the plastic, dying away.
    vec3 spill = vEnd.x < 5.0 ? vBefore * (0.50 * exp(-vEnd.x * 13.0) + 0.10 * exp(-vEnd.x * 4.0)) + vAfter * (0.50 * exp(-vEnd.y * 13.0) + 0.10 * exp(-vEnd.y * 4.0)) : vec3(0.0);
    plastic += spill * shape * rough * (1.0 - 0.8 * lit);
    // The polish: a soft window of light from high up, and the room at a glancing angle.
    vec3 m = reflect(d, n);
    float gloss = smoothstep(0.80, 0.98, m.z * 0.92 + m.y * 0.36) * (0.5 + 0.5 * vWorld.z);
    plastic += (vec3(0.055) + 0.10 * vOwn.rgb) * gloss * (1.0 - step(2.0, q.x)) + f * (0.03 + 0.10 * vOwn.rgb);
    // A bright bevel just inside the trim, and the trim itself, which is black and shows only what shines on it.
    plastic += (0.012 + 0.16 * vOwn.rgb) * line(abs(edge - 0.0085), 0.0018) * step(q.x, 2.0);
    vec3 black = vec3(0.0035) + vGot * 0.035 + vOwn.rgb * 0.030 + f * 0.06 + spill * 0.10;
    // The tops of the rails are the line of the song itself, drawn in light.
    float tune = track * step(0.45, vQ.y) * line(edge, 0.0055);
    black = mix(black, vOwn.rgb * 1.5 + full * 0.25 * lit + spill * 0.4 + vec3(0.014), tune);
    // What the marble comes to next shows by its edges alone, more as it draws near.
    black += vOwn.rgb * (cue * 3.4) * max(tune, trim * step(5.0, vEnd.x));
    // A string is dark wire at rest, and bright where it swings.
    vec3 wired = mix(plastic * 0.42, vOwn.rgb * 1.2 + vec3(0.55) * max(lit, 0.25), min(1.0, uString[which].x * exp(-2.2 * abs(vAlong)) * 1.6));
    plastic = mix(plastic, wired, string);
    vec3 sum = mix(plastic, black, max(trim, tune));
    // The words, painted along the front of the track. They wait pale on the dark block; as the marble comes by they are lit.
    if (uLined > 0.01) {
        highp vec2 at = vLong / uLines.xy;
        float second = step(0.0, at.y) * step(at.y, 1.0);
        highp float x = mix(at.x, at.y, second);
        highp vec2 uv = vec2(x, (clamp((TOP - vQ.y) / (TOP - UNDER), 0.02, 0.98) + second) * 0.5);
        vec3 ink = texture(uLine, uv).rgb;
        float soft = textureLod(uLine, uv, 3.0).r;
        float front = step(1.4, q.x) * step(n.y, -0.5) * step(0.0, x) * step(x, 1.0) * uLined;
        float edgeOf = fwidth(ink.r) * 0.7 + 0.03;
        float letter = smoothstep(0.5 - edgeOf, 0.5 + edgeOf, ink.r) * front;
        float done = smoothstep(0.008, -0.008, ink.g - mix(uLines.z, uLines.w, second));
        sum *= 1.0 - 0.62 * smoothstep(0.02, 0.5, soft) * front * lit;
        sum = mix(sum, uInk * mix(0.16, 0.50 + 0.65 * full, done), letter);
    }
    // Piano keys: ivory and ebony under lacquer. A struck one is lit through.
    if (uKeys > 0.5 && vEnd.x > 7.5 && q.x < 0.6) {
        float ebony = step(q.x, 0.4);
        vec3 ivory = vec3(0.105, 0.098, 0.086) * (0.35 + 0.65 * n.z) * (1.0 - 0.75 * smoothstep(0.02, -0.40, vQ.y)) + vGot * 0.34 + vOwn.rgb * (0.85 + 1.2 * cue) + full * 0.30 * lit;
        sum = mix(ivory, vec3(0.004) + vGot * 0.05, ebony) * (1.0 - 0.5 * smoothstep(0.075, 0.015, under)) + vec3(0.10) * gloss + f * 0.09;
    }
    color = vec4(shown(sum), 1.0);
}
