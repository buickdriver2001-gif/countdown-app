layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNrm;
layout(location = 2) in vec3 aCol;
layout(location = 3) in vec3 aMat;     // metal, roughness, kind
uniform mat4 uVP;
uniform mat4 uModel;
out vec3 vWorld;
out vec3 vNrm;
out vec3 vCol;
out vec3 vMat;
void main() {
    vec4 w = uModel * vec4(aPos, 1.0);
    vWorld = w.xyz;
    vNrm = mat3(uModel) * aNrm;
    vCol = aCol;
    vMat = aMat;
    gl_Position = uVP * w;
}
