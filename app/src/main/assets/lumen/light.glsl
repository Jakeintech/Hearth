// What every shader of the run knows about the light: two strips run inside the walls, at (+-STRIP.x, STRIP.y) of the
// cross-section, and each zone of them has its own colour. uZones is a ring of them, linear light.
const vec2 STRIP = vec2(0.098, 0.025);
const float PER_ZONE = 5.6;     // zones to a metre
const float RING = 512.0;
uniform sampler2D uZones;

vec3 led(float zone) {
    // Colours meet over a fifth of a zone, not over a whole one.
    float z = zone - 0.5;
    float f = floor(z);
    float m = smoothstep(0.40, 0.60, z - f);
    return texture(uZones, vec2((f + 0.5 + m) / RING, 0.5)).rgb;
}

// How a ray in the cross-section (from q, along d; d.x is along the track) passes a strip at c: x how near, y how far on.
vec2 pass(vec2 q, vec3 d, vec2 c) {
    vec2 o = c - q;
    float h = max(dot(o, d.yz) / (dot(d.yz, d.yz) + 1e-4), 0.0);
    return vec2(length(o - d.yz * h), h);
}

// Each channel reaches full on its own, as an LED seen by a camera does.
vec3 shown(vec3 c) {
    c = c * 0.68;
    c = min(c, vec3(1.0)) - 0.10 * clamp(c - 0.8, 0.0, 0.2) / 0.2 * step(c, vec3(1.0));
    return pow(max(c, 0.0), vec3(1.0 / 2.2));
}
