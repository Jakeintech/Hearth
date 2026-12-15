// What every shader of the run knows about the light: two strips run inside the walls, at (+-STRIP.x, STRIP.y) of the
// cross-section, and each zone of them has its own colour. uZones is a ring of them, linear light.
const vec2 STRIP = vec2(0.118, 0.0);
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

// To the screen, as a film would show it. The brighter the light the more slowly it climbs, all three channels together, so that a bright block keeps its
// colour and its shape; then a soft S for contrast, the shadows a little towards blue, the highlights a little towards warm white.
mediump vec3 shown(mediump vec3 c) {
    mediump float m = max(c.r, max(c.g, c.b)) + 0.001;
    mediump float to = m / (m + 0.72) * 1.08;
    c *= to / m;
    c = sqrt(c);
    mediump float y = dot(c, vec3(0.30, 0.59, 0.11));
    c = mix(vec3(y), c, 0.94 - 0.16 * smoothstep(0.62, 1.0, y));
    c = c * c * (3.0 - 2.0 * c) * 0.55 + c * 0.45;
    c += vec3(0.004, 0.007, 0.014) * (1.0 - y) * (1.0 - y);
    return min(mix(c, c * vec3(1.03, 1.0, 0.95), smoothstep(0.5, 1.0, y)), vec3(1.0));
}
