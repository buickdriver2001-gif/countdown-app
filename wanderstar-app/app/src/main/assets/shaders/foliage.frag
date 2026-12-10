#include common
#include atmo
#include clouds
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
    vec3 sun = uSunCol * ts * shade;
    float day = smoothstep(-0.22, 0.25, dot(up, L));
    // Leaves: light wraps round them and shines through from behind
    float ndl = dot(n, L);
    float lit = mix(max(ndl, 0.0), max(ndl * 0.55 + 0.45, 0.0), vLeaf * 0.8);
    float through = max(-ndl, 0.0) * 0.3 * vLeaf;
    float sky = 0.55 + 0.45 * dot(n, up);
    vec3 col = vCol * (sun * (lit + through) + uAmb * sky * day + uNight * sky);
    col += vCol * vGlow * 3.0;
    col = aerial(col, vCam, dist, 4);
    frag = outColor(col, 1.0);
}
