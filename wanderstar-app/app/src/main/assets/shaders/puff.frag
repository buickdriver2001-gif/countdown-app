#include common
// Explosions' soft sprites, drawn back to front with premultiplied alpha: fire and glows add light (alpha 0),
// smoke covers what's behind it.
in vec4 vCol;
in vec2 vUV;
in vec3 vMisc;
out vec4 frag;

float vnoise(vec2 p) {
    vec2 i = floor(p); vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash12(i), b = hash12(i + vec2(1.0, 0.0)), c = hash12(i + vec2(0.0, 1.0)), d = hash12(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}
float fbm(vec2 p) {
    float s = 0.0, a = 0.5;
    for (int i = 0; i < 4; i++) { s += a * vnoise(p); p = p * 2.03 + vec2(17.1, 9.3); a *= 0.5; }
    return s;
}

void main() {
    float seed = vMisc.x, age = vMisc.y, kind = vMisc.z;
    float r = length(vUV);
    if (r > 1.0) discard;
    // (each puff turned its own way, churning as it ages)
    float ang = seed * 6.2832 + age * 1.3;
    float ca = cos(ang), sa = sin(ang);
    vec2 q = vec2(ca * vUV.x - sa * vUV.y, sa * vUV.x + ca * vUV.y);
    if (kind < 0.5) {
        // Fire: a ragged, boiling ball, white-hot at the heart, cooling through orange to dull red as it ages
        float n = fbm(q * 2.3 + seed * 13.0 + vec2(0.0, age * 1.8));
        float edge = r + (n - 0.5) * 0.85;
        float d = 1.0 - smoothstep(0.3, 0.95, edge);
        float heat = clamp(d * 1.25 - age * 0.95 + (n - 0.5) * 0.5, 0.0, 1.0);
        vec3 c = mix(vec3(0.45, 0.04, 0.0), vec3(1.0, 0.42, 0.07), smoothstep(0.0, 0.45, heat));
        c = mix(c, vec3(1.0, 0.88, 0.62), smoothstep(0.55, 1.0, heat));
        float k = d * vCol.a * (0.25 + 1.0 * heat);
        frag = outColor(c * vCol.rgb * k, 0.0);
    } else if (kind < 1.5) {
        // Smoke: billowing, thinner at the edges and as it spreads
        float n = fbm(q * 1.9 + seed * 7.0 + vec2(age * 0.7, 0.0));
        float a = (1.0 - smoothstep(0.25, 1.0, r + (n - 0.5) * 0.9)) * vCol.a;
        vec3 c = vCol.rgb * (0.55 + 0.75 * n);
        frag = outColor(c * a, a);
    } else if (kind < 2.5) {
        // A shock ring: a thin bright band, broken up
        float n = fbm(vec2(atan(vUV.y, vUV.x) * 3.0, seed * 5.0) + age);
        float band = 1.0 - smoothstep(0.0, 0.035 + 0.045 * age, abs(r - 0.9));
        frag = outColor(vCol.rgb * band * vCol.a * (0.5 + n), 0.0);
    } else if (kind < 3.5) {
        // A glow: a hot core with a soft halo
        float g = exp(-r * r * 7.0) + 0.35 * exp(-r * 3.2);
        g *= 1.0 - smoothstep(0.75, 1.0, r);
        frag = outColor(vCol.rgb * g * vCol.a, 0.0);
    } else {
        // Looking down an engine: white plasma in the middle, blue around it, a bright ring
        // where that light catches the inner flaps, and only a faint bloom past the metal.
        float n = vnoise(q * 5.5 + vec2(seed * 8.0, age));
        float flick = 0.93 + 0.07 * n;
        float core = exp(-r * r * 16.0);
        float body = exp(-r * r * 2.5);
        float lip = exp(-((r - 0.56) * 10.0) * ((r - 0.56) * 10.0));
        float bloom = exp(-r * 1.2) * (1.0 - smoothstep(0.62, 1.0, r));
        vec3 tint = max(vCol.rgb, vec3(0.22, 0.5, 1.0));
        vec3 col = mix(tint, vec3(0.62, 0.86, 1.0), clamp(body, 0.0, 1.0));
        col = mix(col, vec3(1.0), core);
        col += vec3(0.5, 0.82, 1.0) * lip;
        float k = (body * 0.85 + core * 1.8 + lip * 1.2 + bloom * 0.16) * flick;
        k *= 1.0 - smoothstep(0.9, 1.0, r);
        frag = outColor(col * k * vCol.a, 0.0);
    }
}
