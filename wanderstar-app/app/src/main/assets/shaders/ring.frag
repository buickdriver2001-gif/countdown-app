#include common
in vec3 vCam;
in vec3 vLocal;
uniform float uIn;
uniform float uOut;
uniform float uPR;          // the planet's radius (for its shadow on the rings)
uniform vec3 uSunDir;
uniform vec3 uSunCol;
uniform vec3 uRingCol;
uniform float uSeed;
out vec4 frag;

float band(float x) {
    float i = floor(x);
    float f = fract(x);
    return mix(hash12(vec2(i, uSeed)), hash12(vec2(i + 1.0, uSeed)), f * f * (3.0 - 2.0 * f));
}

void main() {
    float r = length(vLocal);
    float u = (r - uIn) / (uOut - uIn);
    if (u < 0.0 || u > 1.0) discard;
    // Bands of every width, from wide belts to fine ringlets, with clear gaps between some. Bands finer than a pixel
    // fade to their average (far off, they'd only shimmer and crawl)
    float px = fwidth(u);
    float k37 = 1.0 - smoothstep(0.25, 0.8, px * 37.0);
    float k150 = 1.0 - smoothstep(0.25, 0.8, px * 150.0);
    float b = band(u * 9.0) * 0.45 + mix(0.5, band(u * 37.0 + 3.0), k37) * 0.33 + mix(0.5, band(u * 150.0 + 7.0), k150) * 0.22;
    b = smoothstep(0.28, 0.78, b);
    b *= smoothstep(0.0, 0.05, u) * (1.0 - smoothstep(0.88, 1.0, u));
    float a = clamp(b * 0.22, 0.0, 0.28);
    // The sheet is only the dust between meteorites: broken into specks, not a solid picture
    float ang = atan(vLocal.z, vLocal.x);
    float speck = hash12(vec2(floor(ang * 110.0) + uSeed, floor(u * 28.0)));
    if (speck < 0.72) discard;
    a *= 0.65 + 0.35 * speck;
    if (a < 0.01) discard;
    // In the planet's shadow?
    vec3 p = vLocal;
    float tb = dot(p, uSunDir);
    float shadow = 1.0;
    if (tb < 0.0) {
        float d2 = dot(p, p) - tb * tb;
        shadow = smoothstep(uPR * uPR * 0.97, uPR * uPR * 1.03, d2);
    }
    vec3 V = -normalize(vCam);
    float fwd = pow(max(dot(-V, uSunDir), 0.0), 6.0);
    vec3 c = uRingCol * uSunCol * shadow * (0.3 + 0.5 * fwd) * (0.75 + 0.25 * b);
    frag = outColor(c * a, a);
}
