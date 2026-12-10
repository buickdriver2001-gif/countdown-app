// A black hole's disc: a flat ring round uCenter in the plane of uAx and uAz
layout(location = 0) in vec3 aRing;     // cos and sin of the angle round, and how far across (0 inner .. 1 outer)
uniform mat4 uVP;
uniform vec3 uCenter;
uniform vec3 uAx;
uniform vec3 uAz;
uniform float uInner;
uniform float uOuter;
out vec3 vRing;
void main() {
    vRing = aRing;
    float r = mix(uInner, uOuter, aRing.z);
    vec3 p = uCenter + (uAx * aRing.x + uAz * aRing.y) * r;
    gl_Position = uVP * vec4(p, 1.0);
}
