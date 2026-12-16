// Words of the song, on the wall or on the floor. Sprayed: thick paint with a soft, speckled edge, some of it around, and here and there a run. Printed: clean
// paint, a little worn. Thrown: light through a stencil, soft at the edge. What is being sung is the brightest, what has been sung stays, what is to come is dim.
in vec2 vUv;
uniform sampler2D uWords;
uniform vec3 uPaint;
uniform float uSung;
uniform float uMuch;
uniform float uType;        // 0 sprayed, 1 printed, 2 thrown
uniform float uWord;        // how much of the line one word is
uniform float uFront;       // 1 for the coat that goes over what stands before the wall
out vec4 color;

float speck(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

void main() {
    vec2 grain = floor(vUv * vec2(640.0, 320.0));
    float n = speck(grain);
    float m = textureLod(uWords, vUv, 1.5).r;
    float near = textureLod(uWords, vUv, 4.5).r;
    float paint = smoothstep(0.30, 0.62, m + (n - 0.5) * 0.30);
    float mist = near * step(1.0 - 0.45 * near, speck(grain + 71.0)) * 0.45;
    // A run: in a few narrow columns the paint has crept down from the foot of a letter.
    float column = floor(vUv.x * 170.0);
    float chance = speck(vec2(column, 3.0));
    float run = 0.0;
    if (chance > 0.86) {
        float reach = (chance - 0.86) * 0.9;
        float off = abs(fract(vUv.x * 170.0) - 0.5);
        run = max(textureLod(uWords, vUv - vec2(0.0, reach * 0.5), 1.0).r, textureLod(uWords, vUv - vec2(0.0, reach), 1.0).r) * smoothstep(0.40, 0.22, off) * 0.8;
    }
    float all = max(paint, max(mist, run));
    float done = smoothstep(0.006, -0.006, textureLod(uWords, vUv, 0.0).g - uSung);
    // The word that is being sung, and how it sinks back once the next has begun.
    float since = (uSung - textureLod(uWords, vUv, 0.0).g) / uWord;
    float now = done * (1.0 - 0.38 * smoothstep(0.9, 2.2, since));
    float crisp = texture(uWords, vUv).r;
    float edge = fwidth(crisp) * 0.8 + 0.02;
    float print = smoothstep(0.5 - edge, 0.5 + edge, crisp);
    if (uType > 1.5) {
        // Light: the letter itself, and a breath of it round about.
        float glow = textureLod(uWords, vUv, 3.0).r * 0.30 + near * 0.16;
        float much = mix(0.17, 1.0, now);
        vec3 light = mix(vec3(0.62, 0.66, 0.74), uPaint, 0.35 + 0.65 * done);
        float body = print * (0.85 + 0.15 * m);
        color = vec4(light * (body + glow * done * 0.5) * much, body * mix(0.25, 0.75, now)) * uMuch * mix(1.0, 0.8, uFront);
        return;
    }
    if (uType > 0.5) all = print * (0.90 + 0.10 * n);
    vec3 c = mix(vec3(0.30, 0.31, 0.34), uPaint * (0.90 + 0.10 * n) * mix(0.62, 1.0, now / max(done, 0.01)), done);
    float cover = all * mix(0.55, 1.0, done);
    vec4 wall = vec4(c, 1.0) * cover;
    // In front, the letters alone, pale ones plainer than on the wall, with a soft shade round them to stand out from.
    float letter = (uType > 0.5 ? print : paint) * mix(0.80, 1.0, done);
    float shade = smoothstep(0.02, 0.45, textureLod(uWords, vUv, 3.5).r) * 0.62;
    vec4 front = vec4(mix(vec3(0.62, 0.64, 0.68), c, done) * letter, letter + shade * (1.0 - letter));
    color = mix(wall, front, uFront) * uMuch;
}
