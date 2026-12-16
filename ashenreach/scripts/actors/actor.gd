class_name Actor
extends CharacterBody3D
## What the knight and every enemy share: a body (a capsule), health and poise (footing: break it and they stagger),
## a model, and the means to swing a weapon and be struck by one.

signal died(actor: Actor)

const GRAVITY := 22.0

var rig: Rig
var hp := 100.0
var max_hp := 100.0
var poise := 30.0
var max_poise := 30.0
var poise_regen_wait := 0.0
var dead := false
var radius := 0.45
var height := 1.8
var display_name := ""
## Who struck this swing already (each is struck once a swing, or once per window for spinning attacks).
var _struck := {}
var _blade_prev := PackedVector3Array()
var _blade_live := false

func make_body(r: float, h: float) -> void:
	radius = r
	height = h
	var shape := CapsuleShape3D.new()
	shape.radius = r
	shape.height = maxf(h, r * 2.0 + 0.01)
	var col := CollisionShape3D.new()
	col.shape = shape
	col.position.y = h * 0.5
	add_child(col)
	floor_snap_length = 0.6
	floor_max_angle = deg_to_rad(52.0)

func chest() -> Vector3:
	return global_position + Vector3.UP * height * 0.6

func forward() -> Vector3:
	var f := -global_transform.basis.z
	f.y = 0.0
	return f.normalized()

static func yaw_of(dir: Vector3) -> float:
	return atan2(-dir.x, -dir.z)

## Turns to face [dir] (flat), at most [rate] radians a second.
func turn_towards(dir: Vector3, rate: float, delta: float) -> void:
	dir.y = 0.0
	if dir.length_squared() < 0.0001:
		return
	var want := yaw_of(dir)
	var diff := wrapf(want - rotation.y, -PI, PI)
	rotation.y += clampf(diff, -rate * delta, rate * delta)

func face_now(dir: Vector3) -> void:
	dir.y = 0.0
	if dir.length_squared() > 0.0001:
		rotation.y = yaw_of(dir)

func apply_gravity(delta: float) -> void:
	if is_on_floor():
		velocity.y = minf(velocity.y, 0.0)
	else:
		velocity.y -= GRAVITY * delta

# ---- Swinging a weapon ----

## Starts a swing: nobody struck yet.
func swing_begin() -> void:
	_struck.clear()
	_blade_live = false

## During a swing's damaging window: tests the blade against [targets], returns those it newly struck. [multi]:
## the same target can be struck again after [again] seconds (spinning attacks).
func swing_test(targets: Array, multi := false, again := 0.45, extra_reach := 0.0) -> Array:
	var now := rig.blade()
	var out: Array = []
	if not _blade_live:
		_blade_prev = now
		_blade_live = true
	for t in targets:
		if t == null or not is_instance_valid(t) or t == self or t.dead:
			continue
		var key: int = t.get_instance_id()
		if _struck.has(key):
			if not multi or Pad.clock - float(_struck[key]) < again:
				continue
		if Combat.blade_touches(_blade_prev, now, t, extra_reach):
			_struck[key] = Pad.clock
			out.append(t)
	_blade_prev = now
	return out

## Out of the damaging window (the next window starts the blade fresh).
func swing_rest() -> void:
	_blade_live = false

# ---- Being struck (each kind of actor answers in its own way) ----

## [hit]: "damage", "poise", "from" (the attacker, an Actor or null), "pos" (where the blow came from),
## "parryable", "kind" ("light", "heavy", "bolt", "shock", "crit"). Returns what happened: "hit", "blocked",
## "parried", "dodged", "ignored".
func take_hit(_hit: Dictionary) -> String:
	return "ignored"
