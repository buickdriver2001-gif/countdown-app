class_name Zombie
extends Node3D
## One of the dead. The horde moves them all (down the shared flow field, apart from each other) and asks each to
## think once a frame: shamble about, notice the survivor, chase, claw, flinch when shot, climb onto the roof,
## fall, and after a while sink away so the body can be used again.

enum { IDLE, WANDER, CHASE, ATTACK, STAGGER, RISE, CLIMB, DEAD }

const NOTICE := 17.0
const REACH := 1.05

var rig: Rig
var kind := "walker"
var info: Dictionary = {}
var hp := 30.0
var max_hp := 30.0
var dmg := 8.0
var state: int = IDLE
var timer := 0.0
var attack_cool := 0.0
var struck := false
var speed := 1.5
var radius := 0.42
var size := 1.0
var nav: Nav
var alive := false
var in_use := false
var heading := Vector3(0, 0, 1)
## Shove from shots and explosions (decays).
var shove := Vector3.ZERO
## Push from neighbours (worked out by the horde each frame).
var sep := Vector3.ZERO
var wander_to := Vector3.ZERO
var burning := 0.0
var flash := 0.0
var has_fuse := false
var fuse_marker: Node3D
var climb_from := Vector3.ZERO
var climb_to := Vector3.ZERO
var ground_y := 0.0
var groan_cool := 0.0
var jitter := 1.0
var killed_by := ""
var shown := true

func _init() -> void:
	rig = Rig.new()
	add_child(rig)
	visible = false

func spawn(kind_id: String, pos: Vector3, field: Nav, first_state: int, rng: RandomNumberGenerator, toughness: float) -> void:
	kind = kind_id
	info = Data.ZOMBIES[kind]
	max_hp = float(info["hp"]) * toughness
	hp = max_hp
	dmg = float(info["dmg"]) * (1.0 + (toughness - 1.0) * 0.6)
	jitter = rng.randf_range(0.88, 1.12)
	speed = float(info["speed"]) * jitter
	size = float(info["scale"]) * rng.randf_range(0.95, 1.05)
	radius = (0.3 if kind == "crawler" else 0.42) * size
	nav = field
	ground_y = pos.y
	global_position = pos
	scale = Vector3.ONE * size
	rig.dress(Rig.zombie_outfit(rng, kind))
	rig.set_param("toxic", 1.0 if kind == "bloater" else 0.0)
	rig.set_param("swell", 0.0)
	rig.set_param("fade", 0.0)
	rig.set_param("burn", 0.0)
	rig.set_param("flash", 0.0)
	rig.position = Vector3.ZERO
	shove = Vector3.ZERO
	sep = Vector3.ZERO
	burning = 0.0
	flash = 0.0
	attack_cool = rng.randf_range(0.2, 0.8)
	groan_cool = rng.randf_range(1.0, 6.0)
	killed_by = ""
	has_fuse = false
	alive = true
	in_use = true
	visible = true
	shown = true
	rig.player.active = true
	var a := rng.randf() * TAU
	heading = Vector3(cos(a), 0, sin(a))
	rotation.y = atan2(heading.x, heading.z)
	wander_to = pos
	set_state(first_state)

func set_state(s: int) -> void:
	state = s
	timer = 0.0
	match s:
		IDLE:
			rig.play("Zombie_Idle", 0.3, jitter)
		WANDER:
			rig.play("Crawl_Fwd" if kind == "crawler" else "Zombie_Walk_Fwd", 0.3, 0.8 * jitter)
		CHASE:
			rig.play(String(info["walk"]), 0.25, float(info["anim_speed"]) * jitter)
		ATTACK:
			struck = false
			if kind == "bloater":
				# (it doesn't bite: it swells up and bursts)
				rig.play_again("Zombie_Idle", 0.1, 2.0)
				Sfx.play("groan", global_position, 2.0, 0.55)
				return
			var swing := "Zombie_Bite" if randf() < 0.35 else "Zombie_Scratch"
			if kind == "crawler":
				swing = "Zombie_Bite"
			rig.play_again(swing, 0.12, rig.length_of(swing) / float(info["attack"]))
		STAGGER:
			rig.play_again("Hit_Chest" if randf() < 0.6 else "Hit_Head", 0.06, 1.2)
		RISE:
			rig.play_again("Zombie_Spawn", 0.0, 1.5)
		CLIMB:
			rig.play_again("ClimbLedge", 0.05, 0.55)
		DEAD:
			if kind == "crawler":
				rig.play_again("Death02", 0.15, 1.3)
			else:
				rig.play_again("Death01" if randf() < 0.5 else "Death02", 0.1, randf_range(1.0, 1.25))

