// The sun's shadow map (things near the camera, as the sun sees them) and the sky round the camera for reflections
uniform highp sampler2DShadow uShadow;
uniform mat4 uShadowVP;      // camera-relative position -> the map
uniform float uShadowOn;
uniform float uShadowTexel;  // one texel of the map, in metres
uniform float uShadowUV;     // one texel of the map, across it
uniform highp samplerCube uEnvAir;  // the sky and clouds round the camera, in a planet's air
uniform float uEnvAirOn;

// How much sunlight reaches point p (camera-relative) facing n: 1 in the open, 0 in shadow, soft at the edges
float sunShadow(vec3 p, vec3 n) {
    if (uShadowOn < 0.5) return 1.0;
    vec4 c = uShadowVP * vec4(p + n * uShadowTexel * 1.6, 1.0);
    vec2 e = abs(c.xy);
    float edge = 1.0 - smoothstep(0.82, 0.98, max(e.x, e.y));
    if (edge <= 0.0 || c.z > 1.0 || c.z < -1.0) return 1.0;
    vec3 s = c.xyz * 0.5 + 0.5;
    float z = s.z - 0.00012;
    float o = uShadowUV * 1.25;
    float sum = texture(uShadow, vec3(s.xy, z)) * 2.0;
    sum += texture(uShadow, vec3(s.xy + vec2(o, o), z));
    sum += texture(uShadow, vec3(s.xy + vec2(-o, o), z));
    sum += texture(uShadow, vec3(s.xy + vec2(o, -o), z));
    sum += texture(uShadow, vec3(s.xy + vec2(-o, -o), z));
    return mix(1.0, sum / 6.0, edge);
}

// The sky (and clouds) seen along direction r, from the reflections map
vec3 airSky(vec3 r, float lod) { return textureLod(uEnvAir, r, lod).rgb / uEnc; }
