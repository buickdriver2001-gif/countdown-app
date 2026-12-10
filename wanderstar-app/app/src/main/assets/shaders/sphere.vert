// A unit sphere stretched to radius uScale round a planet (for its air and its clouds)
layout(location = 0) in vec3 aPos;
uniform mat4 uVP;
uniform float uScale;
out vec3 vCam;      // relative to the camera
out vec3 vDir;      // direction from the planet's centre
uniform vec3 uCenter;   // the planet's centre relative to the camera
void main() {
    vDir = aPos;
    vCam = uCenter + aPos * uScale;
    gl_Position = uVP * vec4(vCam, 1.0);
}
