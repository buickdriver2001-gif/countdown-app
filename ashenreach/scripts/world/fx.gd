class_name Fx
extends Node3D
## Particles: sparks off steel, bone chips and dust when blows land, a shock ring and dust when the ground is struck,
## a glow when the flask heals, and the slow embers rising from a shrine.

var _spark_mat: StandardMaterial3D
var _bone_mat: StandardMaterial3D
var _dust_mat: StandardMaterial3D
var _heal_mat: StandardMaterial3D
var _blood_mat: StandardMaterial3D
var _quad: QuadMesh
var _ring_mat: StandardMaterial3D

func _ready() -> void:
	_quad = QuadMesh.new()
	_quad.size = Vector2(0.06, 0.06)
	_spark_mat = _mat(Color(1.0, 0.75, 0.4), true)
	_bone_mat = _mat(Color(0.85, 0.82, 0.74), false)
	_dust_mat = _mat(Color(0.4, 0.36, 0.3, 0.55), false, true)
	_heal_mat = _mat(Color(1.0, 0.85, 0.45), true)
	_blood_mat = _mat(Color(0.35, 0.03, 0.03), false)
	_ring_mat = StandardMaterial3D.new()
	_ring_mat.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	_ring_mat.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	_ring_mat.albedo_color = Color(1.0, 0.6, 0.3, 0.5)
	_ring_mat.cull_mode = BaseMaterial3D.CULL_DISABLED

func _mat(c: Color, glow: bool, soft := false) -> StandardMaterial3D:
	var m := StandardMaterial3D.new()
	m.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	m.billboard_mode = BaseMaterial3D.BILLBOARD_PARTICLES
	m.vertex_color_use_as_albedo = true
	m.albedo_color = c
	if glow:
		m.albedo_color = Color(c.r * 2.2, c.g * 2.2, c.b * 2.2, 1.0)
	if soft or c.a < 1.0:
		m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	return m

func _burst(pos: Vector3, mat: Material, amount: int, speed: float, life: float, grav: float, size: float, spread := 180.0, dir := Vector3.UP) -> void:
	var p := CPUParticles3D.new()
	p.one_shot = true
	p.explosiveness = 0.95
	p.amount = maxi(1, amount)
	p.lifetime = life
	p.mesh = _quad
	p.material_override = mat
	p.direction = dir
	p.spread = spread
	p.initial_velocity_min = speed * 0.4
	p.initial_velocity_max = speed
	p.gravity = Vector3(0.0, -grav, 0.0)
	p.scale_amount_min = size * 0.5
	p.scale_amount_max = size
	var curve := Curve.new()
	curve.add_point(Vector2(0.0, 1.0))
	curve.add_point(Vector2(1.0, 0.0))
	p.scale_amount_curve = curve
	add_child(p)
	p.global_position = pos
	p.emitting = true
	get_tree().create_timer(life + 0.3).timeout.connect(p.queue_free)

func sparks(pos: Vector3, color: Color, amount := 18) -> void:
	var m := _spark_mat.duplicate() as StandardMaterial3D
	m.albedo_color = Color(color.r * 2.4, color.g * 2.4, color.b * 2.4)
	_burst(pos, m, amount, 6.5, 0.45, 9.0, 1.0)

func bone(pos: Vector3, from: Vector3) -> void:
	var dir := (pos - from)
	dir.y = 0.4
	_burst(pos, _bone_mat, 10, 4.0, 0.6, 12.0, 1.6, 50.0, dir.normalized())
	_burst(pos, _dust_mat, 6, 1.2, 0.8, 0.0, 5.0)

func blood(pos: Vector3, from: Vector3) -> void:
	var dir := (pos - from)
	dir.y = 0.3
	_burst(pos, _blood_mat, 12, 3.5, 0.5, 12.0, 1.4, 40.0, dir.normalized())

func heal(pos: Vector3) -> void:
	_burst(pos, _heal_mat, 26, 1.6, 1.0, -1.5, 1.4)

func dust(pos: Vector3, radius: float) -> void:
	_burst(pos + Vector3.UP * 0.2, _dust_mat, int(18 + radius * 6), radius * 2.2, 0.9, 0.5, 9.0, 90.0)

## A ring of force spreading over the ground from [pos] to [radius].
func ring(pos: Vector3, radius: float, color := Color(1.0, 0.6, 0.3)) -> void:
	var mi := MeshInstance3D.new()
	var torus := TorusMesh.new()
	torus.inner_radius = 0.82
	torus.outer_radius = 1.0
	torus.rings = 32
	torus.ring_segments = 6
	mi.mesh = torus
	var m := _ring_mat.duplicate() as StandardMaterial3D
	m.albedo_color = Color(color.r, color.g, color.b, 0.55)
	mi.material_override = m
	mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(mi)
	mi.global_position = pos + Vector3.UP * 0.15
	mi.scale = Vector3(0.3, 0.15, 0.3)
	var tw := create_tween()
	tw.set_parallel(true)
	tw.tween_property(mi, "scale", Vector3(radius, 0.4, radius), 0.38).set_ease(Tween.EASE_OUT).set_trans(Tween.TRANS_CUBIC)
	tw.tween_property(m, "albedo_color:a", 0.0, 0.45)
	tw.chain().tween_callback(mi.queue_free)
	dust(pos, radius * 0.6)

## A steady stream of embers rising (shrines, dropped embers, pickups): returns the emitter.
func embers(parent: Node3D, color: Color, amount := 24, height := 1.6, width := 0.4) -> CPUParticles3D:
	var p := CPUParticles3D.new()
	p.amount = amount
	p.lifetime = 2.4
	p.mesh = _quad
	var m := _mat(color, true)
	p.material_override = m
	p.emission_shape = CPUParticles3D.EMISSION_SHAPE_SPHERE
	p.emission_sphere_radius = width
	p.direction = Vector3.UP
	p.spread = 15.0
	p.initial_velocity_min = height * 0.25
	p.initial_velocity_max = height * 0.55
	p.gravity = Vector3(0.0, 0.15, 0.0)
	p.scale_amount_min = 0.6
	p.scale_amount_max = 1.3
	var curve := Curve.new()
	curve.add_point(Vector2(0.0, 0.0))
	curve.add_point(Vector2(0.2, 1.0))
	curve.add_point(Vector2(1.0, 0.0))
	p.scale_amount_curve = curve
	parent.add_child(p)
	return p
