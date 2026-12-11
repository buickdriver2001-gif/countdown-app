#include common
#include atmo
#include clouds
// Volumetric clouds: marched through the cloud layer (a shell round the planet, uRin..uRout), in a half-size picture.
// Where clouds are comes from the planet's cloud map (clouds.glsl); the layer's height gives them rounded bases and
// billowing tops (taller where the cover's thicker); 3D noise wears their edges into wisps. Light is marched toward
// the sun through the cloud above each point, so the clouds shade themselves; thin edges glow round the sun.
// The march stops at the ground (the depth already drawn, copied into uDepth).
in vec3 vCam;
in vec3 vDir;
uniform sampler2D uDepth;   // the ground's depth, as drawn this pass (same size as this picture)
uniform float uNear;        // this pass's near and far planes
uniform float uFar;
uniform vec3 uCamFwd;       // the way the camera faces
uniform float uRin;         // the cloud layer's base and top (radii)
uniform float uRout;
uniform int uSteps;         // steps through the cloud
uniform int uLightSteps;    // and toward the sun from each
uniform vec3 uCloudCol;
uniform vec3 uAmb;
uniform vec3 uNight;
uniform sampler2D uDetail;
uniform float uTime;
uniform float uPixAng;      // how wide a pixel of this picture is (radians): far off, finer detail than that fades
out vec4 frag;

float hg(float c, float g) {
    float g2 = g * g;
    return (1.0 - g2) / (4.0 * PI * pow(max(1.0 + g2 - 2.0 * g * c, 1e-4), 1.5));
}

// 3D noise from the detail picture, looked at along each axis and blended (0..1, mostly 0.3..0.7)
float noise3(vec3 q, vec3 w, int ch) {
    // (an explicit level: read inside the march's loop)
    vec4 a = textureLod(uDetail, q.yz, 1.0), b = textureLod(uDetail, q.zx, 1.0), c = textureLod(uDetail, q.xy, 1.0);
    return ch == 0 ? a.b * w.x + b.b * w.y + c.b * w.z : a.a * w.x + b.a * w.y + c.a * w.z;
}

// How thick the cloud is at planet-relative point p (0..1); with [detail] false, only its overall shape (for light).
// [fp]: how wide a pixel is there (metres): detail much finer than that averages out instead of sparkling.
float density(vec3 p, bool detail, float fp) {
    float r = length(p);
    float h = (r - uRin) / (uRout - uRin);
    if (h <= 0.0 || h >= 1.0) return 0.0;
    vec3 dir = p / r;
    float cov = cloudDensity(dir);
    if (cov <= 0.002) return 0.0;
    // Rounded bases, billowing tops: thicker cover climbs higher
    float top = 0.4 + 0.6 * cov;
    float prof = smoothstep(0.0, 0.12, h) * (1.0 - smoothstep(top * 0.5, top, h));
    float d = cov * prof;
    if (!detail || d <= 0.0) return d;
    // Worn into wisps and lumps (the noise drifts with the clouds)
    vec3 pr = uCloudRot * p;
    vec3 w = abs(dir); w /= (w.x + w.y + w.z);
    float span = uRout - uRin;
    float k1 = 1.0 - smoothstep(0.12, 0.45, fp / (span * 0.9));
    float k2 = 1.0 - smoothstep(0.12, 0.45, fp / (span * 0.28));
    float n1 = k1 > 0.0 ? mix(0.5, noise3(pr / (span * 0.9), w, 0), k1) : 0.5;
    float n2 = k2 > 0.0 ? mix(0.5, noise3(pr / (span * 0.28) + vec3(0.0, uTime * 0.002, 0.0), w, 1), k2) : 0.5;
    float wear = (1.0 - n1) * 0.55 + (1.0 - n2) * 0.25 * (1.0 - 0.5 * h);
    d = clamp((d - wear * 0.6) / (1.0 - wear * 0.45), 0.0, 1.0);
    // (firm edges and solid cores, rather than a haze; softer far off, where a pixel spans a cloud's edge)
    return mix(smoothstep(0.02, 0.3, d), d, smoothstep(0.15, 0.8, fp / span));
}

