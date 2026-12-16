class_name Enemy
extends Actor
## A skeleton of the hollow wood: it stands guard or walks its round, sees and hears you, closes in, circles,
## picks its moment and strikes (each blow telegraphed: a slower wind-up and a glint on the blade), blocks or
## dodges, staggers when its footing breaks, can be parried and struck down, and dies dropping embers.

var kind := ""
var cfg: Dictionary = {}
var world: Node
var player: Player
var spawn_id := ""
var state := "idle"
var state_t := 0.0
var home := Vector3.ZERO
var home_yaw := 0.0
var patrol: Array = []
var patrol_i := 0
var alerted := false
var attack: Dictionary = {}
var cooldown := 0.0
var _cooldowns := {}
var _strafe := 1.0
var _strafe_len := 1.0
var _stun_len := 2.0
var _dodge_dir := Vector3.ZERO
var _hit_len := 0.5
var _knock := Vector3.ZERO
var _aimed := false
var _bolted := false
var _shocked := false
var _glinted := false
var _block_hp := 60.0
var _dead_t := 0.0
var _crit_by: Player = null
var _lying := false
var speed_mult := 1.0
var leash := 36.0

func setup(world_node: Node, kind_id: String, pos: Vector3, yaw: float, route: Array = [], lying := false) -> void:
	world = world_node
	kind = kind_id
	cfg = Data.ENEMIES[kind_id]
	display_name = str(cfg["name"])
	make_body(float(cfg["radius"]), float(cfg["height"]))
	collision_layer = 4
	collision_mask = 1 | 2 | 4 | 16
	max_hp = float(cfg["hp"])
	hp = max_hp
	max_poise = float(cfg["poise"])
	poise = max_poise
	rig = Rig.new()
	rig.name = "Rig"
	add_child(rig)
	rig.setup(str(cfg["model"]), float(cfg["scale"]), cfg.get("tint", Color.WHITE))
	rig.set_weapon(str(cfg.get("weapon", "")))
	rig.set_shield(str(cfg.get("shield", "")))
	position = pos
	home = pos
	rotation.y = yaw
	home_yaw = yaw
	patrol = route
	_lying = lying
	_block_hp = max_poise * 1.4
	if lying:
		state = "dormant"
		rig.play("Skeletons_Inactive_Floor_Pose", 0.0)
	else:
		rig.play("Idle", 0.0)

func is_boss() -> bool:
	return bool(cfg.get("boss", false))

func _physics_process(delta: float) -> void:
	if rig == null:
		return
	state_t += delta
	cooldown = maxf(0.0, cooldown - delta)
	for k in _cooldowns.keys():
		_cooldowns[k] = maxf(0.0, float(_cooldowns[k]) - delta)
	if poise_regen_wait > 0.0:
		poise_regen_wait -= delta
	elif poise < max_poise:
		poise = minf(max_poise, poise + max_poise * 0.5 * delta)
	if player == null and world:
		player = world.player
	if dead:
		_state_dead(delta)
		apply_gravity(delta)
		move_and_slide()
		return
	_sense()
	match state:
		"dormant": _state_dormant(delta)
		"waking": _state_waking(delta)
		"idle": _state_idle(delta)
		"patrol": _state_patrol(delta)
		"alert": _state_alert(delta)
		"chase": _state_chase(delta)
		"circle": _state_circle(delta)
		"attack": _state_attack(delta)
		"block": _state_block(delta)
		"dodge": _state_dodge(delta)
		"stagger": _state_stagger(delta)
		"stunned": _state_stunned(delta)
		"crit": _state_crit(delta)
		"return": _state_return(delta)
		_: _state_other(delta)
	apply_gravity(delta)
	move_and_slide()

## States a kind of enemy adds of its own (the boss's roar and summoning).
func _state_other(_delta: float) -> void:
	pass

# ---- Seeing and hearing ----

func _player_ok() -> bool:
	return player != null and is_instance_valid(player) and not player.dead

func dist_to_player() -> float:
	if player == null:
		return INF
	var d := player.global_position - global_position
	d.y = 0.0
	return d.length()

