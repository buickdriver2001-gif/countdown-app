class_name Combat
extends RefCounted
## Where blades meet bodies: a weapon is a line from grip to tip, a body is a capsule, and a swing is tested between
## where the blade was last frame and where it is now, so a fast swing can't pass through without touching.

const BLADE_RADIUS := 0.14

## The least distance between the segments p1-q1 and p2-q2.
static func seg_dist(p1: Vector3, q1: Vector3, p2: Vector3, q2: Vector3) -> float:
	var d1 := q1 - p1
	var d2 := q2 - p2
	var r := p1 - p2
	var a := d1.dot(d1)
	var e := d2.dot(d2)
	var f := d2.dot(r)
	var s := 0.0
	var t := 0.0
	if a <= 1e-8 and e <= 1e-8:
		return r.length()
	if a <= 1e-8:
		t = clampf(f / e, 0.0, 1.0)
	else:
		var c := d1.dot(r)
		if e <= 1e-8:
			s = clampf(-c / a, 0.0, 1.0)
		else:
			var b := d1.dot(d2)
			var denom := a * e - b * b
			s = clampf((b * f - c * e) / denom, 0.0, 1.0) if absf(denom) > 1e-9 else 0.0
			t = (b * s + f) / e
			if t < 0.0:
				t = 0.0
				s = clampf(-c / a, 0.0, 1.0)
			elif t > 1.0:
				t = 1.0
				s = clampf((b - c) / a, 0.0, 1.0)
	return ((p1 + d1 * s) - (p2 + d2 * t)).length()

## Whether a blade moving from [prev] to [now] (each [grip, tip]) touched [target]'s body.
static func blade_touches(prev: PackedVector3Array, now: PackedVector3Array, target: Actor, extra := 0.0) -> bool:
	var a := target.global_position + Vector3.UP * target.radius
	var b := target.global_position + Vector3.UP * maxf(target.radius, target.height - target.radius)
	var reach := target.radius + BLADE_RADIUS + extra
	for k in 4:
		var t := k / 3.0
		var g := prev[0].lerp(now[0], t)
		var p := prev[1].lerp(now[1], t)
		if seg_dist(g, p, a, b) < reach:
			return true
	return false

## Whether [point] is in front of [actor] (within [half_angle] radians of where it faces).
static func in_front(actor: Node3D, point: Vector3, half_angle: float) -> bool:
	var to := point - actor.global_position
	to.y = 0.0
	if to.length_squared() < 0.0001:
		return true
	var fwd := -actor.global_transform.basis.z
	fwd.y = 0.0
	return fwd.normalized().angle_to(to.normalized()) <= half_angle
