#include common
in vec3 vRing;
uniform float uTime;
uniform float uBright;
uniform float uLensed;      // 1: the bent-over image (fainter, thinner)
uniform vec3 uView;         // the camera's direction across the disc's plane (x, z)
uniform float uRift;        // 1: the Rift (violet and blue-white gas instead of gold and red)
out vec4 frag;

float vn2(vec2 p) {
    vec2 i = floor(p); vec2 f = fract(p); f = f * f * (3.0 - 2.0 * f);
    float a = hash12(i), b = hash12(i + vec2(1.0, 0.0)), c = hash12(i + vec2(0.0, 1.0)), d = hash12(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

void main() {
    float t = vRing.z;
    float ang = atan(vRing.y, vRing.x);
    // Gas spiralling in: streaks that turn faster near the middle
    float spin = uTime * (0.9 / (0.25 + t)) * 0.12;
    // (wrapped round the ring so there's no seam; drawn out into arcs along the flow)
    float a = (ang + spin) / 6.2832;
    vec2 q = vec2(a * 14.0, t * 4.5 + a * 2.0);
    float gas = vn2(q) * 0.5 + vn2(q * vec2(2.3, 3.1) + 3.1) * 0.3 + vn2(q * vec2(5.1, 7.0) - 1.7) * 0.2;
    gas = smoothstep(0.1, 1.0, gas);
    // Hotter toward the middle: white-blue, then gold, then deep red at the rim
    vec3 hot = vec3(1.25, 1.2, 1.3); vec3 warm = vec3(1.2, 0.6, 0.16); vec3 cool = vec3(0.7, 0.1, 0.03);
    if (uRift > 0.5) { hot = vec3(1.0, 1.25, 1.45); warm = vec3(0.62, 0.32, 1.3); cool = vec3(0.28, 0.06, 0.62); }
    vec3 col = t < 0.35 ? mix(hot, warm, t / 0.35) : mix(warm, cool, (t - 0.35) / 0.65);
    float edge = smoothstep(0.0, 0.08, t) * (1.0 - smoothstep(0.55, 1.0, t));
    // The side swinging toward you shines brighter
    vec2 tangent = vec2(-vRing.y, vRing.x);
    float doppler = 1.0 + 0.7 * dot(tangent, normalize(uView.xy + vec2(1e-4)));
    float k = uBright * edge * (0.45 + 0.9 * gas) * doppler * (6.0 - 4.2 * t) * (uLensed > 0.5 ? 0.7 : 1.0);
    frag = outColor(col * k, 1.0);
}