func _to_player() -> Vector3:
	var d := player.global_position - global_position
	d.y = 0.0
	return d

func _sense() -> void:
	if alerted:
		if not _player_ok():
			_give_up()
		elif global_position.distance_to(home) > leash and not is_boss():
			_give_up()
		return
	if not _player_ok() or state in ["dormant", "waking"]:
		return
	var d := dist_to_player()
	var sight := float(cfg["sight"])
	# (a knight walking softly can creep up behind one for a backstab)
	var heard: bool = (d < 4.5 and not (player.state == "move" and player.velocity.length() < 2.5 and not player.sprinting)) or d < 1.2
	var seen: bool = d < sight and Combat.in_front(self, player.global_position, deg_to_rad(65.0)) and world.has_line_of_sight(chest(), player.chest())
	if heard or seen:
		alert()

func alert() -> void:
	if alerted or dead:
		return
	alerted = true
	if state in ["idle", "patrol", "return"]:
		state = "alert"
		state_t = 0.0
		Sfx.play(str(cfg["sound"]), chest(), -4.0, 0.9 if is_boss() else 1.0)

func _give_up() -> void:
	alerted = false
	if state not in ["dead", "dormant"]:
		state = "return"
		state_t = 0.0

# ---- Standing guard, walking a round, waking from the ground ----

func _state_dormant(_delta: float) -> void:
	velocity.x = 0.0
	velocity.z = 0.0
	if _player_ok() and dist_to_player() < 9.0:
		state = "waking"
		state_t = 0.0
		rig.play("Skeletons_Awaken_Floor", 0.1, 1.2, true)
		Sfx.play("skel", chest(), -2.0, 0.8)

func _state_waking(_delta: float) -> void:
	velocity.x = 0.0
	velocity.z = 0.0
	if rig.done() or state_t > 2.4:
		_lying = false
		alerted = true
		state = "chase"
		state_t = 0.0

func _state_idle(delta: float) -> void:
	_slow_down(delta)
	rig.play("Idle", 0.3)
	if patrol.size() > 1 and state_t > 2.5:
		state = "patrol"
		state_t = 0.0

func _state_patrol(delta: float) -> void:
	var target: Vector3 = patrol[patrol_i]
	var d := target - global_position
	d.y = 0.0
	if d.length() < 0.8:
		patrol_i = (patrol_i + 1) % patrol.size()
		state = "idle"
		state_t = 0.0
		return
	_walk(d, float(cfg["walk"]), delta)
	rig.play("Walking_D_Skeletons" if rig.has("Walking_D_Skeletons") else "Walking_A", 0.25, 0.9)

func _state_alert(delta: float) -> void:
	_slow_down(delta)
	if _player_ok():
		turn_towards(_to_player(), 6.0, delta)
	rig.play("Idle_Combat" if rig.has("Idle_Combat") else "Idle", 0.2)
	if state_t > (0.35 if float(cfg["aggro"]) > 0.8 else 0.6):
		state = "chase"
		state_t = 0.0

func _state_return(delta: float) -> void:
	var d := home - global_position
	d.y = 0.0
	if d.length() < 1.0:
		hp = max_hp
		poise = max_poise
		rotation.y = home_yaw
		state = "idle"
		state_t = 0.0
		return
	_walk(d, float(cfg["walk"]) * 1.3, delta)
	rig.play("Walking_D_Skeletons" if rig.has("Walking_D_Skeletons") else "Walking_A", 0.25, 1.1)
	if _player_ok() and dist_to_player() < 6.0:
		alert()
		state = "chase"

# ---- Fighting ----

func _state_chase(delta: float) -> void:
	if not _player_ok():
		_give_up()
		return
	var d := dist_to_player()
	turn_towards(_to_player(), 7.0, delta)
	if bool(cfg.get("ranged", false)):
		_ranged_think(d, delta)
		return
	var a := _choose_attack(d)
	if not a.is_empty() and cooldown <= 0.0:
		start_attack(a)
		return
	# Close in; at middling range, sometimes hold off and circle, watching for an opening
	if d > 2.0 and d < 5.0 and cooldown > 0.0 and float(cfg["aggro"]) < 0.95 and randf() < 0.02:
		_start_circle()
		return
	if d > 1.7:
		_walk(_to_player(), float(cfg["run"]) * speed_mult, delta, true)
		rig.play("Running_C" if rig.has("Running_C") else "Running_A", 0.2, clampf(float(cfg["run"]) / 4.0, 0.7, 1.2) * speed_mult)
	else:
		_slow_down(delta)
		rig.play("Idle_Combat" if rig.has("Idle_Combat") else "Idle", 0.2)

