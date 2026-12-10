layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNrm;
layout(location = 2) in vec3 aCol;
layout(location = 3) in vec3 aExt;   // x: how much the world's tint applies, y: how much it sways, z: glow
layout(location = 4) in vec4 iPos;   // where (from the set's middle) and how big
layout(location = 5) in vec4 iUp;    // which way is up, and the turn about it
layout(location = 6) in vec3 iTint;
uniform mat4 uVP;
uniform vec3 uOrigin;       // the set's middle, relative to the camera
uniform vec3 uOriginLocal;  // the set's middle, relative to the planet's centre
uniform float uTime;
out vec3 vCam;
out vec3 vLocal;
out vec3 vNrm;
out vec3 vCol;
out float vGlow;
out float vLeaf;

void main() {
    vec3 up = iUp.xyz;
    vec3 ref = abs(up.y) < 0.9 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0);
    vec3 t1 = normalize(cross(ref, up));
    vec3 t2 = cross(up, t1);
    float c = cos(iUp.w), s = sin(iUp.w);
    vec3 ax = t1 * c + t2 * s;
    vec3 az = cross(ax, up);
    vec3 p = aPos * iPos.w;
    // The wind: a slow lean and a quicker flutter, different for each plant
    float ph = dot(iPos.xyz, vec3(0.13, 0.07, 0.11));
    float gust = sin(uTime * 1.1 + ph) * 0.6 + sin(uTime * 2.7 + ph * 1.7) * 0.25 + sin(uTime * 6.0 + ph * 3.1 + aPos.x * 2.0) * 0.08;
    vec3 w = ax * p.x + up * p.y + az * p.z + (ax * 0.8 + az * 0.6) * gust * aExt.y * max(aPos.y, 0.0) * 0.03;
    vCam = uOrigin + iPos.xyz + w;
    vLocal = uOriginLocal + iPos.xyz + w;
    vNrm = ax * aNrm.x + up * aNrm.y + az * aNrm.z;
    vCol = mix(aCol, aCol * iTint, aExt.x);
    vGlow = aExt.z;
    vLeaf = aExt.y;
    gl_Position = uVP * vec4(vCam, 1.0);
}
