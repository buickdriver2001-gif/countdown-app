#include common
// A gas giant: bands of cloud running round it, stirred into swirls and storms, lit by the star, with a hazy rim
in vec3 vCam;
in vec3 vDir;
uniform vec3 uColA;
uniform vec3 uColB;
uniform vec3 uSunDir;        // toward the star (from the giant)
uniform vec3 uSunCol;
uniform float uSeed;
uniform float uTime;
uniform samplerCube uNoiseCube;
out vec4 frag;

void main() {
    vec3 n = normalize(vDir);
    vec3 V = -normalize(vCam);
    // Bands by latitude, pushed about by noise so their edges swirl
    vec4 w = texture(uNoiseCube, n * vec3(1.0, 3.0, 1.0) + vec3(uSeed, 0.0, uTime * 0.0004));
    vec4 w2 = texture(uNoiseCube, n.zyx * vec3(2.0, 6.0, 2.0) + vec3(0.0, uSeed, 0.0));
    float lat = n.y + (w.r - 0.5) * 0.22 + (w2.g - 0.5) * 0.1;
    float f = 9.0 + mod(uSeed, 6.0);
    float bands = sin(lat * f + w.b * 3.0) * 0.5 + 0.5;
    float bands2 = sin(lat * f * 2.7 + w2.r * 5.0) * 0.5 + 0.5;
    float fine = sin(lat * 61.0 + w2.b * 6.0) * 0.5 + 0.5;
    float m = clamp(bands * 0.55 + bands2 * 0.25 + fine * 0.1 + (w.g - 0.5) * 0.35, 0.0, 1.0);
    vec3 albedo = mix(uColA, uColB, m) * (0.9 + 0.2 * w2.a);
    // A great storm somewhere in the south
    vec3 sp = normalize(vec3(0.6, -0.35, 0.7));
    float storm = smoothstep(0.985, 0.996, dot(n, sp) + (w2.b - 0.5) * 0.01);
    albedo = mix(albedo, uColB * vec3(1.3, 0.75, 0.6), storm * 0.8);
    float ndl = dot(n, uSunDir);
    float lit = smoothstep(-0.08, 0.35, ndl) * (0.4 + 0.6 * max(ndl, 0.0));
    vec3 col = albedo * uSunCol * lit * 0.33 * (0.7 + 0.3 * max(dot(n, V), 0.0));
    // The haze at its edge, glowing where the light comes through
    float rim = pow(1.0 - max(dot(n, V), 0.0), 3.0);
    col += mix(uColA, vec3(0.6, 0.75, 1.0), 0.5) * uSunCol * rim * smoothstep(-0.3, 0.4, ndl) * 0.12;
    frag = outColor(col, 1.0);
}
