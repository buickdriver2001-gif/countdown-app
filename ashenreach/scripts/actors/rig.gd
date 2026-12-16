class_name Rig
extends Node3D
## A KayKit character: its model, skeleton and animations, the weapon and shield in its hands, where its blade is,
## and a flash of light when it's struck.

## Animations that repeat (the rest play once).
const LOOPS := ["Idle", "Idle_B", "Idle_Combat", "2H_Melee_Idle", "Unarmed_Idle", "Walking_A", "Walking_B", "Walking_C",
	"Walking_D_Skeletons", "Walking_Backwards", "Running_A", "Running_B", "Running_C", "Running_Strafe_Left",
	"Running_Strafe_Right", "Blocking", "Sit_Floor_Idle", "Lie_Idle", "1H_Ranged_Aiming", "2H_Ranged_Aiming",
	"Spellcasting", "Jump_Idle", "Sit_Chair_Idle"]

var model: Node3D
var anim: AnimationPlayer
var skel: Skeleton3D
var hand_r: BoneAttachment3D
var hand_l: BoneAttachment3D
var weapon_node: Node3D
var weapon_mesh: MeshInstance3D
var shield_node: Node3D
var current := ""
var _blade_base := Vector3.ZERO
var _blade_tip := Vector3.ZERO
var _materials: Array[StandardMaterial3D] = []
var _flash := 0.0
var _glint := 0.0
var _glint_color := Color(1.0, 0.55, 0.2)
var _weapon_mats: Array[StandardMaterial3D] = []

## Loads the model [model_name] at [scale_k], tinted [tint] (white: as it comes).
func setup(model_name: String, scale_k: float, tint := Color.WHITE) -> void:
	var scene: PackedScene = load("res://assets/characters/%s.glb" % model_name)
	model = scene.instantiate()
	# (KayKit characters face +Z; in the game, forward is -Z)
	model.rotation.y = PI
	model.scale = Vector3.ONE * scale_k
	add_child(model)
	anim = model.find_child("AnimationPlayer", true, false)
	skel = model.find_child("Skeleton3D", true, false)
	hand_r = model.find_child("handslot_r", true, false)
	hand_l = model.find_child("handslot_l", true, false)
	if hand_r == null:
		hand_r = _attachment("handslot.r", "handslot_r")
	if hand_l == null:
		hand_l = _attachment("handslot.l", "handslot_l")
	# The weapons and shields the model comes holding are hidden: the game puts its own in their hands
	for slot in [hand_r, hand_l]:
		if slot:
			for c in slot.get_children():
				if c is MeshInstance3D:
					c.visible = false
	if anim:
		for n in LOOPS:
			if anim.has_animation(n):
				anim.get_animation(n).loop_mode = Animation.LOOP_LINEAR
	# Each character gets its own copy of its material, to tint and to flash when struck
	for mi in _meshes(model):
		if not mi.visible:
			continue
		for i in mi.get_surface_override_material_count():
			var m := mi.get_active_material(i)
			if m is StandardMaterial3D:
				var copy: StandardMaterial3D = m.duplicate()
				copy.albedo_color = copy.albedo_color * tint
				copy.emission_enabled = true
				copy.emission = Color(0, 0, 0)
				mi.set_surface_override_material(i, copy)
				_materials.append(copy)

func _attachment(bone: String, node_name: String) -> BoneAttachment3D:
	if skel == null or skel.find_bone(bone) < 0:
		return null
	var a := BoneAttachment3D.new()
	a.name = node_name
	a.bone_name = bone
	skel.add_child(a)
	return a

static func _meshes(n: Node) -> Array[MeshInstance3D]:
	var out: Array[MeshInstance3D] = []
	if n is MeshInstance3D:
		out.append(n)
	for c in n.get_children():
		out.append_array(_meshes(c))
	return out

func _weapon_scene(model_name: String) -> Node3D:
	var scene: PackedScene = load("res://assets/weapons/%s.gltf" % model_name)
	return scene.instantiate()

