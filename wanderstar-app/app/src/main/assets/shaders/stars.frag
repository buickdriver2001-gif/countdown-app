#include common
in vec3 vCol;
out vec4 frag;
void main() {
    vec2 c = gl_PointCoord * 2.0 - 1.0;
    float r2 = dot(c, c);
    if (r2 > 1.0) discard;
    float k = exp(-r2 * 4.0);
    frag = outColor(vCol * k, 0.0);
}
