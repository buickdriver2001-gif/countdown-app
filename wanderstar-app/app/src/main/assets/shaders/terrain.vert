layout(location = 0) in vec3 aPos;
layout(location = 1) in vec4 aNrm;
layout(location = 2) in vec4 aCol;
layout(location = 3) in vec2 aAux;
uniform mat4 uVP;           // projection x turn of the camera (no move)
uniform vec3 uChunkCam;     // the patch's middle, relative to the camera
uniform vec3 uChunkLocal;   // the patch's middle, relative to the planet's centre
out vec3 vCam;
out vec3 vLocal;
out vec3 vNrm;
out vec4 vCol;
out vec2 vAux;
out float vSunVis;

void main() {
    vCam = aPos + uChunkCam;
    vLocal = aPos + uChunkLocal;
    vNrm = aNrm.xyz;
    vSunVis = clamp(aNrm.w, 0.0, 1.0);
    vCol = vec4(aCol.rgb * aCol.rgb, aCol.a);
    vAux = aAux;
    gl_Position = uVP * vec4(vCam, 1.0);
}
