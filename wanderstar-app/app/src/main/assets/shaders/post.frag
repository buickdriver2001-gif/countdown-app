#include common
// The steps after the scene: keep only what's bright, shrink it, grow it back blurred (the glow), then combine
in vec2 vUV;
uniform sampler2D uTex;
uniform vec2 uTexel;        // one texel of uTex
uniform int uStep;          // 0 bright pass + shrink, 1 shrink, 2 grow
uniform float uThreshold;
uniform float uDec;         // undoes uEnc
out vec4 frag;

vec3 down13(vec2 uv) {
    vec2 t = uTexel;
    vec3 a = texture(uTex, uv + t * vec2(-2.0, -2.0)).rgb;
    vec3 b = texture(uTex, uv + t * vec2(0.0, -2.0)).rgb;
    vec3 c = texture(uTex, uv + t * vec2(2.0, -2.0)).rgb;
    vec3 d = texture(uTex, uv + t * vec2(-2.0, 0.0)).rgb;
    vec3 e = texture(uTex, uv).rgb;
    vec3 f = texture(uTex, uv + t * vec2(2.0, 0.0)).rgb;
    vec3 g = texture(uTex, uv + t * vec2(-2.0, 2.0)).rgb;
    vec3 h = texture(uTex, uv + t * vec2(0.0, 2.0)).rgb;
    vec3 i = texture(uTex, uv + t * vec2(2.0, 2.0)).rgb;
    vec3 j = texture(uTex, uv + t * vec2(-1.0, -1.0)).rgb;
    vec3 k = texture(uTex, uv + t * vec2(1.0, -1.0)).rgb;
    vec3 l = texture(uTex, uv + t * vec2(-1.0, 1.0)).rgb;
    vec3 m = texture(uTex, uv + t * vec2(1.0, 1.0)).rgb;
    return e * 0.125 + (a + c + g + i) * 0.03125 + (b + d + f + h) * 0.0625 + (j + k + l + m) * 0.125;
}

void main() {
    if (uStep == 0) {
        vec3 c = down13(vUV) * uDec;
        float l = max(c.r, max(c.g, c.b));
        float k = max(l - uThreshold, 0.0) / max(l, 1e-4);
        // (keep the glow of the very brightest points from blowing up into blocks)
        c *= k;
        c = c / (1.0 + luma(c) * 0.08);
        frag = vec4(c * uEnc, 1.0);
    } else if (uStep == 1) {
        frag = vec4(down13(vUV), 1.0);
    } else {
        vec2 t = uTexel;
        vec3 s = texture(uTex, vUV + t * vec2(-1.0, -1.0)).rgb + texture(uTex, vUV + t * vec2(1.0, -1.0)).rgb
               + texture(uTex, vUV + t * vec2(-1.0, 1.0)).rgb + texture(uTex, vUV + t * vec2(1.0, 1.0)).rgb;
        s += 2.0 * (texture(uTex, vUV + t * vec2(0.0, -1.0)).rgb + texture(uTex, vUV + t * vec2(0.0, 1.0)).rgb
               + texture(uTex, vUV + t * vec2(-1.0, 0.0)).rgb + texture(uTex, vUV + t * vec2(1.0, 0.0)).rgb);
        s += 4.0 * texture(uTex, vUV).rgb;
        // (added onto the larger level's own picture by blending)
        frag = vec4(s / 16.0, 1.0);
    }
}
