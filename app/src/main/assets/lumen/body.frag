// Clear acrylic lit from inside, worked out for each pixel in the cross-section of the track: the line of sight is bent as it
// enters, and where it then passes a strip, or the mirror image of one in the faces of the wall, there is light. That is what
// gives the bright core, the second and third lines beside it, and the glowing edges; none of them is drawn.
in vec3 vPos;
in vec3 vTan;
in vec3 vLeft;
in vec2 vQ;
in vec3 vN;
in float vZone;
uniform vec3 uEye;
out vec4 color;

const float IN = 0.085, OUT = 0.112, TOP = 0.085, UNDER = -0.028;

void main() {
    vec3 t = normalize(vTan);
    vec3 l = normalize(vLeft);
    vec3 u = cross(t, l);
    vec3 w = normalize(vPos - uEye);
    vec3 d = vec3(dot(w, t), dot(w, l), dot(w, u));
    vec3 n = normalize(vN);
    float facing = max(-dot(d, n), 0.02);
    float f = 0.04 + 0.96 * pow(1.0 - facing, 5.0);
    vec3 r = refract(d, n, 0.671);
    // Which wall: the one this point is in; under the floor of the groove, the one the line of sight leans towards.
    float side = abs(vQ.x) > 0.07 ? sign(vQ.x) : (r.y < 0.0 ? -1.0 : 1.0);
    vec2 s = vec2(side * STRIP.x, STRIP.y);

    vec3 sum = vec3(0.0);
    // The strip itself, through this face: so bright that its colour burns towards white in the middle.
    vec2 p = pass(vQ, r, s);
    vec3 here = led(vZone + r.x * p.y * PER_ZONE);
    sum += here * (smoothstep(0.0058, 0.0040, p.x) * 5.0 + 0.0000135 / (p.x * p.x + 0.00006));
    sum += vec3(0.35) * smoothstep(0.0040, 0.0010, p.x) * dot(here, vec3(0.5));
    // Its images in the outside, the inside, the top and the underside of the wall.
    float a = pass(vQ, r, vec2(side * (2.0 * OUT - STRIP.x), s.y)).x;
    float b = pass(vQ, r, vec2(side * (2.0 * IN - STRIP.x), s.y)).x;
    float c = pass(vQ, r, vec2(s.x, 2.0 * TOP - s.y)).x;
    float e = pass(vQ, r, vec2(s.x, 2.0 * UNDER - s.y)).x;
    vec4 lines = smoothstep(vec4(0.0070), vec4(0.0030), vec4(a, b, c, e)) * vec4(0.45, 0.30, 0.35, 0.20);
    sum += here * dot(lines, vec4(1.0));
    // The long edges of the wall gather light from all along the strip.
    float rim = smoothstep(0.0032, 0.0012, min(length(vQ - vec2(side * OUT, TOP)), length(vQ - vec2(side * IN, TOP))) - 0.0006);
    float foot = smoothstep(0.0032, 0.0012, length(vQ - vec2(side * OUT, UNDER)) - 0.0006);
    vec3 mean = led(vZone);
    sum += mean * (rim * 0.85 + foot * 0.12);
    // The end of a piece does the same.
    sum += mean * abs(n.x) * 0.5;
    // Light scattered on its way through, strongest near the strips.
    float close = length(vQ - s);
    sum += mean * (0.022 + 0.000060 / (close * close + 0.0009));
    // What the polished surface mirrors: across the groove, the strip of the other wall and that wall's edge.
    vec3 m = reflect(d, n);
    vec2 g = pass(vQ, m, vec2(-s.x, s.y));
    float k = pass(vQ, m, vec2(-side * IN, TOP)).x;
    vec3 far = led(vZone + m.x * g.y * PER_ZONE);
    float across = step(0.0, -m.y * side);
    sum += across * f * far * (smoothstep(0.014, 0.004, g.x) * 2.6 + smoothstep(0.005, 0.001, k) * 1.2 + 0.05);
    sum += f * vec3(0.008, 0.009, 0.011);
    // A rounded face turns away from the eye a little sooner than its triangles do: fade it out before they vanish one by one.
    float turned = smoothstep(0.02, 0.20, -dot(d, n) + abs(n.x));
    color = vec4(shown(sum) * turned, clamp(0.30 + 0.60 * f, 0.0, 1.0) * turned);
}
