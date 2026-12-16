shader_type spatial;
// The forest floor: moss and grass, bare earth on the worn paths, flagstones in the village and the keep, and rock
// where the ground is steep. Patterned by a noise texture in world space (no tiling seams across the land).

uniform sampler2D noise_tex : filter_linear_mipmap, repeat_enable;
uniform vec3 grass_a : source_color = vec3(0.12, 0.15, 0.07);
uniform vec3 grass_b : source_color = vec3(0.22, 0.24, 0.11);
uniform vec3 moss : source_color = vec3(0.09, 0.13, 0.08);
uniform vec3 dirt_a : source_color = vec3(0.19, 0.14, 0.10);
uniform vec3 dirt_b : source_color = vec3(0.29, 0.22, 0.15);
uniform vec3 rock_a : source_color = vec3(0.24, 0.24, 0.23);
uniform vec3 rock_b : source_color = vec3(0.38, 0.37, 0.34);
uniform vec3 stone : source_color = vec3(0.33, 0.32, 0.30);
uniform float wet = 0.0;

varying vec3 wpos;
varying vec3 wnorm;

void vertex() {
	wpos = (MODEL_MATRIX * vec4(VERTEX, 1.0)).xyz;
	wnorm = normalize((MODEL_MATRIX * vec4(NORMAL, 0.0)).xyz);
}

void fragment() {
	float n1 = texture(noise_tex, wpos.xz * 0.012).r;
	float n2 = texture(noise_tex, wpos.xz * 0.09).r;
	float n3 = texture(noise_tex, wpos.xz * 0.45).r;
	float slope = 1.0 - wnorm.y;
	vec3 grass = mix(grass_a, grass_b, smoothstep(0.3, 0.75, n1));
	grass = mix(grass, moss, smoothstep(0.55, 0.8, n2) * 0.7);
	grass *= 0.82 + 0.36 * n3;
	vec3 dirt = mix(dirt_a, dirt_b, n2) * (0.85 + 0.3 * n3);
	vec3 rock = mix(rock_a, rock_b, smoothstep(0.3, 0.7, n2)) * (0.8 + 0.4 * n3);
	float path = clamp(COLOR.r * 1.3 + (n2 - 0.5) * 0.6, 0.0, 1.0);
	vec3 c = mix(grass, dirt, smoothstep(0.25, 0.75, path));
	// Flagstones: a grid of slabs with dark joints, each slab its own shade
	float st = COLOR.g;
	if (st > 0.01) {
		vec2 g = wpos.xz / 1.6;
		vec2 row = vec2(g.x + floor(g.y) * 0.5, g.y);
		vec2 f = fract(row);
		float joint = smoothstep(0.0, 0.06, f.x) * smoothstep(1.0, 0.94, f.x) * smoothstep(0.0, 0.06, f.y) * smoothstep(1.0, 0.94, f.y);
		float slab = texture(noise_tex, floor(row) * 0.137).r;
		vec3 s = stone * (0.75 + 0.45 * slab) * (0.85 + 0.25 * n3);
		s = mix(s * 0.35, s, joint);
		s = mix(s, grass * 0.9, smoothstep(0.6, 0.9, n2) * 0.45);
		c = mix(c, s, smoothstep(0.2, 0.7, st + (n2 - 0.5) * 0.4));
	}
	float rockiness = smoothstep(0.32, 0.55, slope + (n1 - 0.5) * 0.25);
	c = mix(c, rock, rockiness);
	ALBEDO = c;
	ROUGHNESS = mix(0.95, 0.45, wet * (1.0 - rockiness * 0.3));
	SPECULAR = 0.25 + wet * 0.3;
}
