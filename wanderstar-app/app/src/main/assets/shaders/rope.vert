layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNrm;
layout(location = 2) in vec3 aCol;
uniform mat4 uVP;
out vec3 vNrm;
out vec3 vCol;
void main() {
    vNrm = aNrm;
    vCol = aCol;
    gl_Position = uVP * vec4(aPos, 1.0);
}
