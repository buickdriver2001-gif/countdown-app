#include common
#include atmo
in vec3 vCam;
in vec3 vDir;
out vec4 frag;

// The air seen against space or the sky overhead: light scattered along the whole line of sight through it
void main() {
    vec3 d = normalize(vCam);
    vec3 o = -uPlanetC;
    vec2 ta = sphereHit(o, d, uRa);
    if (ta.y < 0.0) discard;
    float t0 = max(ta.x, 0.0);
    float t1 = ta.y;
    vec2 tp = sphereHit(o, d, uR);
    if (tp.x > 0.0) t1 = min(t1, tp.x);
    vec3 trans;
    vec3 ins = scatter(o, d, t0, t1, 14, trans);
    // Stars fade out behind a bright sky as well as behind thick air
    float a = clamp(max(1.0 - dot(trans, vec3(0.3333)), luma(ins) * 5.0), 0.0, 1.0);
    if (uFog > 0.0) {
        // Weather: haze, fog or dust closing in the sky
        float f = 1.0 - exp(-min(t1 - t0, 9000.0) * uFog);
        ins = mix(ins, uFogCol, f); a = max(a, f);
    }
    frag = outColor(ins, a);
}
