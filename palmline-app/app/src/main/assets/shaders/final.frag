#include common
// The scene to the screen: the glow of bright things added, film-like tone curve, a warm grade, smoothed edges, vignette
in vec2 vUV;
uniform sampler2D uScene;
uniform sampler2D uBloom;
uniform float uDec;
uniform float uExposure;
uniform vec2 uRes;
uniform vec2 uSceneTexel;
uniform float uTime;
out vec4 frag;

vec3 aces(vec3 x) {
    const mat3 m1 = mat3(0.59719, 0.07600, 0.02840, 0.35458, 0.90834, 0.13383, 0.04823, 0.01566, 0.83777);
    const mat3 m2 = mat3(1.60475, -0.10208, -0.00327, -0.53108, 1.10813, -0.07276, -0.07367, -0.00605, 1.07602);
    vec3 v = m1 * x;
    vec3 a = v * (v + 0.0245786) - 0.000090537;
    vec3 b = v * (0.983729 * v + 0.4329510) + 0.238081;
    return clamp(m2 * (a / b), 0.0, 1.0);
}

float seen(vec3 c) { float l = luma(c) * uDec * uExposure; return l / (1.0 + l); }

vec3 smoothEdges(vec2 uv) {
    vec2 t = uSceneTexel;
    vec3 cM = texture(uScene, uv).rgb;
    float lM = seen(cM);
    float lNW = seen(texture(uScene, uv + vec2(-1.0, -1.0) * t).rgb);
    float lNE = seen(texture(uScene, uv + vec2(1.0, -1.0) * t).rgb);
    float lSW = seen(texture(uScene, uv + vec2(-1.0, 1.0) * t).rgb);
    float lSE = seen(texture(uScene, uv + vec2(1.0, 1.0) * t).rgb);
    float lMin = min(lM, min(min(lNW, lNE), min(lSW, lSE)));
    float lMax = max(lM, max(max(lNW, lNE), max(lSW, lSE)));
    if (lMax - lMin < max(0.03, lMax * 0.125)) return cM;
    vec2 dir = vec2(-((lNW + lNE) - (lSW + lSE)), (lNW + lSW) - (lNE + lSE));
    float reduce = max((lNW + lNE + lSW + lSE) * 0.03125, 1.0 / 128.0);
    float k = 1.0 / (min(abs(dir.x), abs(dir.y)) + reduce);
    dir = clamp(dir * k, vec2(-8.0), vec2(8.0)) * t;
    vec3 a = 0.5 * (texture(uScene, uv - dir * (1.0 / 6.0)).rgb + texture(uScene, uv + dir * (1.0 / 6.0)).rgb);
    vec3 b = a * 0.5 + 0.25 * (texture(uScene, uv - dir * 0.5).rgb + texture(uScene, uv + dir * 0.5).rgb);
    float lB = seen(b);
    return (lB < lMin || lB > lMax) ? a : b;
}

void main() {
    vec3 c = smoothEdges(vUV) * uDec;
    c += texture(uBloom, vUV).rgb * uDec * 0.14;
    c *= uExposure;
    c = aces(c);
    // A warm, slightly lifted grade (late afternoon by the sea)
    c = pow(c, vec3(1.0 / 2.2));
    c = mix(c, c * vec3(1.05, 0.98, 0.92) + vec3(0.012, 0.0, 0.02), 0.6);
    vec2 q = vUV - 0.5;
    c *= 1.0 - dot(q, q) * 0.5;
    c += (hash12(vUV * uRes + fract(uTime) * 61.0) - 0.5) / 255.0;
    frag = vec4(c, 1.0);
}