## Starts climbing over the roof's edge: from below the parapet outside to the roof inside.
func start_climb(outside: Vector3, inside: Vector3) -> void:
	climb_from = outside
	climb_to = inside
	global_position = outside
	heading = (inside - outside)
	heading.y = 0
	heading = heading.normalized()
	rotation.y = atan2(heading.x, heading.z)
	set_state(CLIMB)

## Thinks and moves for one frame. [target]: where the survivor is.
func tick(delta: float, target: Vector3, horde: Horde) -> void:
	timer += delta
	attack_cool = maxf(0.0, attack_cool - delta)
	if flash > 0.0:
		flash = maxf(0.0, flash - delta * 6.0)
		rig.set_param("flash", flash)
	if burning > 0.0 and state != DEAD:
		burning -= delta
		rig.set_param("burn", clampf(burning, 0.0, 1.0))
		if hit(10.0 * delta, Vector3.ZERO, 0.0, "fire"):
			horde.killed(self, Vector3.ZERO)
			return
	var to_target := target - global_position
	to_target.y = 0.0
	var dist := to_target.length()
	match state:
		IDLE, WANDER:
			if dist < NOTICE:
				set_state(CHASE)
				if randf() < 0.5:
					Sfx.play("snarl", global_position, -6.0, randf_range(0.85, 1.1), 0.5)
			elif state == WANDER:
				var w := wander_to - global_position
				w.y = 0
				if w.length() < 1.0 or timer > 9.0:
					set_state(IDLE)
				else:
					_walk(w.normalized() * speed * 0.35, delta)
			elif timer > randf_range(2.0, 6.0):
				var a := randf() * TAU
				var p := global_position + Vector3(cos(a), 0, sin(a)) * randf_range(4.0, 10.0)
				if nav.walkable_at(p):
					wander_to = p
					set_state(WANDER)
				else:
					timer = 0.0
		CHASE:
			if dist <= REACH + radius and attack_cool <= 0.0 and absf(target.y - global_position.y) < 1.5:
				_face(to_target, 1.0)
				set_state(ATTACK)
				if randf() < 0.4:
					Sfx.play("snarl", global_position, -4.0, randf_range(0.85, 1.1), 0.3)
			else:
				var way := nav.direction(global_position, target) if nav else to_target.normalized()
				var slow := 1.0
				if dist < 1.6:
					slow = 0.4
				_walk(way * speed * slow, delta)
				_groan(delta, dist)
		ATTACK:
			_face(to_target, delta * 8.0)
			_walk(Vector3.ZERO, delta)
			var hit_at := float(info["attack"]) * 0.45
			if kind == "bloater":
				rig.set_param("swell", clampf(timer / float(info["attack"]), 0.0, 1.0))
				if timer >= float(info["attack"]):
					# Bursts on its own: killed by itself
					if hit(99999.0, Vector3.ZERO, 0.0, "bloater"):
						horde.killed(self, Vector3.ZERO)
				return
			if not struck and timer >= hit_at:
				struck = true
				if dist <= REACH + radius + 0.45 and absf(target.y - global_position.y) < 1.5:
					horde.bite(self)
			if timer >= float(info["attack"]):
				attack_cool = 0.25
				set_state(CHASE)
		STAGGER:
			_walk(Vector3.ZERO, delta)
			if timer >= 0.32:
				set_state(CHASE)
		RISE:
			if timer >= rig.length_of("Zombie_Spawn") / 1.5 * 0.85:
				set_state(CHASE)
		CLIMB:
			var t := clampf(timer / 1.15, 0.0, 1.0)
			# up the wall, over the parapet, down onto the roof
			var up := Vector3(climb_from.x, climb_to.y + 1.0, climb_from.z)
			var p2: Vector3
			if t < 0.55:
				p2 = climb_from.lerp(up, t / 0.55)
			else:
				var k := (t - 0.55) / 0.45
				p2 = up.lerp(climb_to, k)
				p2.y += sin(k * PI) * 0.35
			global_position = p2
			if t >= 1.0:
				ground_y = climb_to.y
				set_state(CHASE)
		DEAD:
			_walk(Vector3.ZERO, delta)
			if timer > 6.0:
				var f := clampf((timer - 6.0) / 1.6, 0.0, 1.0)
				rig.set_param("fade", f)
				rig.position.y = -f * 0.6
				if f >= 1.0:
					retire()

