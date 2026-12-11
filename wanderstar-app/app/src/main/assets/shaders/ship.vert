layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNrm;
layout(location = 2) in vec3 aCol;
layout(location = 3) in vec3 aMat;     // metal, roughness, glow
layout(location = 4) in vec2 aUv;      // texture coordinates (made models only)
uniform mat4 uVP;
uniform mat4 uModel;
out vec3 vCam;
out vec3 vNrm;
out vec3 vObj;
out vec3 vCol;
out vec3 vMat;
out vec2 vUv;
void main() {
    vec4 w = uModel * vec4(aPos, 1.0);
    vCam = w.xyz;
    vNrm = mat3(uModel) * aNrm;
    vObj = aPos;
    vCol = aCol;
    vMat = aMat;
    vUv = aUv;
    gl_Position = uVP * w;
}
