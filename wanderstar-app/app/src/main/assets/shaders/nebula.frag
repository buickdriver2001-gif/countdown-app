#include common
// A vast cloud of glowing dust: the light it gives off along the line of sight through it (the camera may be inside)
in vec3 vCam;
in vec3 vDir;
uniform vec3 uCenter;        // its middle, relative to the camera
uniform float uRadius;
uniform vec3 uColA;
uniform vec3 uColB;
uniform float uSeed;
uniform float uBright;
uniform float uDust;         // 1: a soft dust cloud you fly through, not thin filaments
uniform samplerCube uNoiseCube;
out vec4 frag;

vec3 turn(vec3 p, float a) { float c = cos(a), s = sin(a); return vec3(c * p.x - s * p.z, p.y, s * p.x + c * p.z); }

void main() {
    vec3 d = normalize(vCam);
    vec3 oc = -uCenter;
    float b = dot(oc, d);
    float c = dot(oc, oc) - uRadius * uRadius;
    float h = b * b - c;
    if (h <= 0.0) discard;
    h = sqrt(h);
    float t0 = max(-b - h, 0.0);
    float t1 = -b + h;
    if (t1 <= 0.0) discard;
    float L = t1 - t0;
    vec3 col = vec3(0.0);
    float acc = 0.0;
    float j = hash12(gl_FragCoord.xy) * 0.8;
    for (int i = 0; i < 10; i++) {
        float t = t0 + (float(i) + j) / 10.0 * L;
        vec3 p = (oc + d * t) / uRadius;
        float r = length(p);
        // Noise read along directions, twisted with depth so it swirls in three dimensions
        vec3 n = turn(p / max(r, 1e-3), r * 1.3 + uSeed);
        vec4 a = texture(uNoiseCube, n);
        vec4 a2 = texture(uNoiseCube, turn(n.zxy, -r * 1.9 + uSeed * 1.7));
        float filaments = a.r * 0.6 + a2.g * 0.55 + a.b * 0.25;
        float dens = max(filaments - 0.72 + 0.5 * (1.0 - r), 0.0) * 1.8 * smoothstep(1.0, 0.5, r);
        if (uDust > 0.5) {
            float billow = a.r * 0.5 + a2.g * 0.4 + a.b * 0.22;
            dens = max(billow - 0.2, 0.0) * 3.4 * smoothstep(1.0, 0.2, r);
        }
        col += mix(uColA, uColB, clamp(a2.a * 1.4 - 0.2, 0.0, 1.0)) * dens;
        acc += dens;
    }
    float k = L / uRadius / 10.0;
    acc *= k * 2.2;
    col *= k * 2.2;
    float alpha = 1.0 - exp(-acc * 1.6);
    frag = outColor(col * uBright / max(acc, 1e-3) * alpha, alpha * 0.8);
}
