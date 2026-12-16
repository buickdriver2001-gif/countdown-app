shader_type spatial;
// The survivor's outline where a building hides them: drawn as a second pass that only shows where something
// nearer the camera covers the survivor, so the player never loses sight of themselves behind walls.
render_mode unshaded, depth_draw_never, depth_test_disabled, cull_back, shadows_disabled, blend_mix;

uniform vec4 tint : source_color = vec4(0.35, 0.85, 1.0, 0.55);
uniform sampler2D depth_tex : hint_depth_texture, filter_nearest;

void fragment() {
	float scene = texture(depth_tex, SCREEN_UV).r;
	float me = FRAGCOORD.z;
	// (the main renderers keep depth reversed, 1 near and 0 far; the compatibility renderer does not)
	bool hidden = CURRENT_RENDERER == RENDERER_COMPATIBILITY ? me > scene + 0.0005 : me < scene - 0.00005;
	if (!hidden) {
		discard;
	}
	float rim = 1.0 - clamp(dot(NORMAL, VIEW), 0.0, 1.0);
	ALBEDO = tint.rgb;
	ALPHA = tint.a * (0.45 + 0.55 * rim);
}
