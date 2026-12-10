layout(location = 0) in vec3 aPos;      // on a flat ring of radius 1 (the inner edge set by uIn)
uniform mat4 uVP;
uniform vec3 uCenter;   // the planet's centre relative to the camera
uniform mat3 uBasis;    // the ring's plane
uniform float uOut;
out vec3 vCam;
out vec3 vLocal;
void main() {
    vLocal = uBasis * (aPos * uOut);
    vCam = uCenter + vLocal;
    gl_Position = uVP * vec4(vCam, 1.0);
}
