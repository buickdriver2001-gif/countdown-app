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
uniform float uCruise;      // 0..1 crossing to another star: a coloured warp tunnel
uniform float uSuper;       // 0..1 in a super pulse: all of it, wilder
uniform vec2 uFocus;        // where on the screen you're travelling toward (the pulse rushes out from there)
uniform float uAhead;       // 1 with that point in view, fading to 0 as you look away from it (no rush the wrong way)
uniform float uFlash;       // white-out for a hyperspace jump
uniform float uCurtain;     // fade to black (going into or out of the station's hangar)
uniform float uDeath;       // dying: the colour drains away, the edges darken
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
        // The pulse drive: colours torn apart at the edges, everything streaming out from the point you're racing
        // toward (not the middle of the screen: look away and it eases off, rather than rushing the way you look)
        float pk = min(uPulse + uSuper * 0.8, 2.0) * uAhead;
        vec2 off = (uv - uFocus) * pk * (0.022 + 0.03 * uSuper);
        c = vec3(texture(uScene, uv - off).r, texture(uScene, uv).g, texture(uScene, uv + off).b);
        vec3 blur = vec3(0.0);
        for (int i = 1; i <= 7; i++) blur += texture(uScene, mix(uv, uFocus, float(i) * (0.016 + 0.012 * uSuper) * min(pk, 1.6))).rgb;
        float edge = smoothstep(0.08, 0.5, length(uv - uFocus));
        c = mix(c, blur / 7.0, min(0.9, pk * 0.75) * edge);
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
        // Streaks of light racing past, out from the point you're racing toward
        vec2 q = (uv - uFocus) * vec2(uRes.x / uRes.y, 1.0);
        float r = length(q);
        float ang = atan(q.y, q.x);
        float k = clamp(uPulse, 0.0, 1.0) * uAhead;
        // More, faster, longer streaks crossing to a star, wild in a super pulse, each its own colour
        float lane = floor(ang * (70.0 + 40.0 * uSuper));
        float h = hash12(vec2(lane, 3.7));
        float h2 = hash12(vec2(lane, 9.1));
        float run = fract(r * (0.6 + h) * 1.6 - uTime * (2.0 + 3.0 * h + 4.0 * uCruise + 8.0 * uSuper));
        float tail = 0.6 + 0.25 * uCruise + 0.3 * uSuper;
        float streak = step(0.82 - 0.15 * uCruise - 0.12 * uSuper, h) * smoothstep(0.0, 0.12, run) * (1.0 - smoothstep(0.12, tail, run)) * smoothstep(0.1, 0.5, r);
        // vivid colours: cyan, blue, violet, magenta, gold
        vec3 hue = mix(0.5 + 0.5 * cos(6.2831 * (h2 + vec3(0.0, 0.33, 0.67))), vec3(0.35, 0.5, 1.0), 0.2);
        vec3 sc = mix(vec3(0.75, 0.85, 1.0), hue * 1.6, 0.7 + 0.3 * max(uCruise, uSuper));
        float cru = uCruise * uAhead; float sup = uSuper * uAhead;
        c += sc * streak * k * (1.0 + 0.9 * cru + 1.2 * sup);
        // the edges closing in like a tunnel
        c *= 1.0 - k * 0.4 * smoothstep(0.35, 0.95, r);
        // ...lit by a swirling tunnel of colour, faster and brighter the faster you go
        float swirl = ang / 6.2831 + r * (1.5 + uSuper) - uTime * (0.25 + 0.5 * uCruise + 1.2 * uSuper);
        vec3 tun = mix(0.5 + 0.5 * cos(6.2831 * (swirl + vec3(0.0, 0.25, 0.55))), vec3(0.3, 0.45, 1.0), 0.35);
        float band = 0.5 + 0.5 * sin(ang * 6.0 + r * 18.0 - uTime * (3.0 + 9.0 * uSuper));
        c += tun * smoothstep(0.3, 1.0, r) * (0.12 * k + 0.25 * cru + 0.45 * sup) * (0.6 + 0.4 * band);
        // a bright core at the point you're racing toward
        c += vec3(0.7, 0.85, 1.0) * exp(-r * r * (60.0 - 25.0 * uSuper)) * (0.2 * k + 0.3 * cru + 0.45 * sup);
        // and in a super pulse, ripples of light rushing outward as space folds past
        c += vec3(0.65, 0.5, 1.0) * sup * smoothstep(0.15, 0.7, r) * pow(0.5 + 0.5 * sin(r * 30.0 - uTime * 14.0), 12.0) * 0.6;
    }
    c = aces(c);
    // Dying: drained of colour (a cold grey with a faint warmth left in the brights), the edges closing in
    float lum = dot(c, vec3(0.2126, 0.7152, 0.0722));
    c = mix(c, vec3(lum) * vec3(1.04, 0.98, 0.94), uDeath * 0.88);
    c = mix(c, c * c * (3.0 - 2.0 * c), uDeath * 0.35);
    // Vignette
    vec2 q = uv - 0.5;
    c *= 1.0 - dot(q, q) * (0.55 + 1.3 * uDeath);
    c = pow(c, vec3(1.0 / 2.2));
    c *= 1.0 - uCurtain;
    c = mix(c, vec3(1.0), uFlash);
    // Dither
    c += (hash12(uv * uRes + fract(uTime) * 61.0) - 0.5) / 255.0;
    frag = vec4(c, 1.0);
}
