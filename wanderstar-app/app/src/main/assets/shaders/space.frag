#include common
in vec2 vUV;
uniform mat4 uInvVP;
uniform samplerCube uSky;   // this system's view of the galaxy: dust lanes, nebulae
uniform float uDim;
out vec4 frag;
void main() {
    vec4 p = uInvVP * vec4(vUV * 2.0 - 1.0, 1.0, 1.0);
    vec3 d = normalize(p.xyz / p.w);
    vec3 c = texture(uSky, d).rgb;
    c = c * c * 1.8;
    frag = outColor(c * (1.0 - uDim), 0.0);
}
