#include common
// Paints one face of a cube map: the shared cloud noise (uMode 0) or a system's sky of dust and nebulae (uMode 1)
in vec2 vUV;
uniform int uFace;
uniform int uMode;
uniform vec3 uSeed;
uniform vec3 uColA;
uniform vec3 uColB;
uniform vec3 uColC;
uniform vec3 uCore;         // toward the galaxy's bright core
uniform vec3 uPlane;        // square to the galaxy's disc
uniform float uNeb;         // how much nebula this system's sky has
out vec4 frag;

vec3 faceDir(int f, vec2 st) {
    vec2 c = st * 2.0 - 1.0;
    if (f == 0) return vec3(1.0, -c.y, -c.x);
    if (f == 1) return vec3(-1.0, -c.y, c.x);
    if (f == 2) return vec3(c.x, 1.0, c.y);
    if (f == 3) return vec3(c.x, -1.0, -c.y);
    if (f == 4) return vec3(c.x, -c.y, 1.0);
    return vec3(-c.x, -c.y, -1.0);
}

vec3 grad3(vec3 i) {
    float h = hash13(i) * 6.2831853;
    float z = hash13(i + 17.31) * 2.0 - 1.0;
    float r = sqrt(1.0 - z * z);
    return vec3(r * cos(h), r * sin(h), z);
}

float gnoise(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    vec3 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    float n000 = dot(grad3(i), f);
    float n100 = dot(grad3(i + vec3(1, 0, 0)), f - vec3(1, 0, 0));
    float n010 = dot(grad3(i + vec3(0, 1, 0)), f - vec3(0, 1, 0));
    float n110 = dot(grad3(i + vec3(1, 1, 0)), f - vec3(1, 1, 0));
    float n001 = dot(grad3(i + vec3(0, 0, 1)), f - vec3(0, 0, 1));
    float n101 = dot(grad3(i + vec3(1, 0, 1)), f - vec3(1, 0, 1));
    float n011 = dot(grad3(i + vec3(0, 1, 1)), f - vec3(0, 1, 1));
    float n111 = dot(grad3(i + vec3(1, 1, 1)), f - vec3(1, 1, 1));
    return mix(mix(mix(n000, n100, u.x), mix(n010, n110, u.x), u.y), mix(mix(n001, n101, u.x), mix(n011, n111, u.x), u.y), u.z);
}

float fbm(vec3 p, int oct) {
    float s = 0.0;
    float a = 0.5;
    float norm = 0.0;
    for (int i = 0; i < oct; i++) {
        s += a * gnoise(p);
        norm += a;
        a *= 0.5;
        p = p * 2.03 + vec3(1.7, 9.2, 3.1);
    }
    return s / norm;
}

float billow(vec3 p, int oct) {
    float s = 0.0;
    float a = 0.5;
    float norm = 0.0;
    for (int i = 0; i < oct; i++) {
        s += a * (1.0 - abs(gnoise(p)) * 2.0);
        norm += a;
        a *= 0.5;
        p = p * 2.07 + vec3(5.3, 1.9, 7.7);
    }
    return s / norm;
}

void main() {
    vec3 d = normalize(faceDir(uFace, vUV));
    if (uMode == 0) {
        // (each channel spread to about 0.5 +- 0.17: measured means and spreads of these sums)
        float r = fbm(d * 2.2, 6) * 1.6 + 0.5;
        float g = (billow(d * 4.5 + 3.0, 6) - 0.69) * 1.3 + 0.5;
        float b = fbm(d * 11.0 + 7.0, 5) * 1.5 + 0.5;
        float a = (billow(d * 23.0 + 11.0, 4) - 0.686) * 1.25 + 0.5;
        frag = clamp(vec4(r, g, b, a), 0.0, 1.0);
        return;
    }
    // The galaxy's disc as a band of faint stars, brighter toward the core, crossed by dark dust lanes
    float lat = dot(d, uPlane);
    float band = exp(-abs(lat) * 9.0) + 0.35 * exp(-abs(lat) * 3.0);
    float core = pow(max(dot(d, uCore), 0.0), 3.0);
    float n1 = fbm(d * 5.0 + uSeed, 6);
    float n2 = fbm(d * 13.0 + uSeed * 1.7, 5);
    float dust = smoothstep(0.0, 0.35, fbm(d * 7.0 - uSeed, 5) + 0.05 - abs(lat) * 1.5);
    vec3 milky = mix(vec3(0.75, 0.78, 0.95), vec3(1.0, 0.85, 0.65), core) * band * (0.55 + 0.9 * core) * (0.6 + 0.6 * n1 + 0.3 * n2);
    milky *= 1.0 - 0.75 * dust;
    // Clouds of glowing gas in this system's colours
    float m1 = fbm(d * 1.6 + uSeed * 0.3, 6);
    float m2 = fbm(d * 3.1 - uSeed * 0.2, 6);
    float neb = smoothstep(-0.05, 0.45, m1 + 0.25 * m2) * uNeb;
    vec3 nebCol = mix(uColA, uColB, smoothstep(-0.3, 0.4, m2)) * neb * (0.45 + 0.9 * max(fbm(d * 8.0 + uSeed, 5), 0.0));
    nebCol += uColC * pow(smoothstep(0.25, 0.7, m1 + 0.3 * m2), 2.0) * uNeb * 0.6;
    vec3 c = milky * 0.12 + nebCol * 0.22 + vec3(0.004, 0.005, 0.009);
    frag = vec4(sqrt(clamp(c, 0.0, 1.0)), 1.0);
}