void main() {
    vec3 ro = -uPlanetC;                // the camera, from the planet's centre
    vec3 rd = normalize(vCam);
    float rc = length(ro);
    vec2 to = sphereHit(ro, rd, uRout);
    if (to.y <= 0.0 || to.x > to.y) discard;
    vec2 ti = sphereHit(ro, rd, uRin);
    bool hitIn = ti.x <= ti.y;
    // The stretches of the ray inside the layer (up to two: in through the top, out through the base; and, past the
    // planet's limb, in again and out through the top)
    float a0, a1, b0 = 0.0, b1 = 0.0;
    if (rc < uRin) { a0 = ti.y; a1 = to.y; }
    else {
        a0 = max(to.x, 0.0);
        if (hitIn && ti.x > 0.0) { a1 = ti.x; b0 = ti.y; b1 = to.y; } else a1 = to.y;
    }
    // ...cut short by the ground
    float d = texelFetch(uDepth, ivec2(gl_FragCoord.xy), 0).r;
    if (d < 0.99999) {
        float z = 2.0 * uNear * uFar / (uFar + uNear - (d * 2.0 - 1.0) * (uFar - uNear));
        float tg = z / max(dot(rd, uCamFwd), 1e-3);
        a1 = min(a1, tg); b1 = min(b1, tg);
    }
    float la = max(a1 - a0, 0.0), lb = max(b1 - b0, 0.0);
    float total = la + lb;
    if (total <= 0.5) discard;
    int n = uSteps;
    // (each pixel starts a different way into its first step, in an even, steady pattern: fine grain, not bands, and
    // no flicker from frame to frame)
    float jit = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    float span = uRout - uRin;
    float ext = 6.5 / span;              // extinction per metre in the thickest cloud
    float cosT = dot(rd, uSunDir);
    float phase = hg(cosT, 0.6) * 0.7 + hg(cosT, -0.25) * 0.3;
    vec3 sunC = uSunCol;
    vec3 col = vec3(0.0);
    float tr = 1.0;
    float wsum = 0.0, dsum = 0.0;
    float lstep = span * 0.16;
    for (int i = 0; i < 64; i++) {
        if (i >= n) break;
        // (steps closer together near the camera, where detail shows, longer far off)
        float u0 = (float(i) + jit) / float(n), u1 = (float(i) + 1.0 + jit) / float(n);
        float s = total * u0 * (0.4 + 0.6 * u0);
        float s1 = total * u1 * (0.4 + 0.6 * u1);
        float ds = max(s1 - s, 1.0);
        float t = s < la ? a0 + s : b0 + (s - la);
        vec3 p = ro + rd * t;
        float fp = t * uPixAng;
        float dn = density(p, true, fp);
        if (dn <= 0.002) continue;
        // Light from the sun: how much cloud lies toward it
        float od = 0.0;
        for (int j = 0; j < 6; j++) {
            if (j >= uLightSteps) break;
            vec3 q = p + uSunDir * lstep * (float(j) + 0.5) * (1.0 + float(j) * 0.6);
            od += density(q, false, fp) * lstep * (1.0 + float(j) * 0.6);
        }
        od *= ext;
        float sunLit = exp(-od) + 0.3 * exp(-od * 0.25);       // straight through, plus light scattered on the way
        float powder = 1.0 - exp(-dn * 6.0);                    // thick cores read solid from the sunny side
        vec3 dir = p / length(p);
        float mu = dot(dir, uSunDir);
        float day = smoothstep(-0.2, 0.15, mu);
        float h = clamp((length(p) - uRin) / span, 0.0, 1.0);
        vec3 lsun = sunC * sunTrans(p) * sunLit * phase * 3.0 * mix(0.7, 1.0, powder);
        // (sky light from above: dim at the cloud's base, bright on its top)
        vec3 lamb = uAmb * day * (0.3 + 0.7 * h) * 1.1 + uNight;
        vec3 sc = uCloudCol * (lsun + lamb);
        float sig = dn * ext;
        float st = exp(-sig * ds);
        // (light added along the step, dimmed by the cloud in front of it)
        col += tr * sc * (1.0 - st);
        wsum += tr * (1.0 - st) * t;
        dsum += tr * (1.0 - st);
        tr *= st;
        if (tr < 0.02) break;
    }
    float a = 1.0 - tr;
    if (a < 0.003) discard;
    // The air between you and the cloud (at the cloud's middle distance)
    float dm = dsum > 0.0 ? wsum / dsum : a0;
    vec3 c = aerial(col / a, rd * dm, max(dm, 1.0), 4);
    frag = outColor(c * a, a);
}
