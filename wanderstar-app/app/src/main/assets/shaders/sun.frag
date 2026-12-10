#include common
in vec2 vUV;
uniform vec3 uColor;        // sunlight colour (already dimmed by any air in the way)
uniform float uDisk;        // the disc's radius as a fraction of the square
uniform float uGlow;        // how strong the glow round it is
uniform float uTime;
out vec4 frag;

void main() {
    float r = length(vUV);
    if (r > 1.0) discard;
    float x = r / uDisk;
    // A bright disc, darker toward its edge, in a soft glow with faint rays
    float disk = x < 1.0 ? (0.6 + 0.4 * sqrt(max(1.0 - x * x, 0.0))) : 0.0;
    float edge = (1.0 - smoothstep(0.96, 1.0, x));
    float glow = exp(-max(x - 1.0, 0.0) * 1.1) * 0.35 + exp(-max(x - 1.0, 0.0) * 0.3) * 0.04;
    float ang = atan(vUV.y, vUV.x);
    float rays = (0.5 + 0.5 * sin(ang * 7.0 + uTime * 0.05)) * (0.5 + 0.5 * sin(ang * 13.0 - uTime * 0.03));
    glow *= 0.75 + 0.5 * rays;
    float fade = (1.0 - smoothstep(0.5, 1.0, r));
    vec3 c = uColor * (disk * edge * 40.0 + glow * uGlow * fade);
    frag = outColor(c, 0.0);
}
