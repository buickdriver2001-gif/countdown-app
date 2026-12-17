shader_type spatial;
// Fire glowing inside a burnt-out building: a soft flickering orange pool of light.
render_mode unshaded, blend_add, depth_draw_never, cull_disabled, shadows_disabled;

uniform float strength = 1.0;

void fragment() {
	vec2 uv = UV - 0.5;
	float r = length(uv) * 2.0;
	float flick = 0.7 + 0.18 * sin(TIME * 11.0 + UV.x * 7.0) + 0.12 * sin(TIME * 7.3 + UV.y * 5.0);
	ALBEDO = vec3(1.0, 0.42, 0.08) * (1.0 - smoothstep(0.2, 1.0, r)) * flick * strength;
}
