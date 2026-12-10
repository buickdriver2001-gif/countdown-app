#include common
#include atmo
#include clouds
#include shadow
in vec3 vCam;
in vec3 vLocal;
in vec3 vNrm;
in vec3 vCol;
in float vGlow;
in float vLeaf;
uniform vec3 uAmb;
uniform vec3 uNight;
uniform float uFar;         // past this they're gone (fading out over the last quarter)
out vec4 frag;

void main() {
    float dist = length(vCam);
    // Thin out toward the edge of the ring (no hard line where they stop)
    float fade = 1.0 - smoothstep(uFar * 0.75, uFar, dist);
    if (hash12(gl_FragCoord.xy) > fade) discard;
    vec3 up = normalize(vLocal);
    vec3 n = normalize(vNrm);
    if (!gl_FrontFacing) n = -n;
    vec3 L = uSunDir;
    vec3 ts = uAir > 0.5 ? sunTrans(vLocal) : vec3(smoothstep(-0.02, 0.03, dot(up, L)));
    float shade = 1.0;
    if (uCover > 0.0) {
        float b = dot(vLocal, L);
        float c = dot(vLocal, vLocal) - uCloudR * uCloudR;
        float t = -b + sqrt(max(b * b - c, 0.0));
        shade *= 1.0 - 0.72 * cloudDensity(normalize(vLocal + L * t));
    }
    float sh = sunShadow(vCam, n);
    vec3 sun = uSunCol * ts * shade;
    float day = smoothstep(-0.22, 0.25, dot(up, L));
    // Leaves: light wraps round them and shines through from behind
    float ndl = dot(n, L);
    // (in shadow, direct sun goes but some light still wraps round and through the leaves)
    float direct = max(ndl, 0.0);
    float lit = direct * sh + (mix(direct, max(ndl * 0.55 + 0.45, 0.0), vLeaf * 0.8) - direct) * mix(0.55, 1.0, sh);
    float through = max(-ndl, 0.0) * 0.3 * vLeaf * mix(0.6, 1.0, sh);
    float sky = 0.55 + 0.45 * dot(n, up);
    vec3 col = vCol * (sun * (lit + through) + uAmb * sky * day + uNight * sky);
    col += vCol * vGlow * 3.0;
    col = aerial(col, vCam, dist, 4);
    frag = outColor(col, 1.0);
}
