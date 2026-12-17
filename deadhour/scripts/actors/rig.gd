class_name Rig
extends Node3D
## One body from the shared mannequin, for the survivor and every zombie: dressed by the people shader and
## animated by name. The mannequin faces +Z, so whoever owns the rig turns it with [method face].

const MODEL := "res://assets/people/people.glb"
const SHADER := preload("res://shaders/person.gdshader")
## Animations that repeat (their names are kept plain in the model, so the importer leaves them alone).
const LOOPING := ["Idle", "Walk", "Jog_Fwd", "Jog_Bwd", "Jog_Left", "Jog_Right", "Sprint", "Pistol_Idle",
	"Pistol_Aim_Neutral", "Crawl_Fwd", "Idle_LookAround", "Zombie_Idle", "Zombie_Walk_Fwd", "Zombie_Run_Fwd", "Bandage"]
## Bones of the upper body (for aiming and shooting while the legs run).
const UPPER := ["spine", "neck", "head", "clavicle", "upperarm", "lowerarm", "hand", "thumb", "index", "middle", "ring",
	"pinky"]

const SKINS := [Color(0.94, 0.78, 0.66), Color(0.84, 0.64, 0.5), Color(0.68, 0.48, 0.34), Color(0.5, 0.34, 0.24),
	Color(0.34, 0.23, 0.16)]
const HAIRS := [Color(0.08, 0.06, 0.05), Color(0.2, 0.12, 0.07), Color(0.42, 0.28, 0.14), Color(0.62, 0.5, 0.3),
	Color(0.5, 0.5, 0.5), Color(0.3, 0.1, 0.05)]

static var _looped := false

var model: Node3D
var skeleton: Skeleton3D
var player: AnimationPlayer
var material: ShaderMaterial
var meshes: Array[MeshInstance3D] = []
var current := ""

func _init() -> void:
	model = MeshKit.instance(MODEL)
	add_child(model)
	skeleton = _first(model, "Skeleton3D") as Skeleton3D
	player = _first(model, "AnimationPlayer") as AnimationPlayer
	material = ShaderMaterial.new()
	material.shader = SHADER
	material.set_shader_parameter("seed", randf() * 100.0)
	meshes = MeshKit.meshes_in(model)
	for m in meshes:
		m.material_override = material
	if player and not _looped:
		_looped = true
		for anim_name: String in LOOPING:
			if player.has_animation(anim_name):
				player.get_animation(anim_name).loop_mode = Animation.LOOP_LINEAR

static func _first(n: Node, cls: String) -> Node:
	if n.is_class(cls):
		return n
	for c in n.get_children():
		var f := _first(c, cls)
		if f:
			return f
	return null

## Sets the clothes and skin: keys skin, hair, top, sleeves, trousers, shoes, hands (Colors), rot, blood (0..1).
func dress(outfit: Dictionary) -> void:
	for key: String in ["skin", "hair", "top", "sleeve", "trouser", "shoe", "hand"]:
		if outfit.has(key):
			var c: Color = outfit[key]
			material.set_shader_parameter(key + "_color", Vector3(c.r, c.g, c.b))
	material.set_shader_parameter("rot", float(outfit.get("rot", 0.0)))
	material.set_shader_parameter("blood", float(outfit.get("blood", 0.0)))

func set_param(key: String, value: float) -> void:
	material.set_shader_parameter(key, value)

func set_shadows(on: bool) -> void:
	for m in meshes:
		m.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_ON if on else GeometryInstance3D.SHADOW_CASTING_SETTING_OFF

## Plays a looping or held animation, blending from the last one (does nothing if it is already playing).
func play(anim_name: String, blend := 0.2, speed := 1.0) -> void:
	if player == null:
		return
	if current == anim_name and player.is_playing():
		player.speed_scale = speed
		return
	current = anim_name
	player.speed_scale = speed
	player.play(anim_name, blend)

## Plays an animation from its start even if it is the current one (attacks, hits, deaths).
func play_again(anim_name: String, blend := 0.1, speed := 1.0) -> void:
	if player == null:
		return
	current = anim_name
	player.speed_scale = speed
	player.play(anim_name, blend)
	player.seek(0.0, true)

func length_of(anim_name: String) -> float:
	return player.get_animation(anim_name).length if player and player.has_animation(anim_name) else 1.0

## Where a bone is in the world.
func bone_position(bone: String) -> Vector3:
	if skeleton == null:
		return global_position
	var i := skeleton.find_bone(bone)
	if i < 0:
		return global_position
	return skeleton.global_transform * skeleton.get_bone_global_pose(i).origin

