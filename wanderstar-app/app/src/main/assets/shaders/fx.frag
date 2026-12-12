#include common
in vec4 vCol;
in vec2 vUV;
out vec4 frag;
void main() {
    if (vCol.a < 0.0) {
        // A beam of energy (a laser bolt, a flame), its brightness -a: a white-hot core, the colour round it and a soft
        // halo, sharp at the head (vUV.y 0) and dying away along its tail
        float x = vUV.x, t = vUV.y;
        float core = exp(-x * x * 70.0);
        float body = exp(-x * x * 18.0);
        float halo = exp(-abs(x) * 9.0) * 0.12;
        float head = smoothstep(0.0, 0.04, t);
        float tail = 1.0 - smoothstep(0.55, 1.0, t);
        float hot = core * (1.0 - smoothstep(0.0, 0.25, t));
        vec3 c = vCol.rgb * (body + halo) * tail + vec3(1.0) * hot * 0.35;
        frag = outColor(c * head * -vCol.a, 0.0);
        return;
    }
    // Soft across, fading toward the far end
    float across = 1.0 - vUV.x * vUV.x;
    float along = (1.0 - smoothstep(0.0, 1.0, vUV.y)) * smoothstep(0.0, 0.08, vUV.y);
    float k = across * across * along;
    frag = outColor(vCol.rgb * k * vCol.a, 0.0);
}
