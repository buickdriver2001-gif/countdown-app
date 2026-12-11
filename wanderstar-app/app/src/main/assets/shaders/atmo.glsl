// A planet's air: sunlight scattered by the air itself (blue skies, red sunsets) and by haze (the glow round
// the sun), worked out along each line of sight. Positions here are relative to the planet's centre.
uniform vec3 uPlanetC;      // the planet's centre, relative to the camera
uniform float uR;           // base radius of the planet
uniform float uRa;          // radius of the top of the air
uniform vec3 uBetaR;        // air scattering per metre at the ground
uniform float uBetaM;       // haze scattering per metre at the ground
uniform float uHR;          // how fast the air thins with height
uniform float uHM;          // how fast the haze thins with height
uniform float uMieG;        // how strongly haze scatters forward
uniform vec3 uSunDir;       // toward the sun
uniform float uFog;         // weather: fog density (per metre; 0 none)
uniform vec3 uFogCol;       // and its colour
uniform vec3 uSunCol;       // sunlight before the air
uniform sampler2D uTrans;   // how much sunlight gets through the air: x = sun height (cos), y = height up the air
uniform float uAir;         // 1 with air, 0 without
const float GAIN = 4.5;     // brightening of scattered light (Air.GAIN on the processor)
const float GAIN_M = 1.6;   // and of the haze's (Air.GAIN_M)

vec2 sphereHit(vec3 o, vec3 d, float r) {
    float b = dot(o, d);
    float c = dot(o, o) - r * r;
    float disc = b * b - c;
    if (disc < 0.0) return vec2(1e20, -1e20);
    float s = sqrt(disc);
    return vec2(-b - s, -b + s);
}

// Sunlight reaching point p (each colour 0..1), shaded by the planet itself on the night side.
vec3 sunTrans(vec3 p) {
    float r = length(p);
    float h = clamp((r - uR) / (uRa - uR), 0.0, 1.0);
    float mu = dot(p / r, uSunDir);
    // (the table holds mu = -1 and 1, and the ground and the top, at its first and last texel centres)
    vec2 uv = vec2(mu * 0.5 + 0.5, h) * vec2(63.0 / 64.0, 31.0 / 32.0) + vec2(0.5 / 64.0, 0.5 / 32.0);
    return texture(uTrans, uv).rgb;
}

float phaseR(float mu) { return 3.0 / (16.0 * PI) * (1.0 + mu * mu); }
float phaseM(float mu, float g) {
    float g2 = g * g;
    return 3.0 / (8.0 * PI) * ((1.0 - g2) * (1.0 + mu * mu)) / ((2.0 + g2) * pow(max(1.0 + g2 - 2.0 * g * mu, 1e-4), 1.5));
}

// Light scattered toward the camera from the stretch t0..t1 of the ray from o along d, and (in trans) how much
// of what lies behind still shows through.
vec3 scatter(vec3 o, vec3 d, float t0, float t1, int steps, out vec3 trans) {
    float ds = (t1 - t0) / float(steps);
    vec3 sumR = vec3(0.0);
    vec3 sumM = vec3(0.0);
    float odR = 0.0;
    float odM = 0.0;
    for (int i = 0; i < steps; i++) {
        vec3 p = o + d * (t0 + (float(i) + 0.5) * ds);
        float h = max(length(p) - uR, 0.0);
        float dr = exp(-h / uHR) * ds;
        float dm = exp(-h / uHM) * ds;
        odR += dr * 0.5;
        odM += dm * 0.5;
        vec3 tv = exp(-(uBetaR * odR + uBetaM * 1.1 * odM));
        vec3 ts = sunTrans(p);
        sumR += dr * tv * ts;
        sumM += dm * tv * ts;
        odR += dr * 0.5;
        odM += dm * 0.5;
    }
    trans = exp(-(uBetaR * odR + uBetaM * 1.1 * odM));
    float mu = dot(d, uSunDir);
    // (brightened: these worlds' air is kept thin so the ground stays clear, yet their skies should be as bright as
    // a thick sky's; and a little extra for light scattered more than once)
    return uSunCol * (sumR * uBetaR * phaseR(mu) * 1.25 * GAIN + sumM * uBetaM * phaseM(mu, uMieG) * GAIN_M);
}

// What the air does to a surface colour seen at camera-relative position cam (dist away).
vec3 aerial(vec3 col, vec3 cam, float dist, int steps) {
    if (uAir < 0.5) return col;
    vec3 o = -uPlanetC;
    vec3 d = cam / dist;
    vec2 ta = sphereHit(o, d, uRa);
    float t0 = max(ta.x, 0.0);
    if (t0 >= dist) return col;
    vec3 trans;
    vec3 ins = scatter(o, d, t0, dist, steps, trans);
    vec3 c = col * trans + ins;
    if (uFog > 0.0) c = mix(c, uFogCol, 1.0 - exp(-dist * uFog));
    return c;
}