func _start_circle() -> void:
	state = "circle"
	state_t = 0.0
	_strafe = -1.0 if randf() < 0.5 else 1.0
	_strafe_len = randf_range(0.9, 2.2)

func _state_circle(delta: float) -> void:
	if not _player_ok():
		_give_up()
		return
	var to := _to_player()
	turn_towards(to, 8.0, delta)
	var side := to.normalized().cross(Vector3.UP) * _strafe
	var keep := (to.length() - 3.2) * 0.6
	var dir := side + to.normalized() * keep
	_walk(dir, float(cfg["walk"]) * 1.2, delta, false)
	rig.play("Running_Strafe_Left" if _strafe > 0.0 else "Running_Strafe_Right", 0.25, 0.75)
	if state_t > _strafe_len or (cooldown <= 0.0 and to.length() < 2.6):
		state = "chase"
		state_t = 0.0

func _choose_attack(d: float) -> Dictionary:
	var options: Array = []
	var total := 0.0
	for a in cfg["attacks"]:
		var r: Array = a["range"]
		if d < float(r[0]) or d > float(r[1]):
			continue
		if float(_cooldowns.get(a["anim"], 0.0)) > 0.0:
			continue
		if a.has("aim") and not world.has_line_of_sight(chest(), player.chest()):
			continue
		options.append(a)
		total += float(a["weight"])
	if options.is_empty():
		return {}
	var pick := randf() * total
	for a in options:
		pick -= float(a["weight"])
		if pick <= 0.0:
			return a
	return options[0]

func start_attack(a: Dictionary) -> void:
	attack = a
	state = "attack"
	state_t = 0.0
	_aimed = not a.has("aim")
	_bolted = false
	_shocked = false
	_glinted = false
	swing_begin()
	_cooldowns[a["anim"]] = float(a.get("cooldown", 1.0))
	if a.has("aim"):
		rig.play("1H_Ranged_Aiming", 0.15, 1.0)
	else:
		rig.play(str(a["anim"]), 0.12, float(a["speed"]) * 0.72 * speed_mult, true)

func _state_attack(delta: float) -> void:
	var a := attack
	if not _player_ok():
		_end_attack()
		return
	# A crossbow's aim: held a while (its point glows), turning to follow you, before the shot
	if not _aimed:
		turn_towards(_to_player(), 5.0, delta)
		_slow_down(delta)
		if state_t > float(a["aim"]) * 0.55 and not _glinted:
			_glinted = true
			rig.glint(Color(1.0, 0.15, 0.1), 1.2)
		if state_t >= float(a["aim"]):
			_aimed = true
			state_t = 0.0
			rig.play(str(a["anim"]), 0.06, float(a["speed"]), true)
		return
	var p := rig.pos()
	var speed := float(a["speed"]) * speed_mult
	var windup := float(a.get("windup", 0.2))
	# The telegraph: slower through the wind-up, the blade glinting just before the blow
	rig.set_speed(speed * (0.72 if p < windup else 1.0))
	if not _glinted and p >= windup - 0.22 * speed:
		_glinted = true
		rig.glint(Color(1.0, 0.6, 0.2) if not is_boss() else Color(1.0, 0.25, 0.1), 1.0)
		if is_boss() or kind == "brute":
			Sfx.play(str(cfg["sound"]), chest(), -6.0, 0.9)
	if p < float(a.get("track", windup)):
		turn_towards(_to_player(), 7.5 if not is_boss() else 4.2, delta)
	# The step (or leap) into the blow
	var hits: Array = a["hits"]
	var first := float(hits[0][0]) if hits.size() > 0 else 0.2
	var lunge := float(a.get("lunge", 0.0))
	var hv := Vector3.ZERO
	if lunge > 0.0 and p < first + 0.03:
		var gap := dist_to_player() - (radius + player.radius + 0.4)
		var step := lunge
		if bool(a.get("leap", false)):
			step = clampf(gap, 0.0, lunge)
		elif gap < 0.3:
			step = 0.0
		hv = forward() * (step / maxf(0.15, first / speed))
	velocity.x = hv.x
	velocity.z = hv.z
	# The blow itself
	var live := false
	for w in hits:
		if p >= float(w[0]) and p <= float(w[1]):
			live = true
	if live:
		for t in swing_test([player], bool(a.get("multi", false)), 0.5, 0.05 if is_boss() else 0.0):
			_strike(t)
		if a.has("shock") and not _shocked:
			_shocked = true
			var at := rig.blade()[1]
			at.y = global_position.y
			world.shockwave(self, at, float(a["shock"]), float(a["dmg"]) * 0.45)
	else:
		swing_rest()
	if a.has("bolt") and not _bolted and p >= float(a["bolt"]):
		_bolted = true
		world.fire_bolt(self, rig.muzzle(), player, float(a["dmg"]))
	if rig.done() or p >= rig.length() - 0.03 or p >= float(a["cancel"]) + 0.35:
		_end_attack()