## Track paths of [anim_name] that move the upper body (for filtering blends).
func upper_tracks(anim_name: String) -> Array[NodePath]:
	var out: Array[NodePath] = []
	if player == null or not player.has_animation(anim_name):
		return out
	var anim := player.get_animation(anim_name)
	for t in anim.get_track_count():
		var path := anim.track_get_path(t)
		var bone := String(path.get_concatenated_subnames()).to_lower()
		for u: String in UPPER:
			if bone.begins_with(u):
				out.append(path)
				break
	return out

# ---- Outfits ----

static func survivor_outfit() -> Dictionary:
	return {"skin": SKINS[1], "hair": HAIRS[1], "top": Color(0.24, 0.27, 0.17), "sleeve": Color(0.24, 0.27, 0.17),
		"trouser": Color(0.11, 0.13, 0.19), "shoe": Color(0.24, 0.15, 0.08), "hand": Color(0.06, 0.06, 0.06)}

## A dead city dweller: office workers, police, nurses, builders, joggers, anyone.
static func zombie_outfit(rng: RandomNumberGenerator, kind: String) -> Dictionary:
	var skin: Color = SKINS[rng.randi_range(0, SKINS.size() - 1)]
	var o := {"skin": skin, "hand": skin, "hair": HAIRS[rng.randi_range(0, HAIRS.size() - 1)],
		"rot": rng.randf_range(0.75, 1.0), "blood": rng.randf_range(0.2, 0.7)}
	var shirts := [Color(0.55, 0.12, 0.1), Color(0.15, 0.25, 0.45), Color(0.6, 0.55, 0.42), Color(0.2, 0.35, 0.22),
		Color(0.42, 0.42, 0.45), Color(0.62, 0.45, 0.15), Color(0.32, 0.2, 0.38), Color(0.75, 0.72, 0.66)]
	var trousers := [Color(0.12, 0.15, 0.25), Color(0.2, 0.2, 0.22), Color(0.36, 0.3, 0.22), Color(0.1, 0.1, 0.1)]
	var style := rng.randi_range(0, 9)
	if kind == "brute" or kind == "bloater":
		style = 10
	elif kind == "runner":
		style = 11
	match style:
		0, 1:  # office
			var s: Color = [Color(0.85, 0.85, 0.82), Color(0.62, 0.72, 0.85)][rng.randi_range(0, 1)]
			o.merge({"top": s, "sleeve": s, "trouser": Color(0.14, 0.14, 0.16), "shoe": Color(0.05, 0.05, 0.05)}, true)
		2:  # police
			o.merge({"top": Color(0.1, 0.14, 0.26), "sleeve": Color(0.1, 0.14, 0.26), "trouser": Color(0.08, 0.1, 0.18),
				"shoe": Color(0.04, 0.04, 0.04)}, true)
		3:  # hospital
			o.merge({"top": Color(0.55, 0.72, 0.75), "sleeve": skin, "trouser": Color(0.55, 0.72, 0.75),
				"shoe": Color(0.8, 0.8, 0.8)}, true)
		4:  # builder
			o.merge({"top": Color(0.9, 0.42, 0.05), "sleeve": Color(0.9, 0.42, 0.05), "trouser": Color(0.2, 0.22, 0.3),
				"shoe": Color(0.28, 0.18, 0.08)}, true)
		10:  # a big man in a vest
			o.merge({"top": Color(0.18, 0.18, 0.18), "sleeve": skin, "trouser": Color(0.27, 0.27, 0.2),
				"shoe": Color(0.1, 0.08, 0.06), "blood": 0.85}, true)
		11:  # out jogging
			var s2: Color = [Color(0.85, 0.2, 0.3), Color(0.2, 0.6, 0.8), Color(0.9, 0.85, 0.2)][rng.randi_range(0, 2)]
			o.merge({"top": s2, "sleeve": skin, "trouser": Color(0.08, 0.08, 0.1), "shoe": Color(0.85, 0.85, 0.85)}, true)
		_:  # anyone
			var s3: Color = shirts[rng.randi_range(0, shirts.size() - 1)]
			o.merge({"top": s3, "sleeve": s3 if rng.randf() < 0.6 else skin,
				"trouser": trousers[rng.randi_range(0, trousers.size() - 1)],
				"shoe": [Color(0.08, 0.06, 0.05), Color(0.8, 0.8, 0.78), Color(0.35, 0.22, 0.12)][rng.randi_range(0, 2)]}, true)
	return o
