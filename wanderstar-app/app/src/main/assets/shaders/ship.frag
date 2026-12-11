#include common
#include shadow
in vec3 vCam;
in vec3 vNrm;
in vec3 vObj;
in vec3 vCol;
in vec3 vMat;
in vec2 vUv;
uniform sampler2D uTex;     // a made model's painted texture (when uUseTex is 1)
uniform float uUseTex;
uniform vec3 uSunDir;
uniform vec3 uSunCol;       // sunlight reaching the ship
uniform vec3 uAmb;          // sky light from above
uniform vec3 uGnd;          // light bounced up from the ground
uniform vec3 uUp;
uniform float uInAir;       // 0 in space .. 1 low in a planet's air
uniform float uEngine;
uniform float uSteady;      // 1 or more: glowing parts are steady lamps and windows (a station), this bright; not engines or blinking lights
uniform vec4 uPaint;        // a repaint, by a (0: as painted): the colour becomes its brightness times rgb
uniform float uFlash;       // glowing hot all over (just hit)
uniform float uTime;
uniform samplerCube uEnv;   // the system's sky, for reflections in space
out vec4 frag;

float ggx(float ndh, float a) {
    float a2 = a * a;
    float d = ndh * ndh * (a2 - 1.0) + 1.0;
    return a2 / (PI * d * d);
}
float smithG(float ndv, float ndl, float r) {
    float k = (r + 1.0) * (r + 1.0) / 8.0;
    return ndv / (ndv * (1.0 - k) + k) * ndl / (ndl * (1.0 - k) + k);
}

void main() {
    vec3 n = normalize(vNrm);
    vec3 V = -normalize(vCam);
    if (dot(n, V) < 0.0) n = -n;
    // (a made model: its painted texture, tinted by the vertex colour)
    vec3 albedo = vCol * mix(vec3(1.0), pow(texture(uTex, vUv).rgb, vec3(2.2)), uUseTex);
    // (repainted: its light and shade kept, in the new colour)
    if (uPaint.a > 0.0) albedo = mix(albedo, dot(albedo, vec3(0.3, 0.59, 0.11)) * uPaint.rgb, uPaint.a);
    float metal = vMat.x;
    float rough = vMat.y;
    float glow = vMat.z;

    // Panel lines and fasteners pressed into the paint
    float panelZ = abs(fract(vObj.z * 0.82 + 0.5) - 0.5);
    float panelX = abs(fract(vObj.x * 0.9 + 0.5) - 0.5);
    float lines = (1.0 - smoothstep(0.0, 0.012, panelZ)) + (1.0 - smoothstep(0.0, 0.01, panelX)) * step(1.2, abs(vObj.x));
    lines = clamp(lines, 0.0, 1.0) * step(glow, 0.01) * (1.0 - step(0.9, metal) * 0.6) * step(-0.5, glow) * (1.0 - uUseTex);   // (none on living or rocky things: glow < 0)
    albedo *= 1.0 - 0.45 * lines;
    rough = mix(rough, 0.7, lines);
    // A little wear and grime
    float wear = hash13(floor(vObj * 7.0));
    albedo *= 0.94 + 0.08 * wear;

    vec3 L = uSunDir;
    vec3 H = normalize(L + V);
    float ndl = max(dot(n, L), 0.0);
    float ndv = max(dot(n, V), 1e-3);
    float ndh = max(dot(n, H), 0.0);
    vec3 F0 = mix(vec3(0.04), albedo, metal);
    float a = max(rough * rough, 0.02);
    vec3 F = F0 + (1.0 - F0) * pow(1.0 - max(dot(H, V), 0.0), 5.0);
    vec3 spec = F * ggx(ndh, a) * smithG(ndv, ndl, rough) / max(4.0 * ndv * ndl, 1e-3);
    vec3 diff = albedo * (1.0 - metal) / PI * (1.0 - F);
    vec3 col = (diff * PI + spec * PI) * uSunCol * ndl * sunShadow(vCam, n);

    // Light from all round: sky above, ground below, and the stars' sky mirrored in the metal
    float up = dot(n, uUp) * 0.5 + 0.5;
    vec3 ambient = mix(uGnd, uAmb, up);
    vec3 R = reflect(-V, n);
    vec3 env = textureLod(uEnv, R, rough * 6.0).rgb;
    env = env * env * 0.9;
    float rUp = dot(R, uUp);
    vec3 skyEnv = mix(uGnd * 0.8, uAmb * 0.9, smoothstep(-0.15, 0.25, rUp));
    // (the real sky and clouds, where there's a map of them; the ground below the horizon)
    if (uEnvAirOn > 0.5) skyEnv = mix(uGnd * 0.8, airSky(R, rough * 5.0), smoothstep(-0.12, 0.06, rUp));
    env = mix(env, skyEnv, uInAir);
    vec3 Fr = F0 + (max(vec3(1.0 - rough), F0) - F0) * pow(1.0 - ndv, 5.0);
    col += albedo * (1.0 - metal) * ambient + env * Fr * (1.0 - rough * 0.5);

    // Glowing parts: the engines' cores (brighter at full thrust) and the blinking wing lights
    if (glow > 0.0) {
        float blink = step(0.85, fract(uTime * 0.8 + (vObj.x > 0.0 ? 0.0 : 0.5)));
        float engine = step(4.0, -vObj.z);
        float k = uSteady > 0.5 ? uSteady : (engine > 0.5 ? (1.5 + 7.0 * uEngine) : (0.6 + 5.0 * blink));
        col = mix(col, vCol * k * glow * 4.0, min(glow, 1.0));
    }
    col += vec3(1.0, 0.42, 0.18) * uFlash * 1.5;
    frag = outColor(col, 1.0);
}
