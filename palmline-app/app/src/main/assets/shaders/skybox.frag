#include common
#include sky
// The sky behind everything: its colour, the sun's disc and soft streaks of cloud
in vec2 vUV;
uniform vec3 uCamR;         // the camera's right, up and forward, scaled to the view's width and height
uniform vec3 uCamU;
uniform vec3 uCamF;
uniform float uTime;
out vec4 frag;

float noise2(vec2 p) {
    vec2 i = floor(p); vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash12(i), hash12(i + vec2(1.0, 0.0)), f.x), mix(hash12(i + vec2(0.0, 1.0)), hash12(i + vec2(1.0, 1.0)), f.x), f.y);
}

void main() {
    vec3 d = normalize(uCamF + uCamR * (vUV.x * 2.0 - 1.0) + uCamU * (vUV.y * 2.0 - 1.0));
    vec3 col = skyColor(d);
    float s = dot(d, uSunDir);
    col += uSunCol * smoothstep(0.9993, 0.9997, s) * 2.0;
    // Clouds: stretched wisps high up, lit warm from the sun's side
    if (d.y > 0.0) {
        vec2 c = d.xz / (d.y + 0.15) * 1.6 + vec2(uTime * 0.004, 0.0);
        float v = noise2(c) * 0.5 + noise2(c * 2.3) * 0.3 + noise2(c * 5.1) * 0.2;
        float cl = smoothstep(0.55, 0.8, v) * smoothstep(0.0, 0.25, d.y);
        vec3 cc = mix(vec3(0.95, 0.6, 0.55), vec3(1.0, 0.85, 0.65), max(s, 0.0)) * 1.6;
        col = mix(col, cc, cl * 0.75);
    }
    frag = outColor(col, 1.0);
}
