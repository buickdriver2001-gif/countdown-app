layout(location = 0) in vec3 aPos;     // camera-relative corner
layout(location = 1) in vec4 aCol;     // colour; a: brightness (fire) or how thick (smoke)
layout(location = 2) in vec2 aUV;      // -1..1 across the sprite
layout(location = 3) in vec3 aMisc;    // seed, age (0..1), kind (0 fire, 1 smoke, 2 shock ring, 3 glow)
uniform mat4 uVP;
out vec4 vCol;
out vec2 vUV;
out vec3 vMisc;
void main() {
    vCol = aCol;
    vUV = aUV;
    vMisc = aMisc;
    gl_Position = uVP * vec4(aPos, 1.0);
}
