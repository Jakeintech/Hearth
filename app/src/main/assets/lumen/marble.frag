// Clear glass over a swirl of red and ivory, lit by the strips it runs between.
in vec3 vAt;
uniform vec3 uEye;
uniform vec3 uBall;
uniform float uRadius;
uniform mat3 uTurn;        // from the world to the marble
uniform vec3 uTan;
uniform vec3 uLeft;
uniform float uHere;       // the zone it is in
uniform vec3 uKey;         // towards the lamp
out vec4 color;

vec3 swirl(vec3 p) {
    float bend = 0.35 * sin(p.x * 3.1 + 1.0) * sin(p.y * 2.7) + 0.2 * sin(p.z * 5.0);
    float wave = 0.5 + 0.5 * cos(atan(p.y, p.x) + p.z * 2.55 + bend);
    vec3 red = mix(vec3(0.15, 0.002, 0.003), vec3(0.66, 0.013, 0.010), smoothstep(0.0, 0.5, wave));
    red = mix(red, vec3(0.40, 0.005, 0.005), smoothstep(0.6, 0.84, wave));
    float w = fwidth(wave) + 0.004;
    red = mix(red, vec3(0.85, 0.50, 0.32), 0.8 * smoothstep(0.012 + w, 0.004, abs(wave - 0.57)));
    return mix(red, vec3(0.94, 0.82, 0.66), smoothstep(0.86 - w, 0.86 + w, wave));
}

void main() {
    vec3 d = normalize(vAt - uEye);
    vec3 o = uEye - uBall;
    float b = dot(o, d);
    float h = b * b - dot(o, o) + uRadius * uRadius;
    if (h < 0.0) discard;
    vec3 n = (o + d * (-b - sqrt(h))) / uRadius;
    float facing = max(-dot(d, n), 0.0);
    float f = 0.04 + 0.96 * pow(1.0 - facing, 5.0);
    // Through the glass to the swirl just under it.
    vec3 r = refract(d, n, 0.667);
    float rb = dot(n, r);
    float rh = rb * rb - 1.0 + 0.865;
    vec3 q = n + r * (-rb - sqrt(max(rh, 0.0)));
    vec3 up = cross(uTan, uLeft);
    vec3 base = swirl(uTurn * normalize(q));
    vec3 here = led(uHere);
    vec3 ahead = led(uHere + 0.8);
    vec3 nn = normalize(q);
    // Light comes from both walls, low down, and from under the groove; a small lamp keeps it readable.
    float sideways = dot(nn, uLeft);
    float low = 0.55 - 0.45 * dot(nn, up);
    vec3 fill = here * (0.16 + 0.42 * low * (0.45 + abs(sideways))) + ahead * 0.06;
    float lamp = max(dot(nn, uKey), 0.0);
    vec3 sum = base * (fill + vec3(1.15) * lamp * lamp + vec3(0.07));
    // In the glass: the strips as bright curves, the lamp as a point.
    vec3 m = reflect(d, n);
    vec3 s = vec3(dot(m, uTan), dot(m, uLeft), dot(m, up));
    vec2 at = vec2(dot(n, uLeft), dot(n, up)) * uRadius + vec2(0.0, uRadius);
    float lines = 0.0;
    for (int i = 0; i < 2; i++) {
        vec2 c = vec2(i == 0 ? STRIP.x : -STRIP.x, STRIP.y);
        // The wall it runs beside is one broad light; its top edge is the brightest line in it.
        lines += 0.55 * smoothstep(0.050, 0.008, pass(at, s, c).x) + 0.6 * smoothstep(0.007, 0.002, pass(at, s, vec2(c.x * 0.87, 0.085)).x);
    }
    sum += here * lines * (0.10 + 0.9 * f);
    sum += vec3(1.0, 0.97, 0.92) * (smoothstep(0.988, 0.994, dot(m, uKey)) * 1.6 + 0.05 * f);
    float edge = smoothstep(0.0, 0.03, h / (uRadius * uRadius));
    color = vec4(shown(sum), edge);
}
