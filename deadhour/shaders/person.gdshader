shader_type spatial;
// The city's people, survivor and zombie alike, share one mannequin. Each vertex carries the body part it belongs
// to (its colour, as a number in binary: 0 skin, 1 hair, 2 top, 3 sleeves, 4 trousers, 5 shoes, 6 hands), and this
// dresses it: clothes, skin, and for the dead, grey rotting skin, torn dirty clothes and blood.

uniform vec3 skin_color : source_color = vec3(0.78, 0.58, 0.46);
uniform vec3 hair_color : source_color = vec3(0.12, 0.08, 0.05);
uniform vec3 top_color : source_color = vec3(0.25, 0.28, 0.2);
uniform vec3 sleeve_color : source_color = vec3(0.25, 0.28, 0.2);
uniform vec3 trouser_color : source_color = vec3(0.12, 0.14, 0.2);
uniform vec3 shoe_color : source_color = vec3(0.1, 0.08, 0.07);
uniform vec3 hand_color : source_color = vec3(0.78, 0.58, 0.46);
// 0 alive, 1 long dead
uniform float rot : hint_range(0.0, 1.0) = 0.0;
uniform float blood : hint_range(0.0, 1.0) = 0.0;
// a white flash when hit
uniform float flash : hint_range(0.0, 1.0) = 0.0;
// on fire
uniform float burn : hint_range(0.0, 1.0) = 0.0;
// fading away after death
uniform float fade : hint_range(0.0, 1.0) = 0.0;
// swollen with something green and glowing (the bloater); [swell] pulses before it bursts
uniform float toxic : hint_range(0.0, 1.0) = 0.0;
uniform float swell : hint_range(0.0, 1.0) = 0.0;
uniform float seed = 0.0;

varying flat int part;
varying vec3 body;

float hash(vec3 p) {
	p = fract(p * 0.3183099 + 0.1);
	p *= 17.0;
	return fract(p.x * p.y * p.z * (p.x + p.y + p.z));
}

float noise(vec3 x) {
	vec3 i = floor(x);
	vec3 f = fract(x);
	f = f * f * (3.0 - 2.0 * f);
	return mix(mix(mix(hash(i + vec3(0, 0, 0)), hash(i + vec3(1, 0, 0)), f.x),
			mix(hash(i + vec3(0, 1, 0)), hash(i + vec3(1, 1, 0)), f.x), f.y),
		mix(mix(hash(i + vec3(0, 0, 1)), hash(i + vec3(1, 0, 1)), f.x),
			mix(hash(i + vec3(0, 1, 1)), hash(i + vec3(1, 1, 1)), f.x), f.y), f.z);
}

void vertex() {
	part = int(COLOR.r + 0.5) + 2 * int(COLOR.g + 0.5) + 4 * int(COLOR.b + 0.5);
	body = VERTEX + vec3(seed);
	if (toxic > 0.0) {
		// a swollen belly and chest
		float belly = smoothstep(0.55, 0.0, length(VERTEX.xz * vec2(1.0, 1.3)) - 0.02) * smoothstep(0.7, 1.05, VERTEX.y) * smoothstep(1.5, 1.2, VERTEX.y);
		VERTEX += NORMAL * belly * toxic * (0.09 + 0.05 * swell);
	}
}

void fragment() {
	vec3 c = top_color;
	float rough = 0.85;
	bool is_skin = false;
	if (part == 0) { c = skin_color; is_skin = true; rough = 0.6; }
	else if (part == 1) { c = hair_color; rough = 0.7; }
	else if (part == 3) { c = sleeve_color; }
	else if (part == 4) { c = trouser_color; }
	else if (part == 5) { c = shoe_color; rough = 0.5; }
	else if (part == 6) { c = hand_color; is_skin = all(equal(hand_color, skin_color)); rough = 0.6; }

	float n1 = noise(body * 9.0);
	float n2 = noise(body * 3.1 + 7.0);
	// cloth weave and wear
	if (!is_skin && part != 1) {
		c *= 0.9 + 0.16 * n1;
	}
	if (rot > 0.0) {
		if (is_skin) {
			// grey-green dead skin, darker bruising, sunken patches
			vec3 dead = mix(vec3(0.46, 0.5, 0.42), vec3(0.32, 0.36, 0.3), n2);
			c = mix(c, dead, rot);
			c *= 1.0 - 0.35 * rot * smoothstep(0.55, 0.8, n1);
		} else {
			// filthy, stained clothes
			c = mix(c, c * vec3(0.62, 0.58, 0.5), rot * (0.4 + 0.6 * n2));
			c *= 1.0 - 0.3 * rot * smoothstep(0.6, 0.9, noise(body * 5.0 + 3.0));
		}
	}
	if (blood > 0.0) {
		// dried and fresh blood, thickest round the mouth, chest and hands
		float b = smoothstep(0.7 - 0.14 * blood, 0.78 - 0.14 * blood, noise(body * 4.3 + 11.0));
		float mouth = smoothstep(0.3, 0.0, length(body.xz) - 0.02) * step(1.45, body.y) * step(body.y, 1.62);
		b = max(b, mouth * blood);
		c = mix(c, mix(vec3(0.26, 0.03, 0.02), vec3(0.14, 0.03, 0.02), n1), clamp(b * blood, 0.0, 0.75));
		rough = mix(rough, 0.35, b * blood * 0.6);
	}
	if (toxic > 0.0) {
		float spots = smoothstep(0.6, 0.75, noise(body * 6.0 + 21.0));
		c = mix(c, vec3(0.35, 0.55, 0.15), toxic * (is_skin ? 0.6 : 0.25));
		c = mix(c, vec3(0.6, 1.0, 0.2), spots * toxic * 0.8);
	}
	if (burn > 0.0) {
		c = mix(c, vec3(0.05, 0.03, 0.02), burn * 0.7);
	}
	ALBEDO = mix(c, vec3(1.0), flash * 0.75);
	ROUGHNESS = rough;
	RIM = 0.35;
	RIM_TINT = 0.4;
	EMISSION = vec3(1.0, 0.95, 0.9) * flash * 0.9 + vec3(1.0, 0.35, 0.05) * burn * (0.6 + 0.8 * n1)
		+ vec3(0.45, 0.9, 0.1) * toxic * smoothstep(0.6, 0.75, noise(body * 6.0 + 21.0)) * (0.5 + 0.5 * sin(TIME * 4.0 + seed) + swell * 2.0);
	if (fade > 0.0) {
		// sink into the dark as the body disappears
		ALBEDO *= 1.0 - fade;
	}
}
