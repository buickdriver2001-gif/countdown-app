#include common
#include sky
// Everything solid in the city: physically based light from the sun (with shadows) and the sky, buildings' windows,
// the roads' markings and the sidewalks' joints drawn from where each point is, and haze into the distance
in vec3 vWorld;
in vec3 vNrm;
in vec3 vCol;
in vec3 vMat;
uniform vec3 uCam;
uniform highp sampler2DShadow uShadow;
uniform mat4 uShadowVP;
uniform float uShadowUV;
uniform float uShadowTexel;
out vec4 frag;

float ggx(float ndh, float a) { float a2 = a * a; float d = ndh * ndh * (a2 - 1.0) + 1.0; return a2 / (PI * d * d); }

float shadowAt(vec3 p, vec3 n) {
    vec4 c = uShadowVP * vec4(p + n * uShadowTexel * 1.8, 1.0);
    vec2 e = abs(c.xy);
    float edge = 1.0 - smoothstep(0.85, 0.98, max(e.x, e.y));
    if (edge <= 0.0) return 1.0;
    vec3 s = c.xyz * 0.5 + 0.5;
    float z = s.z - 0.0002;
    float o = uShadowUV * 1.3;
    float sum = texture(uShadow, vec3(s.xy, z)) * 2.0;
    sum += texture(uShadow, vec3(s.xy + vec2(o, o), z)) + texture(uShadow, vec3(s.xy + vec2(-o, o), z));
    sum += texture(uShadow, vec3(s.xy + vec2(o, -o), z)) + texture(uShadow, vec3(s.xy + vec2(-o, -o), z));
    return mix(1.0, sum / 6.0, edge);
}

float hashv(vec2 p) { return hash12(p); }

