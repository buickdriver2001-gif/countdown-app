layout(location = 0) in vec3 aPos;     // camera-relative
layout(location = 1) in vec4 aCol;
layout(location = 2) in vec2 aUV;      // -1..1 across, 0..1 along
uniform mat4 uVP;
out vec4 vCol;
out vec2 vUV;
void main() {
    vCol = aCol;
    vUV = aUV;
    gl_Position = uVP * vec4(aPos, 1.0);
}
