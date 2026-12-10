#include common
#include atmo
#include clouds
#include shadow
in vec3 vCam;
in vec3 vLocal;
in vec3 vNrm;
in vec4 vCol;
in vec2 vAux;
in float vSunVis;
uniform sampler2D uDetail;  // tiling ground detail: r,g slope and b height of fine bumps; a cracks
uniform float uTime;
uniform int uLiquid;        // 0 none, 1 water, 2 ice, 3 lava, 4 acid
uniform vec3 uDeep;
uniform vec3 uShallow;
uniform vec3 uSkyZen;       // sky colour overhead and at the horizon, where the camera is (for reflections)
uniform vec3 uSkyHor;
uniform vec3 uAmb;          // light from the whole sky in daytime
uniform vec3 uNight;        // starlight and the like, when the sun is down
uniform vec4 uShipSh;       // the ship's shadow: middle (camera-relative) and size; size 0 when there's none
uniform float uSeaR;        // radius of the sea surface
out vec4 frag;

vec4 tri(vec3 p, vec3 w) {
    return texture(uDetail, p.yz) * w.x + texture(uDetail, p.zx) * w.y + texture(uDetail, p.xy) * w.z;
}

// The detail seen from three sides (blended by which way the ground faces): its value in d, its bumps returned
vec3 detail(vec3 p, vec3 w, float k, out vec4 d) {
    vec4 a = texture(uDetail, p.yz);
    vec4 b = texture(uDetail, p.zx);
    vec4 c = texture(uDetail, p.xy);
    d = a * w.x + b * w.y + c * w.z;
    vec2 gx = a.rg * 2.0 - 1.0;
    vec2 gy = b.rg * 2.0 - 1.0;
    vec2 gz = c.rg * 2.0 - 1.0;
    return k * (w.x * vec3(0.0, gx.x, gx.y) + w.y * vec3(gy.y, 0.0, gy.x) + w.z * vec3(gz.x, gz.y, 0.0));
}

// Bumps from the detail texture, seen from three sides and blended by which way the ground faces
vec3 bump(vec3 p, vec3 w, float k) {
    vec2 gx = texture(uDetail, p.yz).rg * 2.0 - 1.0;
    vec2 gy = texture(uDetail, p.zx).rg * 2.0 - 1.0;
    vec2 gz = texture(uDetail, p.xy).rg * 2.0 - 1.0;
    return k * (w.x * vec3(0.0, gx.x, gx.y) + w.y * vec3(gy.y, 0.0, gy.x) + w.z * vec3(gz.x, gz.y, 0.0));
}

float ggx(float ndh, float rough) {
    float a = rough * rough;
    float a2 = a * a;
    float d = ndh * ndh * (a2 - 1.0) + 1.0;
    return a2 / (PI * d * d);
}

