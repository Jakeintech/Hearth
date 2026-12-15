// Sections of coloured tube, one on another as in a toy run, dark until the track they carry is lit: then the top ones catch its light.
in float vAcross;
in float vDown;
in float vZone;
uniform vec3 uPalette[4];
out vec4 color;
void main() {
    float at = vDown / 0.20;
    float n = floor(at);
    float joint = min(fract(at), 1.0 - fract(at)) * 0.20;
    vec3 own = uPalette[int(mod(n + floor(vZone), 4.0))];
    vec4 track = texture(uZones, vec2((floor(vZone) + 0.5) / 512.0, 0.5));
    float round = sqrt(max(1.0 - vAcross * vAcross, 0.0));
    float collar = 1.0 - smoothstep(0.005, 0.008, joint);
    vec3 c = own * (0.05 + 0.10 * round + track.a * 0.55 * exp(-vDown * 2.2) * round) + track.rgb * 0.10 * exp(-vDown * 5.0);
    c += vec3(0.05) * smoothstep(0.90, 1.0, 1.0 - abs(vAcross + 0.45));
    color = vec4(shown(mix(c, c * 0.15, collar)), 1.0);
}
