class_name CameraRig
extends Node3D
## The third-person camera: it follows the knight smoothly, turns with the right side of the screen, keeps out of
## walls and trees, frames the locked-on foe, and shakes when blows land.

var player: Player
var yaw := 0.0
var pitch := -0.28
var spring: SpringArm3D
var cam: Camera3D
var _shake := 0.0
var _base_len := 4.6

func setup(p: Player) -> void:
	player = p
	top_level = true
	spring = SpringArm3D.new()
	spring.spring_length = _base_len
	spring.collision_mask = 1
	spring.margin = 0.3
	var ball := SphereShape3D.new()
	ball.radius = 0.22
	spring.shape = ball
	add_child(spring)
	spring.add_excluded_object(p.get_rid())
	cam = Camera3D.new()
	cam.fov = 64.0
	cam.near = 0.1
	cam.far = 700.0
	spring.add_child(cam)
	cam.current = true
	yaw = p.rotation.y
	global_position = p.global_position + Vector3.UP * 1.5

func shake(amount: float) -> void:
	_shake = maxf(_shake, amount)

## Puts the camera straight behind the knight (on waking).
func snap_behind() -> void:
	yaw = player.rotation.y
	pitch = -0.28
	global_position = player.global_position + Vector3.UP * 1.5

func _process(delta: float) -> void:
	if player == null:
		return
	var sens := float(GameState.settings.get("look_sens", 1.0))
	var inv := -1.0 if bool(GameState.settings.get("invert_y", false)) else 1.0
	var l := Pad.take_look()
	var locked := player.lock_target != null and is_instance_valid(player.lock_target)
	if not locked:
		yaw -= deg_to_rad(l.x) * sens
		pitch -= deg_to_rad(l.y) * sens * inv
	pitch = clampf(pitch, -1.15, 0.6)
	var pivot := player.global_position + Vector3.UP * 1.45
	if locked:
		var t := player.lock_target
		var to := t.chest() - pivot
		var flat := Vector3(to.x, 0.0, to.z)
		if flat.length() > 0.5:
			var want_yaw := atan2(-flat.x, -flat.z)
			yaw = lerp_angle(yaw, want_yaw, 1.0 - exp(-7.0 * delta))
			var want_pitch := clampf(atan2(to.y, flat.length()) - 0.22, -0.7, 0.35)
			pitch = lerpf(pitch, want_pitch, 1.0 - exp(-5.0 * delta))
	elif player.state == "move" and Pad.move.length() > 0.2 and l == Vector2.ZERO:
		# Drifts gently behind you as you run sideways, as these games do
		var side := Pad.move.x
		yaw -= side * 0.45 * delta
	global_position = global_position.lerp(pivot, 1.0 - exp(-16.0 * delta))
	rotation = Vector3(pitch, yaw, 0.0)
	spring.spring_length = _base_len * float(GameState.settings.get("camera_distance", 1.0)) * (1.25 if player.lock_target and player.lock_target.height > 3.5 else 1.0)
	# (with a wall right behind, the camera comes in close: the knight is hidden rather than filling the view)
	if player.rig:
		player.rig.visible = spring.get_hit_length() > 0.95
	_shake = maxf(0.0, _shake - delta * 2.4)
	if _shake > 0.0:
		var s := _shake * _shake * 0.35
		cam.h_offset = randf_range(-s, s)
		cam.v_offset = randf_range(-s, s)
	else:
		cam.h_offset = 0.0
		cam.v_offset = 0.0
