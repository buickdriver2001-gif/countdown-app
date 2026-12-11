// A planet's cloud cover, read from a shared cube of noise turned a different way for each planet (and drifting
// slowly), then cut off at the planet's cloudiness.
uniform samplerCube uNoiseCube;
uniform mat3 uCloudRot;
uniform float uCover;       // 0 clear .. 1 overcast
uniform float uCloudR;      // radius of the cloud layer

float cloudDensity(vec3 dir) {
    vec3 a = uCloudRot * dir;
    // (the cube has no smaller copies: level 0, which also makes it safe to read inside loops)
    vec4 n1 = textureLod(uNoiseCube, a, 0.0);
    vec4 n2 = textureLod(uNoiseCube, vec3(a.z, a.x, -a.y), 0.0);
    float base = n1.r * 0.62 + n2.g * 0.38;
    float detail = n1.b * 0.55 + n2.a * 0.45;
    float v = base * 0.78 + detail * 0.36 - 0.07;
    // (v sits mostly between 0.3 and 0.7: half the sky is cloud at about 0.5)
    float th = 0.5 + (0.5 - uCover) * 0.42;
    return smoothstep(th - 0.05, th + 0.19, v);
}