func _strike(t: Actor) -> void:
	var res: String = t.take_hit({
		"damage": float(attack["dmg"]), "poise": float(attack["poise"]), "from": self, "pos": global_position,
		"kind": "heavy" if float(attack["poise"]) >= 40.0 else "light", "parryable": not is_boss() or str(attack.get("id", "")) in ["sweep", "thrust"],
	})
	if res == "blocked":
		rig.set_speed(0.25)

func _end_attack() -> void:
	attack = {}
	swing_rest()
	cooldown = randf_range(0.35, 1.1) / maxf(0.5, float(cfg["aggro"]))
	state = "chase"
	state_t = 0.0
	if _player_ok() and float(cfg["aggro"]) < 0.9 and randf() < 0.35 and not bool(cfg.get("ranged", false)) and not is_boss():
		_start_circle()

# ---- A crossbow keeps its distance ----

func _ranged_think(d: float, delta: float) -> void:
	var keep: Array = cfg["keep"]
	var a := _choose_attack(d)
	if not a.is_empty() and cooldown <= 0.0 and (d >= float(keep[0]) * 0.6 or not a.has("aim")):
		start_attack(a)
		return
	if d < float(keep[0]):
		# Too close: back away (a hop back when very close)
		if d < 3.0 and randf() < 0.04:
			_start_dodge(-_to_player().normalized())
			return
		_walk(-_to_player(), float(cfg["walk"]) * 1.4, delta, false)
		rig.play("Walking_Backwards", 0.2, 1.1)
	elif d > float(keep[1]):
		_walk(_to_player(), float(cfg["run"]), delta, true)
		rig.play("Running_C" if rig.has("Running_C") else "Running_A", 0.2, 0.9)
	else:
		_slow_down(delta)
		rig.play("1H_Ranged_Aiming" if cooldown < 0.6 else "Idle_Combat", 0.25)

# ---- Reacting to your attacks ----

## The knight has started a swing (the world tells everyone near): block it, dodge it, or take it.
func see_attack(p: Player, heavy: bool) -> void:
	if dead or not alerted or state in ["attack", "stagger", "stunned", "crit", "dodge", "block", "dormant", "waking"]:
		return
	var d := dist_to_player()
	if d > 4.0 or not Combat.in_front(self, p.global_position, deg_to_rad(70.0)):
		return
	if float(cfg.get("block", 0.0)) > 0.0 and randf() < float(cfg["block"]):
		state = "block"
		state_t = 0.0
		rig.play("Blocking", 0.08)
		return
	if float(cfg.get("dodge", 0.0)) > 0.0 and randf() < float(cfg["dodge"]) * (1.3 if heavy else 1.0):
		var away := -_to_player().normalized()
		var side := away.cross(Vector3.UP) * (1.0 if randf() < 0.5 else -1.0)
		_start_dodge((away + side * 0.6).normalized())