void main() {
    vec3 n = normalize(vNrm);
    vec3 V = normalize(uCam - vWorld);
    if (dot(n, V) < 0.0 && vMat.z > 5.5) n = -n;   // (leaves are seen from both sides)
    vec3 albedo = vCol;
    float metal = vMat.x;
    float rough = vMat.y;
    int kind = int(vMat.z + 0.5);
    vec3 emit = vec3(0.0);
    float glass = 0.0;
    vec3 p = vWorld;

    if (kind == 1 || kind == 2) {
        // Building walls: a grid of windows (floors 3.4 m apart), each pane glassy; ground floor shopfronts
        bool sideX = abs(n.x) > abs(n.z);
        float u = sideX ? p.z : p.x;
        float fl = p.y / 3.4;
        float col = u / (kind == 2 ? 1.8 : 2.9);
        vec2 cell = vec2(floor(col), floor(fl));
        vec2 f = vec2(fract(col), fract(fl));
        bool win = abs(n.y) < 0.5 && p.y > 0.6 && (kind == 2 ? (f.y > 0.08) : (f.x > 0.18 && f.x < 0.82 && f.y > 0.25 && f.y < 0.82));
        if (win) {
            float r = hashv(cell + floor(p.xz * 0.01) * 17.0);
            // A frame round each pane, then the glass: dark rooms behind, the sky mirrored in front
            float fx = kind == 2 ? min(fract(col), 1.0 - fract(col)) : min(f.x - 0.18, 0.82 - f.x) / 0.64;
            float fy = kind == 2 ? min(f.y - 0.08, 1.0 - f.y) : min(f.y - 0.25, 0.82 - f.y) / 0.57;
            if (min(fx, fy) < 0.035) { albedo = kind == 2 ? vec3(0.08) : vec3(0.75, 0.73, 0.7); rough = 0.5; }
            else {
                albedo = mix(vec3(0.02, 0.03, 0.04), vec3(0.06, 0.1, 0.13), r);
                metal = 0.0; rough = 0.04;
                glass = 1.0;
                // Some rooms have their lights on
                if (r > 0.88) emit = vec3(1.0, 0.72, 0.42) * 0.3;
            }
        } else if (kind == 1 && abs(n.y) < 0.5) {
            // Ledges between floors
            albedo *= (f.y < 0.07) ? 0.82 : 1.0;
        }
    } else if (kind == 3) {
        // Asphalt: fine grain, lane markings by where the point is across the road
        // (fine grain too small to see as squares, and broad patches of wear)
        float g = hashv(floor(p.xz * 40.0)) * 0.025 + hashv(floor(p.xz * 0.35)) * 0.035 + hashv(floor(p.xz * 0.09)) * 0.025;
        albedo = vec3(0.07, 0.07, 0.075) + g;
        rough = 0.85;
        // (roads run along x and z on a 74 m grid; each is 14 m wide)
        vec2 q = mod(p.xz, 74.0) - 7.0;             // 0 on a road's centre line, across each road
        float onX = step(abs(q.y), 7.0);            // on a road running along x
        float onZ = step(abs(q.x), 7.0);
        float dash = step(0.5, fract(p.x / 6.0));
        float dashZ = step(0.5, fract(p.z / 6.0));
        float centre = onX * (1.0 - onZ) * step(abs(q.y), 0.12) * dash + onZ * (1.0 - onX) * step(abs(q.x), 0.12) * dashZ;
        float edge = onX * (1.0 - onZ) * step(abs(abs(q.y) - 6.2), 0.08) + onZ * (1.0 - onX) * step(abs(abs(q.x) - 6.2), 0.08);
        albedo = mix(albedo, vec3(0.9, 0.62, 0.12), centre);
        albedo = mix(albedo, vec3(0.8), edge);
        rough = mix(rough, 0.8, max(centre, edge));
    } else if (kind == 4) {
        // Sidewalk: pale paving slabs with darker joints
        vec2 t = fract(p.xz / 1.5);
        float joint = step(t.x, 0.03) + step(t.y, 0.03);
        albedo = vCol * (0.92 + 0.12 * hashv(floor(p.xz / 1.5))) * (1.0 - 0.25 * min(joint, 1.0));
        rough = 0.8;
    } else if (kind == 5) {
        emit = vCol * 3.0;
    } else if (kind == 7) {
        // The sea: small waves catching the light
        vec2 w = p.xz;
        n = normalize(vec3(sin(w.x * 0.35 + w.y * 0.12) * 0.08 + sin(w.x * 1.3 - w.y * 0.9) * 0.03, 1.0, cos(w.y * 0.31 - w.x * 0.07) * 0.08 + sin(w.y * 1.1 + w.x * 0.8) * 0.03));
        rough = 0.08;
    }

    vec3 L = uSunDir;
    vec3 H = normalize(L + V);
    float ndl = max(dot(n, L), 0.0);
    float ndv = max(dot(n, V), 1e-3);
    vec3 F0 = mix(vec3(0.04 + 0.05 * glass), albedo, metal);
    float a = max(rough * rough, 0.02);
    vec3 F = F0 + (1.0 - F0) * pow(1.0 - max(dot(H, V), 0.0), 5.0);
    float k = (rough + 1.0) * (rough + 1.0) / 8.0;
    float G = ndv / (ndv * (1.0 - k) + k) * ndl / (ndl * (1.0 - k) + k);
    vec3 spec = F * ggx(max(dot(n, H), 0.0), a) * G / max(4.0 * ndv * ndl, 1e-3);
    float sh = shadowAt(p, n);
    vec3 diff = albedo * (1.0 - metal) * (1.0 - F);
    vec3 col = (diff + spec * PI) * uSunCol * ndl * sh;
    // Light from the sky above and bounced off the ground
    float upAmt = n.y * 0.5 + 0.5;
    vec3 amb = mix(vec3(0.33, 0.22, 0.2), skyColor(normalize(vec3(n.x, max(n.y, 0.2), n.z))) * 0.55, upAmt);
    // (corners and ground near walls a little darker)
    float ao = mix(0.75, 1.0, smoothstep(0.0, 1.5, p.y)) * (kind == 3 || kind == 4 ? 0.9 : 1.0);
    col += albedo * (1.0 - metal) * amb * ao;
    // The sky mirrored in glass, metal and paint
    vec3 R = reflect(-V, n);
    vec3 env = skyColor(R);
    vec3 Fr = F0 + (max(vec3(1.0 - rough), F0) - F0) * pow(1.0 - ndv, 5.0);
    col += env * Fr * (1.0 - rough) * (1.0 - rough) * mix(0.6, 1.0, sh) * (1.0 + glass * 1.5);
    // Leaves let light through
    if (kind == 6) col += albedo * uSunCol * max(-dot(n, L), 0.0) * 0.25 * sh;
    col += emit;
    // Haze toward the horizon
    float dist = length(p - uCam);
    vec3 fogC = skyColor(normalize(vec3(V.x * -1.0, 0.02, V.z * -1.0)));
    col = mix(col, fogC, 1.0 - exp(-dist * 0.0028));
    frag = outColor(col, 1.0);
}
