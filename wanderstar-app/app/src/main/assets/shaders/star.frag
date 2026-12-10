#include common
// A star's surface: blazing, darker toward its edge, churning with cells of rising gas, a few dark spots
in vec3 vCam;
in vec3 vDir;
uniform vec3 uColor;
uniform float uTime;
uniform float uHole;        // 1: a black hole's horizon (pure black)
out vec4 frag;

float vn(vec3 p) {
    vec3 i = floor(p); vec3 f = fract(p); f = f * f * (3.0 - 2.0 * f);
    float a = hash13(i), b = hash13(i + vec3(1.0, 0.0, 0.0)), c = hash13(i + vec3(0.0, 1.0, 0.0)), d = hash13(i + vec3(1.0, 1.0, 0.0));
    float e = hash13(i + vec3(0.0, 0.0, 1.0)), g = hash13(i + vec3(1.0, 0.0, 1.0)), h = hash13(i + vec3(0.0, 1.0, 1.0)), k = hash13(i + vec3(1.0, 1.0, 1.0));
    return mix(mix(mix(a, b, f.x), mix(c, d, f.x), f.y), mix(mix(e, g, f.x), mix(h, k, f.x), f.y), f.z);
}

void main() {
    if (uHole > 0.5) { frag = vec4(0.0, 0.0, 0.0, 1.0); return; }
    vec3 n = normalize(vDir);
    vec3 v = normalize(-vCam);
    float mu = max(dot(n, v), 0.0);
    float limb = 0.3 + 0.7 * pow(mu, 0.45);
    float t = uTime * 0.03;
    vec3 p = n * 22.0;
    float gran = vn(p + vec3(t, -t, t * 0.7)) * 0.5 + vn(p * 2.2 - vec3(t * 1.3)) * 0.3 + vn(p * 5.0 + vec3(0.0, t * 2.0, 0.0)) * 0.2;
    float spots = smoothstep(0.8, 0.86, vn(n * 4.5 + vec3(uTime * 0.002)));
    float k = limb * (0.65 + 0.7 * gran) * (1.0 - 0.45 * spots);
    // Deeper, redder toward the edge; white-hot in the middle of the disc
    vec3 base = uColor * uColor;
    vec3 c = mix(base * vec3(1.0, 0.5, 0.2), base, pow(mu, 0.6)) * k * 9.0 + vec3(1.0, 0.96, 0.88) * pow(mu, 3.0) * 2.5;
    frag = outColor(c, 1.0);
}
