#include common
in vec4 vCol;
in vec2 vUV;
out vec4 frag;
void main() {
    if (vCol.a < 0.0) {
        // A beam of energy (a laser bolt, a flame), its brightness -a: a white-hot core, the colour round it and a soft
        // halo, sharp at the head (vUV.y 0) and dying away along its tail
        float x = vUV.x, t = vUV.y;
        float core = exp(-x * x * 30.0);
        float body = exp(-x * x * 6.0);
        float halo = exp(-abs(x) * 3.0) * (1.0 - x * x) * 0.4;
        float head = smoothstep(0.0, 0.05, t);
        float tail = 1.0 - smoothstep(0.15, 1.0, t);
        // (the core's whiteness fades sooner than the colour along the tail)
        float hot = core * (1.0 - smoothstep(0.0, 0.7, t));
        vec3 c = vCol.rgb * (body * 0.9 + halo) * tail + vec3(1.0) * hot * 1.4;
        frag = outColor(c * head * -vCol.a, 0.0);
        return;
    }
    // Soft across, fading toward the far end
    float across = 1.0 - vUV.x * vUV.x;
    float along = (1.0 - smoothstep(0.0, 1.0, vUV.y)) * smoothstep(0.0, 0.08, vUV.y);
    float k = across * across * along;
    frag = outColor(vCol.rgb * k * vCol.a, 0.0);
}
