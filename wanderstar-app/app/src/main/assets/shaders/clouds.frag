#include common
#include atmo
#include clouds
in vec3 vCam;
in vec3 vDir;
uniform vec3 uCloudCol;
uniform vec3 uAmb;
uniform vec3 uNight;
uniform float uBelow;       // 1 when the camera is under the clouds
uniform sampler2D uDetail;
uniform float uLayer;       // -1 bottom .. 0 middle .. 1 top of a thick cloud deck (layers drawn one over another)
uniform float uFade;        // how much of them to show (they give way to the volumetric clouds close up)
out vec4 frag;

float hg(float c, float g) {
    float g2 = g * g;
    return (1.0 - g2) / (4.0 * PI * pow(max(1.0 + g2 - 2.0 * g * c, 1e-4), 1.5));
}

void main() {
    vec3 dir = normalize(vDir);
    float dens = cloudDensity(dir);
    float dist = length(vCam);
    // Close up, finer detail wears the edges into wisps so they stay sharp
    float nearK = 1.0 - smoothstep(1200.0, 8000.0, dist);
    if (nearK > 0.0 && dens > 0.0) {
        vec3 p = dir * uCloudR;
        vec3 w = abs(dir);
        w /= (w.x + w.y + w.z);
        vec3 q = p * (1.0 / 240.0);
        float e = texture(uDetail, q.yz).b * w.x + texture(uDetail, q.zx).b * w.y + texture(uDetail, q.xy).b * w.z;
        vec3 q2 = p * (1.0 / 75.0);
        float e2 = texture(uDetail, q2.yz).a * w.x + texture(uDetail, q2.zx).a * w.y + texture(uDetail, q2.xy).a * w.z;
        dens = clamp((dens - nearK * (0.5 - 0.5 * e + 0.25 - 0.25 * e2)) / (1.0 - 0.4 * nearK), 0.0, 1.0);
    }
    // In a thick deck the top and bottom layers only hold the clouds' cores, so together they round out into volumes
    dens = clamp((dens - abs(uLayer) * 0.35) / (1.0 - abs(uLayer) * 0.35), 0.0, 1.0);
    if (dens < 0.01) discard;
    vec3 p = dir * uCloudR;
    // Self-shadow: how much cloud lies a little way toward the sun (the far side of each cloud is in its own shade)
    vec3 tsun = uSunDir - dir * dot(uSunDir, dir);
    float tl = length(tsun);
    float toward = tl > 1e-4 ? cloudDensity(normalize(dir + tsun / tl * (650.0 / uCloudR))) : dens;
    float selfLit = mix(1.0, exp(-toward * 1.7) * 0.75 + 0.25, 0.85);
    // Thick cores read as solid and bright from above ("powder"), thin edges as glowing wisps
    float powder = 1.0 - exp(-dens * 3.5);
    vec3 ts = sunTrans(p);
    vec3 V = vCam / dist;
    float cosT = dot(V, uSunDir);
    // Light passes through thin cloud toward the viewer: bright, silver edges round the sun
    float fwd = min((hg(cosT, 0.55) * 0.8 + hg(cosT, -0.15) * 0.2) * 12.566, 3.0);
    float thin = 1.0 - dens;
    float mu = dot(dir, uSunDir);
    // From underneath: the base is dark with the sun high, lit with the sun low and sideways
    float base = mix(1.0, mix(0.5, 1.0, (1.0 - smoothstep(0.0, 0.45, mu))) - 0.4 * dens * dens, uBelow);
    float day = smoothstep(-0.2, 0.15, mu);
    vec3 c = uCloudCol * (uSunCol * ts * (0.42 * selfLit * mix(0.75, 1.15, powder) + 0.4 * fwd * (0.35 + 0.65 * thin)) * base * 0.7
        + uAmb * day * mix(0.6, 0.4, uBelow * dens) * (0.8 + 0.2 * selfLit) + uNight);
    c *= 1.0 + 0.18 * uLayer;
    c = aerial(c, vCam, dist, 4);
    float a = pow(dens, 0.85) * 0.95;
    frag = outColor(c * a, a) * uFade;
}
