// What every shader of the run knows about the light: two strips run inside the walls, at (+-STRIP.x, STRIP.y) of the
// cross-section, and each zone of them has its own colour. uZones is a ring of them, linear light.
const vec2 STRIP = vec2(0.098, 0.025);
const float PER_ZONE = 5.6;     // zones to a metre
const float RING = 512.0;
uniform highp sampler2D uZones;

mediump vec3 led(highp float zone) {
    // Colours meet over a fifth of a zone, not over a whole one.
    highp float z = zone - 0.5;
    highp float f = floor(z);
    highp float m = clamp((z - f) * 5.0 - 2.0, 0.0, 1.0);
    return texture(uZones, vec2((f + 0.5 + m) / RING, 0.5)).rgb;
}

// How a ray in the cross-section (from q, along d; d.x is along the track) passes a strip at c: x how near, y how far on.
vec2 pass(vec2 q, vec3 d, vec2 c) {
    vec2 o = c - q;
    float h = max(dot(o, d.yz) / (dot(d.yz, d.yz) + 1e-4), 0.0);
    return vec2(length(o - d.yz * h), h);
}

// To the screen: the brighter the light the more slowly it climbs, all three channels together, so that a bright block keeps its colour
// and its shape; only the very brightest runs a little towards white.
mediump vec3 shown(mediump vec3 c) {
    mediump float m = max(c.r, max(c.g, c.b)) + 0.001;
    mediump float to = m / (m + 0.62) * 1.12;
    c = c * (to / m) + 0.10 * max(to - 0.80, 0.0) * 2.0;
    return sqrt(min(c, vec3(1.0)));
}
