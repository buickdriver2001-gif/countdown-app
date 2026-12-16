shader_type spatial;
// A soft column of light reaching up into the sky: shows where a fuse lies (or where the helicopter will land)
// from across the city.
render_mode unshaded, blend_add, depth_draw_never, cull_disabled, shadows_disabled;

uniform vec4 color : source_color = vec4(1.0, 0.8, 0.2, 1.0);
uniform float strength = 1.0;

void fragment() {
	float edge = abs(dot(NORMAL, VIEW));
	float height = clamp(UV.y, 0.0, 1.0);
	float pulse = 0.8 + 0.2 * sin(TIME * 3.0);
	ALBEDO = color.rgb * strength * pulse * edge * edge * (0.15 + 0.85 * height) * 0.6;
}
