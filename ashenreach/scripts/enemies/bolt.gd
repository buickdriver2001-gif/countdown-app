class_name Bolt
extends Node3D
## A crossbow bolt in flight: it can be rolled through, blocked or dodged, and sticks where it lands.

var vel := Vector3.ZERO
var damage := 40.0
var shooter: Node = null
var target: Actor = null
var world: Node
var life := 3.0
var stuck := false

func launch(w: Node, from: Vector3, at: Actor, dmg: float, src: Node) -> void:
	world = w
	shooter = src
	target = at
	damage = dmg
	global_position = from
	# Aimed where the target will be (a little), at its chest
	var aim := at.chest() + Vector3(at.velocity.x, 0.0, at.velocity.z) * 0.25
	var d := aim - from
	var t := d.length() / 30.0
	vel = d / maxf(0.05, t) + Vector3.UP * 0.5 * 4.0 * t
	var scene: PackedScene = load("res://assets/weapons/Skeleton_Arrow.gltf")
	var m: Node3D = scene.instantiate()
	m.scale = Vector3.ONE * 0.9
	m.rotation.x = -PI / 2.0
	add_child(m)
	_orient()

func _orient() -> void:
	if vel.length_squared() > 0.01:
		look_at(global_position + vel, Vector3.UP if absf(vel.normalized().y) < 0.98 else Vector3.FORWARD)

func _physics_process(delta: float) -> void:
	life -= delta
	if life <= 0.0:
		queue_free()
		return
	if stuck:
		return
	var from := global_position
	vel.y -= 4.0 * delta
	var to := from + vel * delta
	# Into the knight?
	if target and is_instance_valid(target) and not target.dead:
		var a := target.global_position + Vector3.UP * target.radius
		var b := target.global_position + Vector3.UP * (target.height - target.radius)
		if Combat.seg_dist(from, to, a, b) < target.radius + 0.06:
			var res: String = target.take_hit({"damage": damage, "poise": 14.0, "from": shooter, "pos": from, "kind": "bolt", "parryable": false})
			if res != "dodged":
				if res == "blocked":
					Sfx.play("clash", to, -4.0, 1.3)
				queue_free()
				return
	# Into the ground, a tree, a wall?
	var space := get_world_3d().direct_space_state
	var q := PhysicsRayQueryParameters3D.create(from, to, 1)
	var hit := space.intersect_ray(q)
	if not hit.is_empty():
		global_position = hit["position"]
		stuck = true
		life = 6.0
		return
	global_position = to
	_orient()