func _groan(delta: float, dist: float) -> void:
	groan_cool -= delta
	if groan_cool <= 0.0:
		groan_cool = randf_range(3.0, 9.0)
		if dist < 22.0:
			Sfx.play("groan", global_position, -10.0 + (6.0 if kind == "brute" else 0.0),
				randf_range(0.8, 1.05) * (0.75 if kind == "brute" else 1.0), 0.35)

func _face(dir: Vector3, weight: float) -> void:
	dir.y = 0
	if dir.length() < 0.01:
		return
	heading = heading.slerp(dir.normalized(), clampf(weight, 0.0, 1.0)).normalized()
	rotation.y = atan2(heading.x, heading.z)

## Moves by [v] (m/s) plus shoves and neighbours' push, never into a blocked cell.
func _walk(v: Vector3, delta: float) -> void:
	var total := v + sep + shove
	shove = shove.move_toward(Vector3.ZERO, delta * 14.0)
	if v.length() > 0.05:
		_face(v, delta * (6.0 if kind != "runner" else 9.0))
	var step := total * delta
	if step.length() < 0.0001:
		return
	var p := global_position
	var nxt := p + step
	if nav == null or nav.walkable_at(nxt):
		p = nxt
	elif nav.walkable_at(Vector3(nxt.x, p.y, p.z)):
		p.x = nxt.x
	elif nav.walkable_at(Vector3(p.x, p.y, nxt.z)):
		p.z = nxt.z
	p.y = move_toward(p.y, ground_y, delta * 3.0)
	global_position = p

## Takes a hit. Returns true if it killed them.
func hit(amount: float, dir: Vector3, knock: float, source: String) -> bool:
	if not alive:
		return false
	hp -= amount
	if amount >= 1.0:
		flash = 1.0
	if dir != Vector3.ZERO and knock > 0.0:
		var weight := 1.0 / (size * size)
		shove += dir * knock * 2.4 * weight
	if hp <= 0.0:
		killed_by = source
		alive = false
		set_state(DEAD)
		return true
	if knock >= 1.4 and kind != "brute" and state in [CHASE, WANDER, IDLE]:
		set_state(STAGGER)
	elif state in [IDLE, WANDER]:
		set_state(CHASE)
	return false

func ignite(seconds: float) -> void:
	if alive:
		burning = maxf(burning, seconds)

## Shown or hidden by the horde as it comes into or leaves the camera's view (animating only when seen).
func show_in_view(on: bool) -> void:
	if on == shown:
		return
	shown = on
	visible = on
	rig.player.active = on

func retire() -> void:
	alive = false
	in_use = false
	visible = false
	rig.player.active = false
	if fuse_marker:
		fuse_marker.queue_free()
		fuse_marker = null
	has_fuse = false
