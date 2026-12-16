shader_type spatial;
render_mode unshaded, cull_disabled, depth_draw_never, blend_mix;
// A fog wall: slow grey swirls drifting upward, thick in the middle, thin at the edges.

uniform vec4 tint : source_color = vec4(0.75, 0.78, 0.82, 0.8);

float hash(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }
float noise(vec2 p) {
	vec2 i = floor(p); vec2 f = fract(p);
	f = f * f * (3.0 - 2.0 * f);
	return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
}
float fbm(vec2 p) {
	float s = 0.0; float a = 0.5;
	for (int i = 0; i < 4; i++) { s += a * noise(p); p = p * 2.03 + vec2(1.7, 9.2); a *= 0.5; }
	return s;
}

void fragment() {
	vec2 uv = UV;
	float t = TIME * 0.18;
	float n = fbm(vec2(uv.x * 3.0 + sin(t + uv.y * 2.0) * 0.4, uv.y * 2.2 - t * 1.6));
	float n2 = fbm(vec2(uv.x * 6.0 - t, uv.y * 5.0 - t * 2.3));
	float edge = smoothstep(0.0, 0.12, uv.x) * smoothstep(1.0, 0.88, uv.x) * smoothstep(0.0, 0.35, uv.y);
	float a = (0.35 + 0.65 * n) * (0.6 + 0.4 * n2) * edge * tint.a;
	ALBEDO = tint.rgb * (0.85 + 0.3 * n2);
	ALPHA = a;
}
