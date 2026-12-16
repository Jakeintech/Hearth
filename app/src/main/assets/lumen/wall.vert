// The picture of a line of the song, put where it can be read, and turned a little as the wall is.
uniform vec4 uPlace;        // its middle on the screen, and half its width and height
uniform float uLean;        // how much further one side of it is than the other
uniform float uLies;        // 1 for words on the floor, and where their corners are
uniform vec3 uCorner[4];
uniform mat4 uView;
out vec2 vUv;
void main() {
    vec2 c = vec2(gl_VertexID % 2, gl_VertexID / 2) * 2.0 - 1.0;
    vUv = vec2(c.x * 0.5 + 0.5, 0.5 - c.y * 0.5);
    if (uLies > 0.5) { gl_Position = uView * vec4(uCorner[gl_VertexID], 1.0); return; }
    float w = 1.0 + c.x * uLean;
    vec2 p = uPlace.xy + c * uPlace.zw / w;
    gl_Position = vec4(p * w, 0.0, w);
}
