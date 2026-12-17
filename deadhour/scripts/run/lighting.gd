class_name Lighting
extends Node3D
## Sun, sky colour and fog from the last of the sunset into full night; street lights and lit windows coming on;
## the police lights flashing at the tower's cordon. Only a handful of real lights follow the camera (phones can
## afford few): every other street light is a glowing bulb with a pool of light painted on the ground.

const POOL := 5

var env: Environment
var sun: DirectionalLight3D
var night := 0.0
var city: City
var focus := Vector3.ZERO

var _pool: Array[OmniLight3D] = []
var _police: OmniLight3D
var _firelight: OmniLight3D
var fx: Fx
var _bulbs: MultiMeshInstance3D
var _pools_mm: MultiMeshInstance3D
var _bulb_mat: StandardMaterial3D
var _pool_mat: StandardMaterial3D
var _gate_mat: StandardMaterial3D
var _gate_mat2: StandardMaterial3D
var _assign_cool := 0.0
var _clock := 0.0
var _rain: CPUParticles3D
## How hard it is raining (0..1): comes with the night.
var rain := 0.0
var _set_once := false

func setup(c: City) -> void:
	city = c
	env = Environment.new()
	env.background_mode = Environment.BG_COLOR
	env.ambient_light_source = Environment.AMBIENT_SOURCE_COLOR
	env.tonemap_mode = Environment.TONE_MAPPER_FILMIC
	env.tonemap_exposure = 1.0
	env.fog_enabled = true
	env.fog_density = 0.006
	env.fog_sky_affect = 0.0
	env.glow_enabled = true
	env.glow_intensity = 0.55
	env.glow_bloom = 0.02
	env.glow_hdr_threshold = 1.1
	env.glow_blend_mode = Environment.GLOW_BLEND_MODE_ADDITIVE
	var we := WorldEnvironment.new()
	we.environment = env
	add_child(we)
	sun = DirectionalLight3D.new()
	sun.name = "Sun"
	sun.shadow_enabled = String(Game.settings.get("graphics", "medium")) != "low"
	sun.directional_shadow_mode = DirectionalLight3D.SHADOW_ORTHOGONAL
	sun.directional_shadow_max_distance = 60.0
	sun.shadow_bias = 0.06
	sun.shadow_normal_bias = 1.2
	sun.shadow_blur = 1.5
	add_child(sun)
	for i in POOL:
		var l := OmniLight3D.new()
		l.omni_range = 13.0
		l.omni_attenuation = 1.3
		l.light_color = Color(1.0, 0.74, 0.42)
		l.light_energy = 0.0
		l.shadow_enabled = false
		l.visible = false
		add_child(l)
		_pool.append(l)
	_firelight = OmniLight3D.new()
	_firelight.omni_range = 10.0
	_firelight.light_color = Color(1.0, 0.5, 0.15)
	_firelight.shadow_enabled = false
	_firelight.visible = false
	add_child(_firelight)
	_police = OmniLight3D.new()
	_police.omni_range = 14.0
	_police.light_energy = 0.0
	_police.shadow_enabled = false
	_police.visible = false
	add_child(_police)
	_make_bulbs()
	_make_rain()
	env.adjustment_enabled = true
	env.adjustment_contrast = 1.08
	env.adjustment_saturation = 1.1
	set_night(0.0)

func _make_rain() -> void:
	var g := String(Game.settings.get("graphics", "medium"))
	if g == "low":
		return
	_rain = CPUParticles3D.new()
	_rain.name = "Rain"
	_rain.amount = 520 if g == "high" else 300
	_rain.lifetime = 0.9
	_rain.emission_shape = CPUParticles3D.EMISSION_SHAPE_BOX
	_rain.emission_box_extents = Vector3(26, 1, 20)
	_rain.direction = Vector3(0.12, -1, 0.05)
	_rain.spread = 4.0
	_rain.gravity = Vector3(0, -10, 0)
	_rain.initial_velocity_min = 20.0
	_rain.initial_velocity_max = 25.0
	_rain.local_coords = false
	var q := QuadMesh.new()
	q.size = Vector2(0.03, 0.75)
	_rain.mesh = q
	var m := StandardMaterial3D.new()
	m.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	m.blend_mode = BaseMaterial3D.BLEND_MODE_ADD
	m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	m.billboard_mode = BaseMaterial3D.BILLBOARD_FIXED_Y
	m.albedo_color = Color(0.6, 0.7, 0.85, 0.3)
	_rain.material_override = m
	_rain.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	_rain.emitting = false
	add_child(_rain)

func _make_bulbs() -> void:
	_bulb_mat = StandardMaterial3D.new()
	_bulb_mat.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	_bulb_mat.albedo_color = Color(1.0, 0.85, 0.6)
	var sphere := SphereMesh.new()
	sphere.radius = 0.22
	sphere.height = 0.3
	sphere.radial_segments = 8
	sphere.rings = 4
	_bulbs = _multimesh(sphere, _bulb_mat, city.lamps, 0.0)
	_pool_mat = StandardMaterial3D.new()
	_pool_mat.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	_pool_mat.blend_mode = BaseMaterial3D.BLEND_MODE_ADD
	_pool_mat.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	_pool_mat.albedo_texture = Fx._soft_dot()
	_pool_mat.albedo_color = Color(1.0, 0.7, 0.38, 0.0)
	var quad := PlaneMesh.new()
	quad.size = Vector2(11, 11)
	var spots: Array[Vector3] = []
	for p in city.lamps:
		spots.append(Vector3(p.x, city.height_at(p.x, p.z) + 0.05, p.z))
	_pools_mm = _multimesh(quad, _pool_mat, spots, 0.0)
	# Police lights at the cordon
	_gate_mat = StandardMaterial3D.new()
	_gate_mat.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	_gate_mat.albedo_color = Color(1.0, 0.1, 0.1)
	_gate_mat2 = _gate_mat.duplicate()
	_gate_mat2.albedo_color = Color(0.15, 0.3, 1.0)
	for p in city.gate_lights:
		for s in 2:
			var box := MeshInstance3D.new()
			var b := BoxMesh.new()
			b.size = Vector3(0.35, 0.16, 0.22)
			box.mesh = b
			box.material_override = _gate_mat if s == 0 else _gate_mat2
			box.position = p + Vector3(-0.22 + s * 0.44, -0.1, 0)
			box.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
			add_child(box)

func _multimesh(mesh: Mesh, mat: Material, at: Array[Vector3], _y: float) -> MultiMeshInstance3D:
	var mm := MultiMesh.new()
	mm.transform_format = MultiMesh.TRANSFORM_3D
	mm.mesh = mesh
	mm.instance_count = at.size()
	for i in at.size():
		mm.set_instance_transform(i, Transform3D(Basis(), at[i]))
	var mi := MultiMeshInstance3D.new()
	mi.multimesh = mm
	mi.material_override = mat
	mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(mi)
	return mi

## 0: the sun low and gold; 0.5: dusk; 1: full night under the moon.
func set_night(n: float) -> void:
	if absf(clampf(n, 0.0, 1.0) - night) < 0.002 and _set_once:
		return
	_set_once = true
	night = clampf(n, 0.0, 1.0)
	var dusk := smoothstep(0.0, 0.55, night)
	var dark := smoothstep(0.35, 0.85, night)
	# The light: a low gold sun turning red, then a high pale moon from the other side
	var sun_dir: Vector3
	if dark < 0.5:
		var elev := deg_to_rad(lerpf(32.0, 20.0, dusk))
		sun_dir = Vector3(-cos(elev) * 0.8, -sin(elev), -cos(elev) * 0.6).normalized()
		sun.light_color = Color(1.0, 0.78, 0.55).lerp(Color(1.0, 0.45, 0.3), dusk)
		sun.light_energy = lerpf(1.35, 0.55, dusk) * (1.0 - dark * 2.0) + 0.05
	else:
		var elev2 := deg_to_rad(52.0)
		sun_dir = Vector3(cos(elev2) * 0.5, -sin(elev2), -cos(elev2) * 0.85).normalized()
		sun.light_color = Color(0.6, 0.7, 1.0)
		sun.light_energy = lerpf(0.1, 0.6, (dark - 0.5) * 2.0)
	sun.basis = Basis.looking_at(sun_dir, Vector3.UP)
	var sky_day := Color(0.62, 0.5, 0.45)
	var sky_dusk := Color(0.32, 0.2, 0.26)
	var sky_night := Color(0.025, 0.03, 0.06)
	var sky := sky_day.lerp(sky_dusk, dusk).lerp(sky_night, dark)
	env.background_color = sky
	env.fog_light_color = sky.lerp(Color(0.05, 0.06, 0.1), dark * 0.5)
	env.fog_density = lerpf(0.005, 0.011, dark)
	env.ambient_light_color = Color(0.62, 0.55, 0.55).lerp(Color(0.45, 0.38, 0.48), dusk).lerp(Color(0.3, 0.36, 0.55), dark)
	env.ambient_light_energy = lerpf(0.55, 0.62, dark)
	# Street lights, windows and the light pools
	var lit := smoothstep(0.3, 0.6, night)
	_bulb_mat.albedo_color = Color(1.0, 0.85, 0.6) * lerpf(0.5, 3.0, lit)
	_bulbs.visible = lit > 0.02
	var c := _pool_mat.albedo_color
	c.a = 0.42 * lit
	_pool_mat.albedo_color = c
	_pools_mm.visible = lit > 0.02
	for m in Batcher.window_materials:
		m.emission_enabled = lit > 0.0
		m.emission_texture = m.albedo_texture
		m.emission = Color(1.0, 0.82, 0.55)
		m.emission_energy_multiplier = 1.6 * lit
	for l in _pool:
		l.light_energy = 2.2 * lit
	if city.glow_mat:
		city.glow_mat.set_shader_parameter("strength", lerpf(0.35, 1.6, smoothstep(0.2, 0.7, night)))
	# Rain with the dark, and the streets turning wet and shiny under the lights
	rain = smoothstep(0.55, 0.9, night)
	var wet := rain
	if city.asphalt_mat:
		city.asphalt_mat.roughness = lerpf(0.95, 0.32, wet)
		city.asphalt_mat.metallic_specular = lerpf(0.5, 0.85, wet)
		city.asphalt_mat.albedo_color = Color(0.62, 0.62, 0.64).lerp(Color(0.42, 0.43, 0.46), wet)
	if city.sidewalk_mat:
		city.sidewalk_mat.roughness = lerpf(0.95, 0.5, wet)
		city.sidewalk_mat.albedo_color = Color(0.78, 0.77, 0.75).lerp(Color(0.58, 0.58, 0.58), wet)
	if _rain:
		_rain.emitting = rain > 0.05
		(_rain.material_override as StandardMaterial3D).albedo_color = Color(0.6, 0.7, 0.85, 0.3 * rain)

func _process(delta: float) -> void:
	_clock += delta
	if _rain:
		_rain.global_position = focus + Vector3(0, 17.0, -3.0)
	# The nearest fire lights up its surroundings, flickering
	if fx:
		var f := fx.nearest_fire(focus, 32.0)
		_firelight.visible = f != Vector3.INF
		if _firelight.visible:
			_firelight.global_position = f + Vector3(0, 1.4, 0)
			_firelight.light_energy = (1.6 + 0.9 * night) * (0.75 + 0.15 * sin(_clock * 13.0) + 0.1 * sin(_clock * 31.0))
	_assign_cool -= delta
	if _assign_cool <= 0.0:
		_assign_cool = 0.25
		_assign_lamps()
	# Police lights: red, blue, red, blue
	var phase := int(_clock * 5.0) % 4
	var red_on := phase == 0 or phase == 2
	_gate_mat.albedo_color = Color(1.0, 0.1, 0.1) * (3.0 if red_on else 0.25)
	_gate_mat2.albedo_color = Color(0.15, 0.3, 1.0) * (0.25 if red_on else 3.0)
	if not city.gate_lights.is_empty():
		var g: Vector3 = city.gate_lights[0].lerp(city.gate_lights[city.gate_lights.size() - 1], 0.5)
		var near := focus.distance_to(g) < 45.0
		_police.visible = near
		if near:
			_police.global_position = g + Vector3(0, 1.0, 0)
			_police.light_color = Color(1.0, 0.15, 0.1) if red_on else Color(0.2, 0.35, 1.0)
			_police.light_energy = 2.2 * (0.5 + 0.5 * night)

## The real lights go to the street lights nearest the camera.
func _assign_lamps() -> void:
	var lit := smoothstep(0.3, 0.6, night)
	if lit <= 0.01:
		for l in _pool:
			l.visible = false
		return
	var best: Array = []
	for p in city.lamps:
		var d := Vector2(p.x - focus.x, p.z - focus.z).length_squared()
		if d > 40.0 * 40.0 or absf(p.y - focus.y) > 12.0:
			continue
		best.append([d, p])
	best.sort_custom(func(a: Array, b: Array) -> bool: return float(a[0]) < float(b[0]))
	for i in POOL:
		var l := _pool[i]
		if i < best.size():
			l.visible = true
			l.global_position = best[i][1] - Vector3(0, 0.4, 0)
		else:
			l.visible = false
