// A stretch of the round wall, for the words: sixteen upright strips, with no corners of their own to be read.
uniform mat4 uView;
uniform vec3 uMiddle;       // the middle of the room, from the eye, at the height of the words
uniform vec3 uPlace;        // where along the wall, how far it reaches to each side, in radians, and how high
out vec2 vUv;
void main() {
    float x = float(gl_VertexID / 2) / 16.0;
    float y = float(gl_VertexID % 2);
    // Seen from within, right is the way the angle falls.
    float a = uPlace.x - (x * 2.0 - 1.0) * uPlace.y;
    vUv = vec2(x, 1.0 - y);
    gl_Position = uView * vec4(uMiddle + vec3(cos(a) * 2.6, sin(a) * 2.6, (y - 0.5) * uPlace.z), 1.0);
}
