class_name Shrine
extends Node3D
## An ember shrine: a bonfire to rest at. Resting heals you, refills your flasks, brings the slain back to their posts,
## lets you spend embers to grow stronger and change your gear, and makes this where you wake if you fall.

var id := ""
var title := ""
var world: Node
var lit := false
var _fire_lit: Node3D
var _fire_cold: Node3D
var _light: OmniLight3D
var _embers: CPUParticles3D
var interact_range := 2.6

func setup(w: Node, shrine_id: String, shrine_title: String) -> void:
	world = w
	id = shrine_id
	title = shrine_title
	var lit_mesh: Mesh = load("res://assets/village/Bonfire_Lit.obj")
	var cold_mesh: Mesh = load("res://assets/village/Bonfire.obj")
	_fire_lit = _mesh_node(lit_mesh, 1.3)
	_fire_cold = _mesh_node(cold_mesh, 1.3)
	add_child(_fire_lit)
	add_child(_fire_cold)
	var stone: PackedScene = load("res://assets/graveyard/shrine_candles.gltf")
	var s: Node3D = stone.instantiate()
	s.position = Vector3(0.0, 0.0, -2.2)
	s.scale = Vector3.ONE * 1.3
	add_child(s)
	_light = OmniLight3D.new()
	_light.light_color = Color(1.0, 0.62, 0.3)
	_light.omni_range = 9.0
	_light.light_energy = 2.2
	_light.position = Vector3(0.0, 1.0, 0.0)
	_light.shadow_enabled = false
	add_child(_light)
	_embers = world.fx.embers(self, Color(1.0, 0.55, 0.2), 30, 2.2, 0.35)
	_embers.position = Vector3(0.0, 0.5, 0.0)
	set_lit(GameState.shrines_lit.has(id))

static func _mesh_node(m: Mesh, k: float) -> MeshInstance3D:
	var mi := MeshInstance3D.new()
	mi.mesh = m
	mi.scale = Vector3.ONE * k
	return mi

func set_lit(on: bool) -> void:
	lit = on
	_fire_lit.visible = on
	_fire_cold.visible = not on
	_light.visible = on
	_embers.emitting = on

func _process(_delta: float) -> void:
	if lit:
		_light.light_energy = 2.0 + sin(Time.get_ticks_msec() * 0.013) * 0.25 + sin(Time.get_ticks_msec() * 0.031) * 0.15

func interact_label() -> String:
	return "Rest" if lit else "Kindle the shrine"

func interact_pos() -> Vector3:
	return global_position

func interact(p: Player) -> void:
	if not lit:
		set_lit(true)
		if not GameState.shrines_lit.has(id):
			GameState.shrines_lit.append(id)
		Sfx.play("rest", global_position, 0.0)
		world.banner("SHRINE KINDLED", title)
	world.rest_at(self, p)

## Where you wake: a step in front of the fire.
func wake_point() -> Vector3:
	return global_position + global_transform.basis.z * 2.2
