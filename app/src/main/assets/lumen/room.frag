// The room the run stands in, drawn small since it is all soft light: a floor of matte blocks of different heights and a plain wall all round.
// They have no light of their own. What shows of them is what the lit blocks of the run throw on them.
in vec2 vUv;
uniform mat4 uBack;         // from the screen to a direction in the world
uniform vec3 uFoot;         // the eye over the grid of the floor: where in it, and how high over it
uniform vec2 uMiddle;       // the middle of the room, from the eye
uniform vec4 uBeam[6];      // beams of light: where each stands, from the eye, and how far it leans for every metre up
uniform vec3 uBeamLight[6];
uniform vec3 uRing;         // the light of the rings round the wall
out vec4 color;

const float CELL = 0.34, HIGH = 0.12, WALL = 2.7;

float height(vec2 c) {
    vec3 p = fract(vec3(mod(c, 64.0).xyx) * 0.1031);
    p += dot(p, p.yzx + 33.33);
    float r = fract((p.x + p.y) * p.z);
    return HIGH * r * r;
}

void main() {
    vec4 far = uBack * vec4(vUv * 2.0 - 1.0, 1.0, 1.0);
    vec3 d = normalize(far.xyz / far.w);
    // How far to the wall.
    float a = dot(d.xy, d.xy) + 1e-5;
    float b = dot(d.xy, uMiddle);
    float wall = (b + sqrt(max(b * b - a * (dot(uMiddle, uMiddle) - WALL * WALL), 0.0))) / a;
    vec3 n = normalize(vec3(uMiddle - d.xy * wall, 0.0));
    float t = wall;
    float gloss = 0.0;
    // The wall is laid in broad courses, each standing out a little from the next, so that light from above and below finds edges on it.
    float course = (d.z * wall + uFoot.z) / 0.42;
    float edge = fract(course);
    n = normalize(n + vec3(0.0, 0.0, 1.1 * smoothstep(0.90, 0.97, edge) - 1.1 * smoothstep(0.10, 0.03, edge)));
    float seam = 1.0 - 0.75 * smoothstep(0.018, 0.0, min(edge, 1.0 - edge));
    if (d.z < -1e-3) {
        float s = max((HIGH - uFoot.z) / d.z, 0.0);
        float end = -uFoot.z / d.z;
        if (s < wall) {
            vec2 at = (uFoot.xy + d.xy * s) / CELL;
            vec2 c = floor(at);
            vec2 dir = sign(d.xy);
            vec2 per = CELL / max(abs(d.xy), vec2(1e-4));
            vec2 next = s + (dir * (c - at) + max(dir, 0.0)) * per;
            vec3 face = vec3(0.0, 0.0, 1.0);
            for (int i = 0; i < 14; i++) {
                float h = height(c);
                float z = uFoot.z + d.z * s;
                if (z <= h && i > 0) break;                                    // into the side of a block
                float on = min(next.x, next.y);
                float down = (h - uFoot.z) / d.z;
                if (down <= on) { s = max(down, s); face = vec3(0.0, 0.0, 1.0); break; }     // on top of it
                s = on;
                if (next.x < next.y) { c.x += dir.x; next.x += per.x; face = vec3(-dir.x, 0.0, 0.0); }
                else { c.y += dir.y; next.y += per.y; face = vec3(0.0, -dir.y, 0.0); }
            }
            if (s < wall) { t = min(s, end); n = face; gloss = 0.30; seam = 1.6; }
        }
    }
    vec3 p = d * t;
    vec3 r = reflect(d, n);
    vec3 sum = vec3(0.0022, 0.0022, 0.0030) * (0.6 + 0.6 * n.z);
    for (int i = 0; i < LAMPS; i++) {
        vec3 to = uLamp[i] - p;
        float q = dot(to, to) + 0.02;
        float lean = max(dot(n, to), 0.0) * inversesqrt(q);
        // Matte, and over it the lamp itself seen faintly in the polish.
        float along = max(dot(to, r), 0.0);
        vec3 off = to - r * along;
        sum += uGlow[i] * (0.013 * seam * lean / q + gloss * 0.006 / (dot(off, off) * 6.0 + 0.02 + 0.05 * along * along));
    }
    if (gloss == 0.0) { float e = min(edge, 1.0 - edge) * 0.42; sum += uRing * (0.0007 / (e * e + 0.0009)) * step(0.5, fract(floor(course + 0.5) * 0.5 + 0.1)); }
    // The beams, seen in the air wherever the line of sight passes near one.
    for (int i = 0; i < 6; i++) {
        vec3 b = normalize(vec3(uBeam[i].zw, 1.0));
        vec3 o = vec3(uBeam[i].xy, -uFoot.z);
        vec3 c = cross(d, b);
        float q = dot(c, c) + 1e-4;
        float near = dot(o, c);
        float at = dot(cross(o, b), c) / q;      // how far along the sight
        float off = near * near / q;
        sum += uBeamLight[i] * step(0.1, at) * (0.00022 / (off + 0.00012) + 0.006 / (off + 0.03) * 0.35) * 0.55;
    }
    float grain = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453);
    color = vec4(shown(sum) + (grain - 0.5) / 160.0, 1.0);
}
