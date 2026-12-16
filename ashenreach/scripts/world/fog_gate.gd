class_name FogGate
extends Node3D
## A wall of grey fog across the way into the keep. Walk through it and it seals behind you until the warden falls.

var world: Node
var sealed := false
var _wall: MeshInstance3D
var _body: StaticBody3D
var _mat: ShaderMaterial
var interact_range := 3.2
var width := 7.0

func setup(w: Node, gate_width: float) -> void:
	world = w
	width = gate_width
	_mat = ShaderMaterial.new()
	_mat.shader = load("res://shaders/fog_wall.gdshader")
	_wall = MeshInstance3D.new()
	var q := QuadMesh.new()
	q.size = Vector2(width, 6.5)
	_wall.mesh = q
	_wall.material_override = _mat
	_wall.position = Vector3(0.0, 3.1, 0.0)
	_wall.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(_wall)
	_body = StaticBody3D.new()
	# (its own layer: the knight and the dead are stopped by it, the camera is not)
	_body.collision_layer = 16
	var shape := BoxShape3D.new()
	shape.size = Vector3(width, 7.0, 0.6)
	var col := CollisionShape3D.new()
	col.shape = shape
	col.position = Vector3(0.0, 3.5, 0.0)
	_body.add_child(col)
	add_child(_body)

func open_for_good() -> void:
	visible = false
	_body.collision_layer = 0
	sealed = false

func interact_label() -> String:
	return "" if sealed or not visible else "Pass through the fog"

func interact_pos() -> Vector3:
	return global_position

func interact(p: Player) -> void:
	if sealed or not visible:
		return
	# Walk through to the far side
	var through := -global_transform.basis.z
	p.global_position = global_position + through * 1.8 + Vector3.UP * 0.2
	p.face_now(through)
	p.busy("Walking_A", 1.0)
	sealed = true
	Sfx.play("gate", global_position, 0.0)
	world.enter_boss_arena()