func _state_block(delta: float) -> void:
	_slow_down(delta)
	if _player_ok():
		turn_towards(_to_player(), 6.0, delta)
	rig.play("Blocking", 0.1)
	if state_t > 1.3:
		state = "chase"
		state_t = 0.0
		cooldown = 0.0

func _start_dodge(dir: Vector3) -> void:
	state = "dodge"
	state_t = 0.0
	_dodge_dir = dir
	var local := global_transform.basis.inverse() * dir
	var anim_name := "Dodge_Backward"
	if absf(local.x) > absf(local.z):
		anim_name = "Dodge_Right" if local.x > 0.0 else "Dodge_Left"
	elif local.z < 0.0:
		anim_name = "Dodge_Forward"
	rig.play(anim_name, 0.06, 0.8, true)

func _state_dodge(_delta: float) -> void:
	var t := state_t / 0.5
	var speed := 2.6 / 0.5 * 1.5 * clampf(1.0 - t, 0.0, 1.0)
	velocity.x = _dodge_dir.x * speed
	velocity.z = _dodge_dir.z * speed
	if t >= 1.0:
		state = "chase"
		state_t = 0.0

# ---- Being struck ----

func take_hit(hit: Dictionary) -> String:
	if dead:
		return "ignored"
	if state == "dodge" and state_t < 0.35:
		return "dodged"
	if state in ["dormant", "waking"]:
		# (struck where it lies: it wakes at once)
		state = "chase"
		_lying = false
	var from_pos: Vector3 = hit.get("pos", global_position)
	var dmg := float(hit.get("damage", 10.0))
	var pdmg := float(hit.get("poise", 10.0))
	var unaware := not alerted
	alert()
	if state == "block" and Combat.in_front(self, from_pos, deg_to_rad(70.0)):
		_block_hp -= pdmg * (1.6 if str(hit.get("kind", "")) == "heavy" else 1.0)
		Sfx.play("clash", chest(), 0.0)
		world.fx_sparks(chest() + forward() * 0.5, Color(1.0, 0.75, 0.45), 16)
		hp -= dmg * 0.08
		if _block_hp <= 0.0:
			_block_hp = max_poise * 1.4
			_stun(1.8, "Hit_B")
			world.say_near("Guard broken!")
		else:
			rig.play("Block_Hit", 0.04, 1.4, true)
			state_t = 0.4
		if hp <= 0.0:
			die(hit.get("from", null))
		return "blocked"
	hp -= dmg * (1.0 - float(cfg.get("armor", 0.0))) * (1.25 if unaware else 1.0)
	rig.flash(1.0)
	Sfx.play("hit", chest(), 0.0, 0.8 if is_boss() else 1.0)
	world.fx_bone(chest(), from_pos)
	if hp <= 0.0:
		die(hit.get("from", null))
		return "hit"
	poise -= pdmg
	poise_regen_wait = 3.0
	var hyper := bool(cfg.get("hyper", false)) and state == "attack"
	if poise <= 0.0 and not hyper:
		poise = max_poise
		_stagger(from_pos, pdmg)
	elif poise <= 0.0 and hyper:
		poise = max_poise * 0.5
	return "hit"

func _stagger(from_pos: Vector3, pdmg: float) -> void:
	state = "stagger"
	state_t = 0.0
	attack = {}
	swing_rest()
	_hit_len = 0.75 if pdmg >= 30.0 else 0.5
	if is_boss():
		_hit_len = 1.4
	var away := global_position - from_pos
	away.y = 0.0
	_knock = away.normalized() * (2.4 if pdmg >= 30.0 else 1.3) * (0.3 if is_boss() else 1.0)
	rig.play("Hit_B" if pdmg >= 30.0 else "Hit_A", 0.05, 1.0, true)

func _state_stagger(delta: float) -> void:
	_knock = _knock.move_toward(Vector3.ZERO, 8.0 * delta)
	velocity.x = _knock.x
	velocity.z = _knock.z
	if state_t >= _hit_len:
		state = "chase"
		state_t = 0.0
		cooldown = 0.2

