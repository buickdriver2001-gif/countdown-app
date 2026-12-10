// A shield bubble: a unit sphere stretched round a ship
layout(location = 0) in vec3 aPos;
uniform mat4 uVP;
uniform vec3 uCenter;   // relative to the camera
uniform vec3 uAx;
uniform vec3 uAy;
uniform vec3 uAz;
out vec3 vCam;
out vec3 vN;
out vec3 vObj;
void main() {
    vObj = aPos;
    vec3 w = uAx * aPos.x + uAy * aPos.y + uAz * aPos.z;
    vN = normalize(uAx * aPos.x / dot(uAx, uAx) + uAy * aPos.y / dot(uAy, uAy) + uAz * aPos.z / dot(uAz, uAz));
    vCam = uCenter + w;
    gl_Position = uVP * vec4(vCam, 1.0);
}
