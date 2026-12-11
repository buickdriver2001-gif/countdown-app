// Shared by every shader. Colours are linear light; the scene buffer holds them times uEnc
// (1 on phones that can draw to half-float buffers, 1/4 on those that can't, to fit 10-bit colour).
uniform float uEnc;
const float PI = 3.14159265;

vec4 outColor(vec3 c, float a) { return vec4(max(c, vec3(0.0)) * uEnc, a); }

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float hash13(vec3 p3) {
    p3 = fract(p3 * 0.1031);
    p3 += dot(p3, p3.zyx + 31.32);
    return fract((p3.x + p3.y) * p3.z);
}

float luma(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }
