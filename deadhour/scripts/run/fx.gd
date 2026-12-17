class_name Fx
extends Node3D
## Gunfire and gore: muzzle flashes, tracers, blood bursts and pools, sparks off walls, explosions, smoke from the
## wrecks. Everything comes from small pools made at the start, so nothing is created mid-fight.

const TRACERS := 24
const BURSTS := 8
const POOLS := 46
const SPARKS := 6
const BOOMS := 3

var dot: Texture2D
var flash_light: OmniLight3D
var _flash := 0.0
var _flash_sprite: MeshInstance3D
var _tracers: Array[MeshInstance3D] = []
var _tracer_life: Array[float] = []
var _next_tracer := 0
var _bursts: Array[CPUParticles3D] = []
var _next_burst := 0
var _pools: Array[MeshInstance3D] = []
var _pool_age: Array[float] = []
var _next_pool := 0
var _sparks: Array[CPUParticles3D] = []
var _next_spark := 0
var _booms: Array = []
var _next_boom := 0
var _heal: CPUParticles3D
var _casings: Array[CPUParticles3D] = []
var _toxic: Array[CPUParticles3D] = []
var _next_toxic := 0
var _next_casing := 0
var _smokes: Array[CPUParticles3D] = []
## Burning wrecks and ruins: [position, flames, embers] (only the ones near the camera burn, to save the phone).
var _fires: Array = []

func _ready() -> void:
	dot = _soft_dot()
	flash_light = OmniLight3D.new()
	flash_light.name = "FlashLight"
	flash_light.omni_range = 9.0
	flash_light.light_color = Color(1.0, 0.75, 0.4)
	flash_light.light_energy = 0.0
	flash_light.shadow_enabled = false
	flash_light.visible = false
	add_child(flash_light)
	_flash_sprite = MeshInstance3D.new()
	var q := QuadMesh.new()
	q.size = Vector2(0.7, 0.7)
	_flash_sprite.mesh = q
	_flash_sprite.material_override = _additive(Color(1.0, 0.8, 0.45), dot, true)
	_flash_sprite.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	_flash_sprite.visible = false
	add_child(_flash_sprite)
	var tracer_mat := _additive(Color(1.0, 0.85, 0.5, 1.0), null, false)
	for i in TRACERS:
		var t := MeshInstance3D.new()
		var b := BoxMesh.new()
		b.size = Vector3(0.035, 0.035, 1.0)
		t.mesh = b
		t.material_override = tracer_mat.duplicate()
		t.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
		t.visible = false
		add_child(t)
		_tracers.append(t)
		_tracer_life.append(0.0)
	for i in BURSTS:
		_bursts.append(_particles(16, 0.55, Color(0.45, 0.02, 0.02), 0.16, Vector3(0, -14, 0), 5.5, 35.0))
	var pool_tex := _blob_texture()
	for i in POOLS:
		var m := MeshInstance3D.new()
		var pm := PlaneMesh.new()
		pm.size = Vector2(1, 1)
		m.mesh = pm
		var mat := StandardMaterial3D.new()
		mat.albedo_texture = pool_tex
		mat.albedo_color = Color(0.32, 0.02, 0.02, 0.9)
		mat.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
		mat.roughness = 0.25
		mat.metallic_specular = 0.6
		m.material_override = mat
		m.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
		m.visible = false
		add_child(m)
		_pools.append(m)
		_pool_age.append(0.0)
	for i in SPARKS:
		_sparks.append(_particles(10, 0.25, Color(1.0, 0.8, 0.4), 0.06, Vector3(0, -9, 0), 6.0, 70.0, true))
	for i in BOOMS:
		var fire := _particles(36, 0.9, Color(1.0, 0.5, 0.12), 1.1, Vector3(0, 3, 0), 7.0, 180.0, true)
		var smoke := _particles(22, 2.4, Color(0.12, 0.11, 0.1, 0.8), 1.8, Vector3(0, 2.0, 0), 3.0, 180.0)
		var debris := _particles(18, 1.2, Color(0.15, 0.12, 0.1), 0.18, Vector3(0, -14, 0), 11.0, 60.0)
		_booms.append([fire, smoke, debris])
	for i in 3:
		var tp := _particles(40, 1.4, Color(0.45, 0.85, 0.15, 0.9), 0.9, Vector3(0, -2.0, 0), 6.0, 180.0)
		_toxic.append(tp)
	for i in 6:
		var cp := _particles(1, 0.9, Color(0.95, 0.75, 0.3), 0.06, Vector3(0, -16, 0), 3.2, 25.0)
		cp.explosiveness = 1.0
		(cp.material_override as StandardMaterial3D).shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
		_casings.append(cp)
	_heal = _particles(24, 1.1, Color(0.35, 1.0, 0.5), 0.14, Vector3(0, 3.5, 0), 1.4, 180.0, true)
	_heal.emission_shape = CPUParticles3D.EMISSION_SHAPE_SPHERE
	_heal.emission_sphere_radius = 0.6

func _process(delta: float) -> void:
	if _flash > 0.0:
		_flash -= delta
		var k := clampf(_flash / 0.06, 0.0, 1.0)
		flash_light.light_energy = 4.0 * k * _flash_strength
		if _flash <= 0.0:
			flash_light.visible = false
			_flash_sprite.visible = false
	for i in TRACERS:
		if _tracer_life[i] > 0.0:
			_tracer_life[i] -= delta
			var t := _tracers[i]
			var a := clampf(_tracer_life[i] / 0.07, 0.0, 1.0)
			_alpha(t, a)
			if _tracer_life[i] <= 0.0:
				t.visible = false
	for i in POOLS:
		if _pools[i].visible:
			_pool_age[i] += delta
			var m := _pools[i]
			# (spreads out for a moment, then dries and fades after a while)
			var grow := clampf(_pool_age[i] / 0.8, 0.0, 1.0)
			m.scale = Vector3.ONE * float(m.get_meta("size", 1.0)) * (0.4 + 0.6 * grow)
			if _pool_age[i] > 40.0:
				var f := clampf((_pool_age[i] - 40.0) / 4.0, 0.0, 1.0)
				_alpha(m, 0.9 * (1.0 - f))
				if f >= 1.0:
					m.visible = false

var _flash_strength := 1.0

## A gunshot's flash at [pos] facing [dir] (lights up the street around the survivor).
func muzzle(pos: Vector3, dir: Vector3, strength := 1.0) -> void:
	_flash = 0.06
	_flash_strength = strength
	flash_light.global_position = pos + Vector3(0, 0.2, 0)
	flash_light.visible = true
	flash_light.light_energy = 4.0 * strength
	_flash_sprite.global_position = pos + dir * 0.15
	_flash_sprite.visible = true
	_flash_sprite.rotation = Vector3(0, 0, randf() * TAU)

func tracer(from: Vector3, to: Vector3) -> void:
	var length := from.distance_to(to)
	if length < 0.3:
		return
	var t := _tracers[_next_tracer]
	_tracer_life[_next_tracer] = 0.07
	_next_tracer = (_next_tracer + 1) % TRACERS
	t.visible = true
	t.global_transform = Transform3D(Basis.looking_at(to - from, Vector3.UP) * Basis.from_scale(Vector3(1, 1, length)), (from + to) * 0.5)
	_alpha(t, 1.0)

func blood(pos: Vector3, dir: Vector3, amount := 1.0) -> void:
	var b := _bursts[_next_burst]
	_next_burst = (_next_burst + 1) % BURSTS
	b.global_position = pos
	b.direction = (dir + Vector3(0, 0.8, 0)).normalized() if dir != Vector3.ZERO else Vector3.UP
	b.amount = int(clampf(10.0 * amount, 6.0, 28.0))
	b.restart()

## A pool of blood on the ground at [pos] (y is the ground).
func blood_pool(pos: Vector3, size := 1.0) -> void:
	var m := _pools[_next_pool]
	_pool_age[_next_pool] = 0.0
	_next_pool = (_next_pool + 1) % POOLS
	m.visible = true
	m.set_meta("size", size * randf_range(0.9, 1.6))
	m.global_position = pos + Vector3(0, 0.03 + randf() * 0.008, 0)
	m.rotation = Vector3(0, randf() * TAU, 0)
	(m.material_override as StandardMaterial3D).albedo_color = Color(0.3, 0.015, 0.015, 0.9)

## A scorch mark (after an explosion).
func scorch(pos: Vector3) -> void:
	blood_pool(pos, 3.2)
	var m := _pools[(_next_pool - 1 + POOLS) % POOLS]
	(m.material_override as StandardMaterial3D).albedo_color = Color(0.02, 0.02, 0.02, 0.85)

func sparks(pos: Vector3, normal: Vector3) -> void:
	var s := _sparks[_next_spark]
	_next_spark = (_next_spark + 1) % SPARKS
	s.global_position = pos
	s.direction = normal if normal != Vector3.ZERO else Vector3.UP
	s.restart()

func explosion(pos: Vector3) -> void:
	var group: Array = _booms[_next_boom]
	_next_boom = (_next_boom + 1) % BOOMS
	for p: CPUParticles3D in group:
		p.global_position = pos + Vector3(0, 0.6, 0)
		p.restart()
	_flash = 0.35
	_flash_strength = 3.0
	flash_light.omni_range = 16.0
	flash_light.global_position = pos + Vector3(0, 1.5, 0)
	flash_light.visible = true
	get_tree().create_timer(0.4).timeout.connect(func() -> void: flash_light.omni_range = 9.0)
	scorch(Vector3(pos.x, pos.y, pos.z))

## A bloater bursting: green muck and a green stain.
func toxic_burst(pos: Vector3) -> void:
	var t := _toxic[_next_toxic]
	_next_toxic = (_next_toxic + 1) % _toxic.size()
	t.global_position = pos + Vector3(0, 1.0, 0)
	t.restart()
	blood_pool(Vector3(pos.x, pos.y, pos.z), 2.6)
	var m := _pools[(_next_pool - 1 + POOLS) % POOLS]
	(m.material_override as StandardMaterial3D).albedo_color = Color(0.25, 0.45, 0.08, 0.85)
	_flash = 0.2
	_flash_strength = 1.6
	flash_light.light_color = Color(0.5, 1.0, 0.25)
	flash_light.global_position = pos + Vector3(0, 1.2, 0)
	flash_light.visible = true
	get_tree().create_timer(0.25).timeout.connect(func() -> void: flash_light.light_color = Color(1.0, 0.75, 0.4))

## A spent brass case flicked out of the gun's side.
func casing(pos: Vector3, side: Vector3) -> void:
	var c := _casings[_next_casing]
	_next_casing = (_next_casing + 1) % _casings.size()
	c.global_position = pos
	c.direction = (side + Vector3(0, 0.9, 0)).normalized()
	c.restart()

func heal_burst(pos: Vector3) -> void:
	_heal.global_position = pos + Vector3(0, 1.0, 0)
	_heal.restart()

## A column of smoke rising from a wreck (a few, the nearest ones matter little: they are cheap).
func smoke_column(pos: Vector3) -> void:
	if _smokes.size() >= 16:
		return
	var s := _particles(10, 5.0, Color(0.1, 0.1, 0.1, 0.5), 2.2, Vector3(0.6, 1.4, 0), 1.0, 20.0)
	s.one_shot = false
	s.explosiveness = 0.0
	s.global_position = pos
	s.emitting = true
	s.scale_amount_curve = _grow_curve()
	_smokes.append(s)

## Flames licking up from a burning wreck or a burnt-out floor.
func add_fire(pos: Vector3, size := 1.0) -> void:
	var at := pos + Vector3(0, 0.9, 0)
	var flames := _particles(int(36 * size), 0.95, Color(1.0, 0.55, 0.12, 0.95), 1.25 * size, Vector3(0, 3.6, 0), 1.7, 22.0, true)
	flames.one_shot = false
	flames.explosiveness = 0.0
	flames.emission_shape = CPUParticles3D.EMISSION_SHAPE_BOX
	flames.emission_box_extents = Vector3(0.85, 0.15, 0.55) * size
	var shrink := Curve.new()
	shrink.add_point(Vector2(0, 0.55))
	shrink.add_point(Vector2(0.3, 1.0))
	shrink.add_point(Vector2(1, 0.12))
	flames.scale_amount_curve = shrink
	var ramp := Gradient.new()
	ramp.offsets = PackedFloat32Array([0.0, 0.3, 0.7, 1.0])
	# (brighter than white at the core, so the glow makes the fire bloom)
	ramp.colors = PackedColorArray([Color(1.9, 1.3, 0.55, 0.9), Color(1.7, 0.62, 0.12, 0.85), Color(0.9, 0.22, 0.04, 0.55),
		Color(0.4, 0.08, 0.02, 0.0)])
	flames.color_ramp = ramp
	flames.global_position = at
	var embers := _particles(10, 2.4, Color(2.0, 1.0, 0.3), 0.08, Vector3(0.4, 1.4, 0.2), 2.6, 30.0, true)
	embers.one_shot = false
	embers.explosiveness = 0.0
	embers.global_position = at + Vector3(0, 0.5, 0)
	flames.emitting = false
	embers.emitting = false
	_fires.append([at, flames, embers])

## Lights the fires near [focus], puts out the far ones (they come back when the camera does).
func update_fires(focus: Vector3) -> void:
	for f: Array in _fires:
		var near := (f[0] as Vector3).distance_to(focus) < 48.0
		(f[1] as CPUParticles3D).emitting = near
		(f[2] as CPUParticles3D).emitting = near

## The fire nearest [focus] (for the flickering firelight), or INF.
func nearest_fire(focus: Vector3, within: float) -> Vector3:
	var best := Vector3.INF
	var best_d := within
	for f: Array in _fires:
		var d := (f[0] as Vector3).distance_to(focus)
		if d < best_d:
			best_d = d
			best = f[0]
	return best

func fire_positions() -> Array[Vector3]:
	var out: Array[Vector3] = []
	for f: Array in _fires:
		out.append(f[0])
	return out

# ---- Making the pieces ----

static func _alpha(m: MeshInstance3D, a: float) -> void:
	var mat := m.material_override as StandardMaterial3D
	var c := mat.albedo_color
	c.a = a
	mat.albedo_color = c

func _particles(count: int, life: float, color: Color, size: float, gravity: Vector3, speed: float, spread: float,
		glow := false) -> CPUParticles3D:
	var p := CPUParticles3D.new()
	p.emitting = false
	p.one_shot = true
	p.explosiveness = 0.95
	p.amount = count
	p.lifetime = life
	p.gravity = gravity
	p.initial_velocity_min = speed * 0.4
	p.initial_velocity_max = speed
	p.spread = spread
	p.direction = Vector3.UP
	p.scale_amount_min = 0.6
	p.scale_amount_max = 1.2
	p.damping_min = 1.0
	p.damping_max = 3.0
	var ramp := Gradient.new()
	ramp.set_color(0, color)
	ramp.set_color(1, Color(color.r, color.g, color.b, 0.0))
	p.color_ramp = ramp
	var q := QuadMesh.new()
	q.size = Vector2(size, size)
	p.mesh = q
	var mat := _additive(Color.WHITE, dot, true) if glow else StandardMaterial3D.new()
	if not glow:
		mat.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
		mat.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
		mat.albedo_texture = dot
		mat.billboard_mode = BaseMaterial3D.BILLBOARD_PARTICLES
		mat.vertex_color_use_as_albedo = true
	p.material_override = mat
	p.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(p)
	return p

func _additive(color: Color, tex: Texture2D, billboard: bool) -> StandardMaterial3D:
	var m := StandardMaterial3D.new()
	m.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	m.blend_mode = BaseMaterial3D.BLEND_MODE_ADD
	m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	m.albedo_color = color
	m.vertex_color_use_as_albedo = true
	if tex:
		m.albedo_texture = tex
	if billboard:
		m.billboard_mode = BaseMaterial3D.BILLBOARD_PARTICLES
	m.no_depth_test = false
	return m

func _grow_curve() -> Curve:
	var c := Curve.new()
	c.add_point(Vector2(0, 0.4))
	c.add_point(Vector2(1, 1.6))
	return c

static func _soft_dot() -> Texture2D:
	var g := Gradient.new()
	g.set_color(0, Color(1, 1, 1, 1))
	g.set_color(1, Color(1, 1, 1, 0))
	var t := GradientTexture2D.new()
	t.gradient = g
	t.fill = GradientTexture2D.FILL_RADIAL
	t.fill_from = Vector2(0.5, 0.5)
	t.fill_to = Vector2(1.0, 0.5)
	t.width = 64
	t.height = 64
	return t

## A splat: a soft, lumpy blob (made once).
static func _blob_texture() -> Texture2D:
	var size := 96
	var img := Image.create(size, size, false, Image.FORMAT_RGBA8)
	var rng := RandomNumberGenerator.new()
	rng.seed = 7
	var lobes: Array[Vector3] = []
	for k in 7:
		var a := rng.randf() * TAU
		var r := rng.randf_range(0.05, 0.28)
		lobes.append(Vector3(0.5 + cos(a) * r, 0.5 + sin(a) * r, rng.randf_range(0.1, 0.2)))
	lobes.append(Vector3(0.5, 0.5, 0.26))
	for y in size:
		for x in size:
			var u := (x + 0.5) / size
			var v := (y + 0.5) / size
			var f := 0.0
			for l in lobes:
				var d := Vector2(u - l.x, v - l.y).length() / l.z
				f += maxf(0.0, 1.0 - d * d)
			var a2 := clampf((f - 0.35) * 3.0, 0.0, 1.0)
			img.set_pixel(x, y, Color(1, 1, 1, a2))
	return ImageTexture.create_from_image(img)
