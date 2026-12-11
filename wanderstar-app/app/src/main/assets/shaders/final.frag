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
uniform float uLightning;   // a lightning flash (fades)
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
        // The pulse drive: colours torn apart at the edges, everything streaming out from the middle
        vec2 off = (uv - 0.5) * uPulse * 0.02;
        c = vec3(texture(uScene, uv - off).r, texture(uScene, uv).g, texture(uScene, uv + off).b);
        vec3 blur = vec3(0.0);
        for (int i = 1; i <= 7; i++) blur += texture(uScene, mix(uv, vec2(0.5), float(i) * 0.016 * uPulse)).rgb;
        float edge = smoothstep(0.08, 0.5, length(uv - 0.5));
        c = mix(c, blur / 7.0, uPulse * 0.75 * edge);
    } else if (uAA > 0.5) {
        c = smoothEdges(uv);
    } else {
        c = texture(uScene, uv).rgb;
    }
    c *= uDec;
    c += texture(uBloom, uv).rgb * uDec * uBloomAmt;
    c *= uExposure;
    c += vec3(0.75, 0.8, 1.0) * uLightning * 0.3;
    if (uPulse > 0.001) {
        // Streaks of light racing past, out from the middle
        vec2 q = (uv - 0.5) * vec2(uRes.x / uRes.y, 1.0);
        float r = length(q);
        float ang = atan(q.y, q.x);
        float lane = floor(ang * 70.0);
        float h = hash12(vec2(lane, 3.7));
        float run = fract(r * (0.6 + h) * 1.6 - uTime * (2.0 + 3.0 * h));
        float streak = step(0.82, h) * smoothstep(0.0, 0.15, run) * (1.0 - smoothstep(0.15, 0.6, run)) * smoothstep(0.12, 0.55, r);
        c += vec3(0.6, 0.8, 1.0) * streak * uPulse * 1.2;
        // and the edges closing in like a tunnel
        c *= 1.0 - uPulse * 0.45 * smoothstep(0.35, 0.95, r);
    }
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