## Puts the weapon [model_name] in the right hand ("" for none).
func set_weapon(model_name: String, scale_k := 1.0) -> void:
	if weapon_node:
		weapon_node.queue_free()
		weapon_node = null
		weapon_mesh = null
	_weapon_mats.clear()
	if model_name == "" or hand_r == null:
		return
	weapon_node = _weapon_scene(model_name)
	weapon_node.scale = Vector3.ONE * scale_k
	hand_r.add_child(weapon_node)
	var ms := _meshes(weapon_node)
	if ms.is_empty():
		return
	weapon_mesh = ms[0]
	var bb := weapon_mesh.get_aabb()
	# The whole weapon, grip to tip, runs up its Y axis
	_blade_base = Vector3(0.0, bb.position.y + bb.size.y * 0.12, 0.0)
	_blade_tip = Vector3(0.0, bb.end.y, 0.0)
	for i in weapon_mesh.get_surface_override_material_count():
		var m := weapon_mesh.get_active_material(i)
		if m is StandardMaterial3D:
			var copy: StandardMaterial3D = m.duplicate()
			copy.emission_enabled = true
			copy.emission = Color(0, 0, 0)
			weapon_mesh.set_surface_override_material(i, copy)
			_weapon_mats.append(copy)

## Puts the shield [model_name] on the left arm ("" for none).
func set_shield(model_name: String, scale_k := 1.0) -> void:
	if shield_node:
		shield_node.queue_free()
		shield_node = null
	if model_name == "" or hand_l == null:
		return
	shield_node = _weapon_scene(model_name)
	shield_node.scale = Vector3.ONE * scale_k
	hand_l.add_child(shield_node)

## The weapon from grip to tip, in the world: [base, tip].
func blade() -> PackedVector3Array:
	if weapon_mesh == null or not is_instance_valid(weapon_mesh):
		var p := global_position + Vector3.UP
		return PackedVector3Array([p, p])
	var xf := weapon_mesh.global_transform
	return PackedVector3Array([xf * _blade_base, xf * _blade_tip])

## Where the weapon's point is (a crossbow's bolt leaves from here).
func muzzle() -> Vector3:
	if weapon_mesh == null:
		return global_position + Vector3.UP * 1.2
	var bb := weapon_mesh.get_aabb()
	return weapon_mesh.global_transform * Vector3(0.0, bb.get_center().y, bb.end.z)

func has(anim_name: String) -> bool:
	return anim != null and anim.has_animation(anim_name)

## Plays [anim_name], blending from the last over [blend] seconds, at [speed]. [restart] plays it from the start even if
## it's already playing.
func play(anim_name: String, blend := 0.15, speed := 1.0, restart := false) -> void:
	if anim == null or not anim.has_animation(anim_name):
		return
	anim.speed_scale = speed
	if anim_name == current and anim.is_playing() and not restart:
		return
	if anim_name == current and restart:
		anim.play(anim_name, blend)
		anim.seek(0.0, true)
	else:
		anim.play(anim_name, blend)
	current = anim_name

func set_speed(speed: float) -> void:
	if anim:
		anim.speed_scale = speed

## How far into the current animation (in the animation's own seconds).
func pos() -> float:
	return anim.current_animation_position if anim and anim.is_playing() else (length() if anim else 0.0)

func length() -> float:
	if anim == null or current == "" or not anim.has_animation(current):
		return 0.0
	return anim.get_animation(current).length

func done() -> bool:
	return anim == null or not anim.is_playing() or anim.current_animation != current

## A flash of light over the body (struck).
func flash(amount := 1.0) -> void:
	_flash = maxf(_flash, amount)

## The blade glints (a telegraph): [color], fading over a moment.
func glint(color := Color(1.0, 0.55, 0.2), amount := 1.0) -> void:
	_glint = maxf(_glint, amount)
	_glint_color = color

## A steady glow on the weapon (the boss's fire): 0 for none.
var weapon_glow := 0.0
var weapon_glow_color := Color(1.0, 0.35, 0.08)

func _process(delta: float) -> void:
	if _flash > 0.0:
		_flash = maxf(0.0, _flash - delta * 5.0)
		var c := Color(1.0, 0.85, 0.75) * (_flash * 0.6)
		for m in _materials:
			m.emission = c
	if _glint > 0.0 or weapon_glow > 0.0:
		_glint = maxf(0.0, _glint - delta * 2.2)
		var e := _glint_color * (_glint * 3.0) + weapon_glow_color * weapon_glow
		for m in _weapon_mats:
			m.emission = e
			m.emission_energy_multiplier = 1.0
