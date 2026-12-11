// The sky's colour in any direction (golden hour by the sea), shared by the sky itself, reflections and fog
uniform vec3 uSunDir;       // toward the sun
uniform vec3 uSunCol;

vec3 skyColor(vec3 d) {
    float up = clamp(d.y, -0.2, 1.0);
    vec3 zenith = vec3(0.16, 0.32, 0.62);
    vec3 horizon = vec3(1.0, 0.62, 0.42);
    vec3 col = mix(horizon, zenith, pow(max(up, 0.0), 0.55));
    // Warmer and brighter toward the sun, a soft glow round it
    float s = max(dot(d, uSunDir), 0.0);
    col += vec3(1.0, 0.55, 0.25) * pow(s, 6.0) * 0.6 + vec3(1.0, 0.8, 0.6) * pow(s, 64.0) * 1.5;
    // Below the horizon: the haze over the sea
    col = mix(col, vec3(0.55, 0.42, 0.42), smoothstep(0.0, -0.2, d.y));
    return col * 1.4;
}
