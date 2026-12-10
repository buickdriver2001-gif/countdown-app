#include common
// Turns the scene's light into the screen's colours, the way film does: bright light rolls off gently, the glow
// of bright things is added, the corners darken a touch, and a little noise stops colour bands
in vec2 vUV;
uniform sampler2D uScene;
uniform sampler2D uBloom;
uniform float uDec;
uniform float uExposure;
uniform float uBloomAmt;
uniform float uPulse;       // 0..1 during the pulse drive: colour fringes and a pull toward the middle
uniform float uFlash;       // white-out for a hyperspace jump
uniform float uTime;
uniform vec2 uRes;
uniform float uAA;          // smooth jagged edges (1) or not (0)
uniform vec2 uSceneTexel;   // one pixel of the scene picture
out vec4 frag;

vec3 aces(vec3 x) {
    // Stephen Hill's fit of the ACES film curve
    const mat3 m1 = mat3(0.59719, 0.07600, 0.02840, 0.35458, 0.90834, 0.13383, 0.04823, 0.01566, 0.83777);
    const mat3 m2 = mat3(1.60475, -0.10208, -0.00327, -0.53108, 1.10813, -0.07276, -0.07367, -0.00605, 1.07602);
    vec3 v = m1 * x;
    vec3 a = v * (v + 0.0245786) - 0.000090537;
    vec3 b = v * (0.983729 * v + 0.4329510) + 0.238081;
    return clamp(m2 * (a / b), 0.0, 1.0);
}

// Brightness as it will look on screen (roughly), for finding edges
float seen(vec3 c) { float l = luma(c) * uDec * uExposure; return l / (1.0 + l); }

// Fast approximate anti-aliasing: find where brightness changes sharply and blend along the edge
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
    vec2 uv = vUV;
    vec3 c;
    if (uPulse > 0.001) {
        vec2 off = (uv - 0.5) * uPulse * 0.012;
        c = vec3(texture(uScene, uv - off).r, texture(uScene, uv).g, texture(uScene, uv + off).b);
        vec3 blur = vec3(0.0);
        for (int i = 1; i <= 4; i++) blur += texture(uScene, mix(uv, vec2(0.5), float(i) * 0.012 * uPulse)).rgb;
        c = mix(c, blur * 0.25, uPulse * 0.5);
    } else if (uAA > 0.5) {
        c = smoothEdges(uv);
    } else {
        c = texture(uScene, uv).rgb;
    }
    c *= uDec;
    c += texture(uBloom, uv).rgb * uDec * uBloomAmt;
    c *= uExposure;
    c = aces(c);
    // Vignette
    vec2 q = uv - 0.5;
    c *= 1.0 - dot(q, q) * 0.55;
    c = pow(c, vec3(1.0 / 2.2));
    c = mix(c, vec3(1.0), uFlash);
    // Dither
    c += (hash12(uv * uRes + fract(uTime) * 61.0) - 0.5) / 255.0;
    frag = vec4(c, 1.0);
}