void main() {
    float dist = length(vCam);
    vec3 V = -vCam / dist;
    vec3 up = normalize(vLocal);
    vec3 n = normalize(vNrm);
    vec3 L = uSunDir;
    vec3 albedo = vCol.rgb;
    float rocky = vCol.a;
    float depth = vAux.x;
    bool liquid = uLiquid > 0 && depth > 0.0;

    // Close up: fine bumps, cracks and layered rock
    vec3 w = pow(abs(n), vec3(4.0));
    w /= (w.x + w.y + w.z);
    float near1 = 1.0 - smoothstep(25.0, 110.0, dist);
    float near2 = 1.0 - smoothstep(200.0, 1400.0, dist);
    if (!liquid && near2 > 0.0) {
        vec4 d2;
        vec3 b = detail(vLocal * (1.0 / 47.0), w, 0.55 + 0.6 * rocky, d2) * near2;
        albedo *= mix(1.0, 0.8 + 0.4 * d2.b, near2);
        if (near1 > 0.0) {
            vec4 d1;
            b += detail(vLocal * (1.0 / 6.5), w, 0.35 + 0.5 * rocky, d1) * near1;
            albedo *= mix(1.0, (0.82 + 0.36 * d1.b) * mix(1.0, 0.62 + 0.38 * d1.a, rocky), near1);
        }
        n = normalize(n - b);
    }
    if (!liquid && rocky > 0.02) {
        // Rock laid down in layers
        float alt = length(vLocal) - uR;
        float band = texture(uDetail, vec2(alt * 0.031, 0.37)).b;
        float band2 = texture(uDetail, vec2(alt * 0.0097, 0.71)).b;
        albedo *= mix(1.0, 0.66 + 0.42 * band + 0.25 * band2, rocky * 0.85);
    }

    // Sunlight: through the air, under the clouds, beside the ship's shadow
    vec3 ts = uAir > 0.5 ? sunTrans(vLocal) : vec3(smoothstep(-0.02, 0.03, dot(up, L)));
    float shade = 1.0;
    if (uCover > 0.0) {
        float b = dot(vLocal, L);
        float c = dot(vLocal, vLocal) - uCloudR * uCloudR;
        float t = -b + sqrt(max(b * b - c, 0.0));
        shade *= 1.0 - 0.72 * cloudDensity(normalize(vLocal + L * t));
    }
    if (uShipSh.w > 0.0) {
        float d = length(vCam - uShipSh.xyz);
        shade *= 1.0 - 0.6 * (1.0 - smoothstep(uShipSh.w * 0.35, uShipSh.w, d));
    }
    // (and the hills' own shadows, worked out when the ground was built; trees', rocks' and the ship's close by)
    shade *= vSunVis;
    shade *= sunShadow(vCam, normalize(vNrm));
    vec3 sun = uSunCol * ts * shade;
    float day = smoothstep(-0.22, 0.25, dot(up, L));
    vec3 col;

    if (liquid) {
        if (uLiquid == 3) {
            // Molten rock: a glowing flow under a cracking, cooling crust
            vec3 p = vLocal * (1.0 / 30.0);
            float c1 = texture(uDetail, p.xz * 0.7 + vec2(uTime * 0.004, 0.0)).b;
            float c2 = texture(uDetail, p.zy * 0.43 - vec2(0.0, uTime * 0.003)).a;
            float crust = smoothstep(0.42, 0.62, c1 * 0.6 + c2 * 0.5) * smoothstep(0.5, 4.0, depth);
            vec3 glow = mix(uShallow, uDeep, smoothstep(0.0, 0.7, c2)) * (3.2 + 2.2 * c1);
            vec3 crustCol = vec3(0.05, 0.035, 0.03) * (sun * max(dot(up, L), 0.0) + uAmb * day + uNight);
            col = mix(glow, crustCol, crust);
        } else if (uLiquid == 2) {
            // Frozen sea: smooth, pale and a little shiny, cracked into plates
            vec3 p = vLocal * (1.0 / 22.0);
            float cr = tri(p, w).a;
            vec3 ice = mix(uShallow, uDeep, smoothstep(0.3, 0.8, cr)) * (0.85 + 0.15 * cr);
            float ndl = max(dot(up, L), 0.0);
            vec3 H = normalize(L + V);
            col = ice * (sun * ndl + uAmb * day + uNight) + sun * 0.04 * ggx(max(dot(up, H), 0.0), 0.25) * ndl;
        } else {
            // Water: waves, colour that deepens with depth, the sky and sun mirrored in it, foam at the shore
            vec3 p1 = vLocal * (1.0 / 9.0) + vec3(uTime * 0.03, 0.0, uTime * 0.021);
            vec3 p2 = vLocal * (1.0 / 31.0) - vec3(uTime * 0.012, uTime * 0.017, 0.0);
            vec3 wv = bump(p1, w, 0.22) + bump(p2, w, 0.28);
            float calm = (1.0 - smoothstep(200.0, 2500.0, dist));
            vec3 wn = normalize(up - (wv - up * dot(wv, up)) * calm);
            float ndv = max(dot(wn, V), 0.0);
            float F = 0.02 + 0.98 * pow(1.0 - ndv, 5.0);
            vec3 body = mix(uShallow, uDeep, 1.0 - exp(-depth * 0.07));
            vec3 lit = body * (sun * max(dot(up, L), 0.0) * 0.55 + uAmb * day * 0.8 + uNight);
            vec3 R = reflect(-V, wn);
            float el = dot(R, up);
            vec3 sky = mix(uSkyHor, uSkyZen, smoothstep(0.0, 0.5, el));
            if (uEnvAirOn > 0.5) sky = mix(sky, airSky(R, 0.6), smoothstep(-0.05, 0.08, el));
            sky *= uAir > 0.5 ? 1.0 : 0.0;
            vec3 H = normalize(L + V);
            float spec = ggx(max(dot(wn, H), 0.0), 0.11) * max(dot(wn, L), 0.0);
            col = mix(lit, sky, F) + sun * F * spec * 1.6;
            // Foam where the waves reach the shore
            float foamN = texture(uDetail, vLocal.xz * 0.21 + vec2(uTime * 0.05, 0.0)).b;
            float foam = (1.0 - smoothstep(0.0, 1.8, depth)) * smoothstep(0.35, 0.7, foamN + 0.35 * sin(uTime * 1.3 + depth * 4.0)) * calm;
            col = mix(col, vec3(0.9) * (sun * max(dot(up, L), 0.0) + uAmb * day + uNight), foam * 0.8);
        }
    } else {
        // Ground: sunlight, the sky's light from above, a little bounce from below
        float ndl = max(dot(n, L), 0.0);
        float sky = 0.55 + 0.45 * dot(n, up);
        col = albedo * (sun * ndl + uAmb * sky * day + uNight * sky);
        // Snow and ice catch the light
        float bright = luma(albedo);
        if (bright > 0.55) {
            vec3 H = normalize(L + V);
            col += sun * ndl * 0.05 * ggx(max(dot(n, H), 0.0), 0.35) * smoothstep(0.55, 0.8, bright);
        }
    }
    col = aerial(col, vCam, dist, 5);
    frag = outColor(col, 1.0);
}
