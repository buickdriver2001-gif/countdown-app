#include common
// Lays the half-size picture of the volumetric clouds over the scene (its colour already weighted by how thick it is)
in vec2 vUV;
uniform sampler2D uTex;
uniform float uFade;        // 0..1: faded in as you come down from space (the flat clouds give way)
out vec4 frag;
void main() {
    frag = texture(uTex, vUV) * uFade;
}
