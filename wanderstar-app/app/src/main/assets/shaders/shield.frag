#include common
in vec3 vCam;
in vec3 vN;
in vec3 vObj;
uniform vec3 uColor;
uniform float uAmt;     // how bright (it flares when hit, then fades)
uniform float uTime;
out vec4 frag;
void main() {
    vec3 v = normalize(-vCam);
    float rim = pow(1.0 - abs(dot(normalize(vN), v)), 2.2);
    // A faint grid of cells rippling over it
    vec3 q = vObj * 9.0;
    float cells = smoothstep(0.82, 0.98, max(abs(sin(q.x + uTime * 1.3)), max(abs(sin(q.y * 1.15 - uTime)), abs(sin(q.z * 0.9 + uTime * 0.7)))));
    float a = uAmt * (rim * 1.6 + 0.08 + cells * 0.35 * rim);
    frag = outColor(uColor * a, 1.0);
}