## Your parry met this blow: staggered, wide open to a critical strike.
func parried(_by: Actor) -> void:
	if dead:
		return
	attack = {}
	swing_rest()
	_stun(1.4 if is_boss() else 2.3, "Hit_B")

func _stun(dur: float, anim_name: String) -> void:
	state = "stunned"
	state_t = 0.0
	_stun_len = dur
	velocity.x = 0.0
	velocity.z = 0.0
	rig.play(anim_name, 0.05, 0.55, true)

func _state_stunned(delta: float) -> void:
	_slow_down(delta)
	if state_t >= _stun_len:
		state = "chase"
		state_t = 0.0
		cooldown = 0.3

## Whether [p] can strike it critically now: staggered open (from the front), or unaware (from behind).
func crit_open(p: Player) -> bool:
	if dead or state == "crit":
		return false
	var d := (p.global_position - global_position)
	d.y = 0.0
	if d.length() > radius + 1.9:
		return false
	if state == "stunned":
		return Combat.in_front(self, p.global_position, deg_to_rad(80.0))
	if not alerted and not is_boss() and state in ["idle", "patrol"]:
		return not Combat.in_front(self, p.global_position, deg_to_rad(110.0))
	return false

func crit_begin(p: Player) -> void:
	state = "crit"
	state_t = 0.0
	_crit_by = p
	velocity.x = 0.0
	velocity.z = 0.0
	face_now(p.global_position - global_position)

func _state_crit(delta: float) -> void:
	_slow_down(delta)
	if state_t > 2.2:
		state = "chase"
		state_t = 0.0
		alert()

func take_crit(p: Player, dmg: float) -> void:
	hp -= dmg * (0.6 if is_boss() else 1.0)
	rig.flash(1.5)
	Sfx.play("hit", chest(), 3.0, 0.7)
	Sfx.play("slash", chest(), 0.0)
	world.fx_bone(chest(), p.global_position)
	world.fx_bone(chest() + Vector3.UP * 0.3, p.global_position)
	if hp <= 0.0:
		die(p)
	else:
		rig.play("Hit_B", 0.05, 0.6, true)
		alert()
		state = "crit"
		state_t = 1.2

# ---- Dying ----

func die(_killer) -> void:
	if dead:
		return
	dead = true
	hp = 0.0
	state = "dead"
	_dead_t = 0.0
	attack = {}
	swing_rest()
	velocity = Vector3.ZERO
	collision_layer = 0
	collision_mask = 1
	if rig.has("Death_C_Skeletons") and not is_boss():
		rig.play("Death_C_Skeletons", 0.08, 1.0, true)
	else:
		rig.play("Death_A", 0.08, 0.7 if is_boss() else 1.0, true)
	Sfx.play(str(cfg["sound"]), chest(), -2.0, 0.75)
	died.emit(self)
	if world:
		world.on_enemy_died(self)

func _state_dead(delta: float) -> void:
	_dead_t += delta
	velocity.x = 0.0
	velocity.z = 0.0
	if _dead_t > 5.0 and not is_boss():
		# Crumbles into the ground
		rig.position.y -= delta * 0.6
		if _dead_t > 7.5:
			queue_free()

# ---- Moving about ----

func _slow_down(delta: float) -> void:
	velocity.x = move_toward(velocity.x, 0.0, 14.0 * delta)
	velocity.z = move_toward(velocity.z, 0.0, 14.0 * delta)

## Walks or runs along [dir] (steering round trees and walls, and apart from its fellows).
func _walk(dir: Vector3, speed: float, delta: float, face := true) -> void:
	dir.y = 0.0
	if dir.length_squared() < 0.0001:
		_slow_down(delta)
		return
	dir = dir.normalized()
	dir = world.steer(self, dir) if world else dir
	var want := dir * speed
	velocity.x = move_toward(velocity.x, want.x, 12.0 * delta)
	velocity.z = move_toward(velocity.z, want.z, 12.0 * delta)
	if face:
		turn_towards(dir, 7.0, delta)
