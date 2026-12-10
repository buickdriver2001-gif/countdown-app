#include common
in vec4 vCol;
in vec2 vUV;
out vec4 frag;
void main() {
    // Soft across, fading toward the far end
    float across = 1.0 - vUV.x * vUV.x;
    float along = (1.0 - smoothstep(0.0, 1.0, vUV.y)) * smoothstep(0.0, 0.08, vUV.y);
    float k = across * across * along;
    frag = outColor(vCol.rgb * k * vCol.a, 0.0);
}
