// Words sprayed on the wall: thick paint with a soft, speckled edge, some of it on the wall around, and here and there a run. What has been
// sung is in bright paint; what is to come is a pale first coat.
in vec2 vUv;
uniform sampler2D uWords;
uniform vec3 uPaint;
uniform float uSung;
uniform float uMuch;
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
    vec3 c = mix(vec3(0.30, 0.31, 0.34), uPaint * (0.88 + 0.12 * n), done);
    float cover = all * mix(0.55, 1.0, done);
    vec4 wall = vec4(c, 1.0) * cover;
    // In front, the letters alone, pale ones plainer than on the wall, with a soft shade round them to stand out from.
    float letter = paint * mix(0.80, 1.0, done);
    float shade = smoothstep(0.02, 0.45, textureLod(uWords, vUv, 3.5).r) * 0.62;
    vec4 front = vec4(mix(vec3(0.62, 0.64, 0.68), c, done) * letter, letter + shade * (1.0 - letter));
    color = mix(wall, front, uFront) * uMuch;
}
