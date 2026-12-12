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
    float j = hash12(gl_FragCoord.xy);
    for (int i = 0; i < 16; i++) {
        float t = t0 + (float(i) + j) / 16.0 * L;
        vec3 p = (oc + d * t) / uRadius;
        float r = length(p);
        vec3 n = turn(p / max(r, 1e-3), r * 1.6 + uSeed);
        vec4 a = texture(uNoiseCube, n);
        vec4 a2 = texture(uNoiseCube, turn(n.zxy, -r * 2.1 + uSeed * 1.7));
        vec4 a3 = texture(uNoiseCube, n * 2.4 + vec3(uSeed * 0.02));
        float dens;
        vec3 tint;
        if (uDust > 0.5) {
            float billow = a.r * 0.45 + a2.g * 0.35 + a3.b * 0.28;
            float puff = smoothstep(0.22, 0.68, billow);
            float wisp = smoothstep(0.35, 0.8, a2.a * 0.6 + a.g * 0.4);
            dens = puff * puff * (0.35 + 0.65 * wisp) * 5.2 * smoothstep(1.0, 0.12, r);
            tint = mix(uColA, uColB, clamp(a3.r * 1.3 + r * 0.25, 0.0, 1.0));
            tint += vec3(0.08, 0.07, 0.05) * (1.0 - r) * puff;
        } else {
            float filaments = a.r * 0.55 + a2.g * 0.4 + a3.b * 0.3;
            float ridge = pow(clamp(1.0 - abs(filaments * 2.0 - 1.0), 0.0, 1.0), 3.0);
            dens = (max(filaments - 0.62, 0.0) * 1.6 + ridge * 0.9) * smoothstep(1.0, 0.35, r);
            tint = mix(uColA, uColB, clamp(a2.a * 1.4 - 0.15, 0.0, 1.0));
        }
        col += tint * dens;
        acc += dens;
    }
    float k = L / uRadius / 16.0;
    acc *= k * 2.6;
    col *= k * 2.6;
    float alpha = 1.0 - exp(-acc * 1.6);
    frag = outColor(col * uBright / max(acc, 1e-3) * alpha, alpha * 0.8);
}
