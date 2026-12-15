// A slim black post, with a thin ring of light every so often that answers to the track it carries.
in float vAcross;
in float vDown;
in float vZone;
uniform vec3 uPalette[4];
out vec4 color;
void main() {
    vec4 track = texture(uZones, vec2((floor(vZone) + 0.5) / 512.0, 0.5));
    float round = sqrt(max(1.0 - vAcross * vAcross, 0.0));
    float ring = 1.0 - smoothstep(0.004, 0.007, abs(fract(vDown / 0.45 + 0.75) - 0.5) * 0.45);
    vec3 c = vec3(0.006) + vec3(0.020) * round + vec3(0.06) * smoothstep(0.85, 1.0, 1.0 - abs(vAcross + 0.4)) + track.rgb * 0.22 * round * exp(-vDown * 4.0);
    c = mix(c, track.rgb * 0.9 + uPalette[0] * 0.10, ring);
    color = vec4(shown(c), 1.0);
}
