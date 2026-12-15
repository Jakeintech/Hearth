// The room the run stands in, drawn small since it is all soft light: a polished dark floor, and a heavy curtain all round that falls in deep folds. They have
// no light of their own. What shows of them is what the lit blocks of the run throw on them.
in vec2 vUv;
uniform mat4 uBack;         // from the screen to a direction in the world
uniform vec3 uFoot;         // the eye over the floor: how high, last
uniform vec2 uMiddle;       // the middle of the room, from the eye
out vec4 color;

const float WALL = 2.7;

void main() {
    vec4 far = uBack * vec4(vUv * 2.0 - 1.0, 1.0, 1.0);
    vec3 d = normalize(far.xyz / far.w);
    float a = dot(d.xy, d.xy) + 1e-5;
    float b = dot(d.xy, uMiddle);
    float wall = (b + sqrt(max(b * b - a * (dot(uMiddle, uMiddle) - WALL * WALL), 0.0))) / a;
    vec2 out2 = d.xy * wall - uMiddle;
    float turn = atan(out2.y, out2.x);
    vec3 n = normalize(vec3(-out2, 0.0));
    vec3 side = vec3(-n.y, n.x, 0.0);
    // Folds of two widths, so that they do not look ruled.
    float fold = sin(turn * 34.0 + 1.3 * sin(turn * 5.0));
    n = normalize(n + side * (0.75 * fold + 0.25 * sin(turn * 79.0)));
    float deep = 0.62 + 0.38 * cos(turn * 34.0 + 1.3 * sin(turn * 5.0));
    float t = wall;
    float gloss = 0.0;
    float down = d.z < -1e-3 ? -uFoot.z / d.z : 1e6;
    if (down < wall) { t = down; n = vec3(0.0, 0.0, 1.0); gloss = 0.55; deep = 0.5; }
    vec3 p = d * t;
    vec3 r = reflect(d, n);
    vec3 sum = vec3(0.0016, 0.0018, 0.0028);
    for (int i = 0; i < LAMPS; i++) {
        vec3 to = uLamp[i] - p;
        float q = dot(to, to) + 0.05;
        float lean = max(dot(n, to), 0.0) * inversesqrt(q);
        float along = max(dot(to, r), 0.0);
        vec3 off = to - r * along;
        sum += uGlow[i] * (0.0125 * deep * lean / q + gloss * 0.0045 / (dot(off, off) * 5.0 + 0.03 + 0.06 * along * along));
    }
    // The curtain goes up into the dark.
    sum *= 1.0 - 0.75 * smoothstep(0.3, 2.2, p.z) * (1.0 - step(0.1, gloss));
    float grain = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453);
    color = vec4(shown(sum) + (grain - 0.5) / 140.0, 1.0);
}
