#include common
in vec3 vNrm;
in vec3 vCol;
out vec4 frag;
void main() {
    vec3 n = normalize(vNrm);
    float shade = 0.62 + 0.38 * clamp(dot(n, normalize(vec3(0.35, 0.82, 0.28))), 0.0, 1.0);
    frag = outColor(vCol * shade, 1.0);
}
