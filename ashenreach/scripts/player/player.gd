class_name Player
extends Actor
## The knight: weighty movement, sprinting, rolling with invulnerability, locking on, light and heavy combos,
## blocking, timed parries, critical strikes on staggered or unaware foes, the healing flask, death and rest.

signal stats_changed
signal said(text: String)

const WALK := 1.9
const RUN := 4.7
const SPRINT := 6.6
const BLOCK_WALK := 1.35
const ACCEL := 11.0
const DECEL := 15.0
const TURN := 9.0
const DODGE_COST := 18.0
const SPRINT_COST := 13.0
const LOCK_RANGE := 22.0

var stamina := 100.0
var max_stamina := 100.0
var stamina_wait := 0.0
var state := "move"
var state_t := 0.0
var attack: Dictionary = {}
var attack_kind := ""
var combo := 0
var iframes := false
var blocking := false
var sprinting := false
var lock_target: Actor = null
var cam: CameraRig
var world: Node
var weapon_id := ""
var shield_id := ""
var armor_id := ""
var guard: Dictionary = {}
var armor: Dictionary = {}
var crit_target: Actor = null
var interact_target: Node = null

var _dodge_dir := Vector3.ZERO
var _dodge_len := 0.6
var _dodge_dist := 3.4
var _hit_len := 0.5
var _knock := Vector3.ZERO
var _healed := false
var _swing_sounded := false
var _step_t := 0.0
var _hitstop := 0.0
var _parry_open := 0.0
var _parry_end := 0.0
var _dead_t := 0.0
var _crit_done := false

func setup(world_node: Node) -> void:
	world = world_node
	display_name = "You"
	make_body(0.38, 1.85)
	collision_layer = 2
	collision_mask = 1 | 4 | 16
	equip_all(true)
	refill()

## Health, stamina and flasks full (at a shrine, or on waking).
func refill() -> void:
	max_hp = GameState.max_hp()
	max_stamina = GameState.max_stamina()
	hp = max_hp
	stamina = max_stamina
	GameState.flasks = GameState.flasks_max
	stats_changed.emit()

## Dresses the knight in what GameState says they wear and carry.
func equip_all(force := false) -> void:
	var a: String = GameState.armor
	if force or a != armor_id or rig == null:
		armor_id = a
		armor = Data.ARMOR[a]
		var old_anim := ""
		if rig:
			old_anim = rig.current
			rig.queue_free()
		rig = Rig.new()
		rig.name = "Rig"
		add_child(rig)
		rig.setup(str(armor["model"]), 0.78)
		weapon_id = ""
		shield_id = ""
		if old_anim != "":
			rig.play(old_anim, 0.0)
	if GameState.weapon != weapon_id:
		weapon_id = GameState.weapon
		var w: Dictionary = Data.WEAPONS[weapon_id]
		rig.set_weapon(str(w["model"]))
		shield_id = ""
	var want_shield := "" if int(Data.WEAPONS[weapon_id]["hands"]) == 2 else GameState.shield
	if want_shield != shield_id:
		shield_id = want_shield
		rig.set_shield(str(Data.SHIELDS[want_shield]["model"]) if want_shield != "" else "")
	guard = Data.shield_for(weapon_id, GameState.shield)
	max_hp = GameState.max_hp()
	max_stamina = GameState.max_stamina()
	hp = minf(hp, max_hp)
	stats_changed.emit()

func two_handed() -> bool:
	return int(Data.WEAPONS[weapon_id]["hands"]) == 2

# ---- Each physics step ----

func _physics_process(delta: float) -> void:
	if rig == null:
		return
	if _hitstop > 0.0:
		_hitstop -= delta
		if _hitstop <= 0.0:
			rig.set_speed(float(attack.get("speed", 1.0)) if state == "attack" else 1.0)
	state_t += delta
	_regen(delta)
	_check_lock()
	match state:
		"move": _state_move(delta)
		"attack": _state_attack(delta)
		"dodge": _state_dodge(delta)
		"hit": _state_hit(delta)
		"guardbreak": _state_hit(delta)
		"parry": _state_parry(delta)
		"flask": _state_flask(delta)
		"rest": _state_rest(delta)
		"pickup": _state_pickup(delta)
		"dead": _state_dead(delta)
	apply_gravity(delta)
	move_and_slide()
	_footsteps(delta)
	interact_target = world.find_interactable(self) if world and state == "move" and not dead else null

func _regen(delta: float) -> void:
	if stamina_wait > 0.0:
		stamina_wait -= delta
		return
	if state in ["attack", "dodge"] or sprinting:
		return
	var rate := 42.0 * float(armor.get("regen", 1.0)) * (0.35 if blocking else 1.0)
	if stamina < max_stamina:
		stamina = minf(max_stamina, stamina + rate * delta)

func spend(cost: float) -> void:
	stamina -= cost
	stamina_wait = 0.6

# ---- Where the camera points (movement is relative to it) ----

func _input_dir() -> Vector3:
	var m := Pad.move
	if m.length() < 0.08:
		return Vector3.ZERO
	var yaw := cam.yaw if cam else 0.0
	var f := Vector3(-sin(yaw), 0.0, -cos(yaw))
	var r := Vector3(cos(yaw), 0.0, -sin(yaw))
	var d := r * m.x + f * m.y
	return d.limit_length(1.0)

func _flat_to(p: Vector3) -> Vector3:
	var d := p - global_position
	d.y = 0.0
	return d

# ---- Moving, blocking, and choosing what to do ----

func _state_move(delta: float) -> void:
	var dir := _input_dir()
	var amount := dir.length()
	blocking = Pad.block_held and stamina > 0.0
	sprinting = Pad.dodge_held and Pad.dodge_held_for > 0.28 and amount > 0.3 and stamina > 0.0 and not blocking
	# What the buttons ask for (buffered: a press a moment early still counts)
	if _try_actions():
		return
	var speed := 0.0
	if amount > 0.0:
		if sprinting:
			speed = SPRINT
			stamina -= SPRINT_COST * delta
			stamina_wait = 0.4
		elif blocking:
			speed = BLOCK_WALK
		else:
			speed = lerpf(WALK, RUN, clampf((amount - 0.45) / 0.45, 0.0, 1.0)) if amount > 0.45 else WALK * amount / 0.45
	var want := dir.normalized() * speed if amount > 0.0 else Vector3.ZERO
	var hv := Vector3(velocity.x, 0.0, velocity.z)
	hv = hv.move_toward(want, (ACCEL if want.length() > hv.length() else DECEL) * delta)
	velocity.x = hv.x
	velocity.z = hv.z
	var locked := lock_target != null and not sprinting
	if locked:
		turn_towards(_flat_to(lock_target.global_position), TURN * 1.3, delta)
	elif amount > 0.05:
		turn_towards(dir, TURN * (0.65 if sprinting else 1.0), delta)
	_locomotion_anim(hv, locked)

func _locomotion_anim(hv: Vector3, locked: bool) -> void:
	var v := hv.length()
	if blocking:
		rig.play("Blocking", 0.12)
		return
	if v < 0.25:
		rig.play("2H_Melee_Idle" if two_handed() else "Idle", 0.2)
		return
	if locked:
		var local := global_transform.basis.inverse() * hv
		# (local: -z ahead, +x right)
		if absf(local.x) > absf(local.z):
			rig.play("Running_Strafe_Right" if local.x > 0.0 else "Running_Strafe_Left", 0.18, clampf(v / 3.6, 0.6, 1.3))
		elif local.z > 0.0:
			rig.play("Walking_Backwards", 0.18, clampf(v / 1.9, 0.6, 1.6))
		else:
			rig.play("Running_A" if v > 2.6 else "Walking_A", 0.18, clampf(v / (RUN if v > 2.6 else WALK), 0.6, 1.4))
		return
	if sprinting:
		rig.play("Running_B", 0.2, clampf(v / 5.4, 0.8, 1.35))
	elif v > 2.6:
		rig.play("Running_A", 0.2, clampf(v / RUN, 0.75, 1.3))
	else:
		rig.play("Walking_A", 0.2, clampf(v / WALK, 0.55, 1.4))

## Starts whatever the buttons ask for; true if something started.
func _try_actions() -> bool:
	if Pad.consume("lock"):
		toggle_lock()
	if Pad.consume("lock_left"):
		switch_lock(-1)
	if Pad.consume("lock_right"):
		switch_lock(1)
	if Pad.consume("dodge"):
		if start_dodge():
			return true
	if Pad.pending("attack"):
		var ct := _crit_candidate()
		if ct:
			Pad.consume("attack")
			start_crit(ct)
			return true
		if stamina > 0.0:
			Pad.consume("attack")
			combo = 0
			start_attack("light")
			return true
	if Pad.pending("heavy") and stamina > 0.0:
		Pad.consume("heavy")
		start_attack("heavy")
		return true
	if Pad.consume("parry"):
		start_parry()
		return true
	if Pad.consume("flask"):
		start_flask()
		return true
	if Pad.consume("interact"):
		if interact_target and interact_target.has_method("interact"):
			interact_target.interact(self)
			return state != "move"
	return false

# ---- Attacking ----

func start_attack(kind: String) -> void:
	var w: Dictionary = Data.WEAPONS[weapon_id]
	var list: Array = w[kind]
	var a: Dictionary = list[combo % list.size()]
	attack = a
	attack_kind = kind
	state = "attack"
	state_t = 0.0
	blocking = false
	sprinting = false
	_swing_sounded = false
	swing_begin()
	spend(float(a["stamina"]))
	# Face what you're attacking: the locked foe, else where you push the stick, else the nearest foe in front
	var aim := Vector3.ZERO
	if lock_target:
		aim = _flat_to(lock_target.global_position)
	elif _input_dir() != Vector3.ZERO:
		aim = _input_dir()
	else:
		var near: Actor = world.nearest_enemy(global_position, 3.2, self) if world else null
		if near and Combat.in_front(self, near.global_position, deg_to_rad(80.0)):
			aim = _flat_to(near.global_position)
	if aim != Vector3.ZERO:
		face_now(aim)
	rig.play(str(a["anim"]), 0.08, float(a["speed"]), true)
	if world:
		world.on_player_attack(self, kind)

func _state_attack(delta: float) -> void:
	var a := attack
	var p := rig.pos()
	var hits: Array = a["hits"]
	var first_start: float = float(hits[0][0]) if hits.size() > 0 else 0.3
	# A little turning while winding up
	if p < first_start * 0.6:
		var aim := Vector3.ZERO
		if lock_target:
			aim = _flat_to(lock_target.global_position)
		elif _input_dir() != Vector3.ZERO:
			aim = _input_dir()
		if aim != Vector3.ZERO:
			turn_towards(aim, 6.0, delta)
	# The step into the swing
	var lunge := float(a.get("lunge", 0.0))
	var hv := Vector3.ZERO
	if p < first_start + 0.05 and lunge > 0.0:
		var speed := lunge / maxf(0.12, first_start / float(a["speed"]))
		if lock_target and _flat_to(lock_target.global_position).length() < lock_target.radius + radius + 0.55:
			speed = 0.0
		hv = forward() * speed
	velocity.x = hv.x
	velocity.z = hv.z
	# A critical strike lands on its foe where the blow falls, whatever the blade's path
	if attack_kind == "crit":
		if not _crit_done and p >= first_start:
			_crit_done = true
			if crit_target and is_instance_valid(crit_target) and not crit_target.dead:
				crit_target.take_crit(self, Data.player_damage(weapon_id, a))
				_hitstop = 0.12
				rig.set_speed(0.05)
				if cam:
					cam.shake(0.5)
		if rig.done() or p >= rig.length() - 0.02:
			crit_target = null
			_back_to_move()
		return
	# The damaging windows
	var live := false
	for w in hits:
		if p >= float(w[0]) and p <= float(w[1]):
			live = true
	if live:
		if not _swing_sounded:
			_swing_sounded = true
			Sfx.play("swing_heavy" if attack_kind == "heavy" or two_handed() else "swing", rig.global_position + Vector3.UP, -2.0)
		var targets: Array = world.enemies_near(global_position, 7.0) if world else []
		for t in swing_test(targets, bool(a.get("multi", false))):
			_strike(t)
	else:
		swing_rest()
	# Chaining into the next blow, or rolling out of it
	var cancel := float(a["cancel"])
	if p >= cancel:
		if Pad.pending("dodge") or (p >= cancel and Pad.consume("dodge", 0.25)):
			Pad.consume("dodge")
			if start_dodge():
				return
		if Pad.pending("attack") and stamina > 0.0:
			Pad.consume("attack")
			if attack_kind == "light":
				combo += 1
			else:
				combo = 0
			start_attack("light")
			return
		if Pad.pending("heavy") and stamina > 0.0:
			Pad.consume("heavy")
			combo = 0
			start_attack("heavy")
			return
	if rig.done() or p >= rig.length() - 0.02:
		_back_to_move()

func _strike(t: Actor) -> void:
	var dmg := Data.player_damage(weapon_id, attack)
	var res: String = t.take_hit({
		"damage": dmg, "poise": float(attack["poise"]), "from": self, "pos": global_position,
		"kind": attack_kind, "parryable": false,
	})
	if res == "blocked":
		_hitstop = 0.05
		rig.set_speed(0.08)
		if cam:
			cam.shake(0.15)
	elif res == "hit":
		_hitstop = 0.06 if attack_kind == "light" else 0.09
		rig.set_speed(0.05)
		if cam:
			cam.shake(0.22 if attack_kind == "light" else 0.4)

func _back_to_move() -> void:
	state = "move"
	state_t = 0.0
	attack = {}
	combo = 0
	swing_rest()

# ---- Critical strikes: on a foe staggered by a parry or a broken guard, or one that hasn't seen you, from behind ----

func _crit_candidate() -> Actor:
	if world == null:
		return null
	for e in world.enemies_near(global_position, 2.6):
		if e.dead or not e.has_method("crit_open"):
			continue
		if e.crit_open(self):
			return e
	return null

func start_crit(t: Actor) -> void:
	var w: Dictionary = Data.WEAPONS[weapon_id]
	attack = w["crit"]
	attack_kind = "crit"
	crit_target = t
	_crit_done = false
	state = "attack"
	state_t = 0.0
	blocking = false
	face_now(_flat_to(t.global_position))
	t.crit_begin(self)
	rig.play(str(attack["anim"]), 0.06, float(attack["speed"]), true)
	Sfx.play("unsheathe", global_position + Vector3.UP, -3.0)

# ---- Rolling ----

func start_dodge() -> bool:
	if stamina <= 0.0 or state == "dead":
		return false
	var dir := _input_dir()
	var backstep := dir == Vector3.ZERO
	if backstep:
		dir = -forward()
	dir = dir.normalized()
	_dodge_dir = dir
	var k := float(armor.get("roll", 1.0))
	_dodge_len = (0.46 if backstep else 0.62) / k
	_dodge_dist = 2.2 if backstep else 3.5
	spend(DODGE_COST * (0.7 if backstep else 1.0))
	state = "dodge"
	state_t = 0.0
	blocking = false
	attack = {}
	swing_rest()
	var anim_name := "Dodge_Backward"
	if lock_target and not backstep:
		var local := global_transform.basis.inverse() * dir
		if absf(local.x) > absf(local.z):
			anim_name = "Dodge_Right" if local.x > 0.0 else "Dodge_Left"
		else:
			anim_name = "Dodge_Backward" if local.z > 0.0 else "Dodge_Forward"
	elif not backstep:
		face_now(dir)
		anim_name = "Dodge_Forward"
	rig.play(anim_name, 0.06, 0.4 / (_dodge_len * 0.8), true)
	Sfx.play("roll", global_position, -4.0)
	return true

func _state_dodge(delta: float) -> void:
	var t := state_t / _dodge_len
	# Invulnerable through the heart of the roll
	iframes = t > 0.04 and t < 0.7
	# (fast at first, easing to a stop: over the whole roll this covers _dodge_dist)
	var speed := _dodge_dist / _dodge_len * 2.0 * clampf(1.0 - t, 0.0, 1.0)
	velocity.x = _dodge_dir.x * speed
	velocity.z = _dodge_dir.z * speed
	if t >= 0.72:
		if Pad.pending("attack") and stamina > 0.0:
			Pad.consume("attack")
			iframes = false
			combo = 0
			start_attack("light")
			return
		if Pad.consume("dodge"):
			iframes = false
			if start_dodge():
				return
	if t >= 1.0:
		iframes = false
		state = "move"
		state_t = 0.0

# ---- Parrying ----

func start_parry() -> void:
	state = "parry"
	state_t = 0.0
	blocking = false
	velocity.x = 0.0
	velocity.z = 0.0
	_parry_open = 0.04
	_parry_end = 0.04 + float(guard.get("parry", 0.18))
	rig.play("Block_Attack", 0.05, 1.35, true)
	spend(10.0)

func parry_active() -> bool:
	return state == "parry" and state_t >= _parry_open and state_t <= _parry_end

func _state_parry(_delta: float) -> void:
	velocity.x = move_toward(velocity.x, 0.0, 0.5)
	velocity.z = move_toward(velocity.z, 0.0, 0.5)
	if state_t > 0.62:
		state = "move"
		state_t = 0.0

# ---- The flask ----

func start_flask() -> void:
	if GameState.flasks <= 0:
		Sfx.play_ui("ui", -8.0, 0.7)
		said.emit("No flasks left. Rest at a shrine to refill them.")
		return
	state = "flask"
	state_t = 0.0
	_healed = false
	blocking = false
	rig.play("Use_Item", 0.12, 1.35, true)

func _state_flask(delta: float) -> void:
	var dir := _input_dir()
	var want := dir * WALK * 0.45
	velocity.x = move_toward(velocity.x, want.x, ACCEL * delta)
	velocity.z = move_toward(velocity.z, want.z, ACCEL * delta)
	if dir != Vector3.ZERO and lock_target == null:
		turn_towards(dir, TURN * 0.5, delta)
	if not _healed and state_t >= 0.55:
		_healed = true
		GameState.flasks -= 1
		hp = minf(max_hp, hp + max_hp * 0.45)
		Sfx.play("drink", global_position + Vector3.UP, -2.0)
		if world:
			world.fx_heal(self)
		stats_changed.emit()
	if state_t >= 1.15:
		state = "move"
		state_t = 0.0

# ---- Being struck ----

func take_hit(hit: Dictionary) -> String:
	if dead or state == "rest":
		return "ignored"
	if iframes:
		return "dodged"
	var from_pos: Vector3 = hit.get("pos", global_position - forward())
	var src = hit.get("from", null)
	var front := Combat.in_front(self, from_pos, deg_to_rad(70.0))
	var dmg := float(hit.get("damage", 10.0))
	var kind := str(hit.get("kind", "light"))
	if parry_active() and front and bool(hit.get("parryable", true)):
		Sfx.play("parry", chest(), 2.0)
		Sfx.play("clash", chest(), 0.0)
		if world:
			world.fx_sparks(rig.blade()[1].lerp(chest(), 0.5), Color(1.0, 0.85, 0.5), 28)
		if src and is_instance_valid(src) and src.has_method("parried"):
			src.parried(self)
		if cam:
			cam.shake(0.3)
		said.emit("Parried!")
		return "parried"
	if blocking and front and kind != "shock":
		var through := dmg * (1.0 - float(guard.get("block", 0.8)))
		var cost := dmg * (1.0 - float(guard.get("stability", 0.5))) * 0.9 + 6.0
		Sfx.play("clash", chest(), -1.0)
		if world:
			world.fx_sparks(chest() + forward() * 0.5, Color(1.0, 0.7, 0.4), 14)
		if stamina < cost:
			# Guard broken: staggered, wide open
			stamina = 0.0
			stamina_wait = 1.0
			hp -= through + dmg * 0.25
			_stagger(1.1, from_pos, 1.6, "Block_Hit")
			state = "guardbreak"
			said.emit("Guard broken!")
		else:
			spend(cost)
			hp -= through
			_knock = -_flat_to(from_pos).normalized() * 2.2
			rig.play("Block_Hit", 0.04, 1.6, true)
		if hp <= 0.0:
			die()
		stats_changed.emit()
		return "blocked"
	hp -= dmg * (1.0 - float(armor.get("defense", 0.0)))
	rig.flash(1.0)
	Sfx.play("hit", chest(), 0.0, 0.85)
	if world:
		world.fx_blood(chest(), from_pos)
	if cam:
		cam.shake(0.35 if kind != "light" else 0.25)
	stats_changed.emit()
	if hp <= 0.0:
		die()
		return "hit"
	var heavy := float(hit.get("poise", 10.0)) >= 40.0
	_stagger(0.75 if heavy else 0.42, from_pos, 3.2 if heavy else 1.4, "Hit_B" if heavy else "Hit_A")
	return "hit"

func _stagger(dur: float, from_pos: Vector3, push: float, anim_name: String) -> void:
	state = "hit"
	state_t = 0.0
	_hit_len = dur
	blocking = false
	sprinting = false
	attack = {}
	swing_rest()
	_knock = -_flat_to(from_pos).normalized() * push
	rig.play(anim_name, 0.05, 1.0, true)

func _state_hit(delta: float) -> void:
	_knock = _knock.move_toward(Vector3.ZERO, 9.0 * delta)
	velocity.x = _knock.x
	velocity.z = _knock.z
	# A roll can get you out of the back end of a stagger
	if state_t > _hit_len * 0.7 and Pad.consume("dodge"):
		if start_dodge():
			return
	if state_t >= _hit_len:
		state = "move"
		state_t = 0.0

# ---- Dying, and waking at a shrine ----

func die() -> void:
	if dead:
		return
	dead = true
	hp = 0.0
	state = "dead"
	state_t = 0.0
	_dead_t = 0.0
	iframes = false
	blocking = false
	lock_target = null
	velocity = Vector3.ZERO
	rig.play("Death_A", 0.1, 0.8, true)
	Sfx.play("armor", global_position, 0.0)
	stats_changed.emit()
	if world:
		world.on_player_died(self)

func _state_dead(delta: float) -> void:
	_dead_t += delta
	velocity.x = 0.0
	velocity.z = 0.0

## Wakes at [where], facing [facing].
func revive(where: Vector3, facing: Vector3) -> void:
	dead = false
	state = "move"
	state_t = 0.0
	global_position = where
	velocity = Vector3.ZERO
	face_now(facing)
	refill()
	rig.play("Idle", 0.0)

# ---- Resting at a shrine ----

func sit_down() -> void:
	state = "rest"
	state_t = 0.0
	velocity = Vector3.ZERO
	lock_target = null
	blocking = false
	rig.play("Sit_Floor_Down", 0.2, 1.0, true)

func stand_up() -> void:
	if state == "rest":
		rig.play("Sit_Floor_StandUp", 0.15, 1.3, true)
		state = "pickup"
		state_t = 0.0

func _state_rest(_delta: float) -> void:
	velocity.x = 0.0
	velocity.z = 0.0
	if rig.current == "Sit_Floor_Down" and rig.done():
		rig.play("Sit_Floor_Idle", 0.2)

## A short animation that holds you in place (picking something up, standing).
func busy(anim_name: String, speed := 1.4) -> void:
	state = "pickup"
	state_t = 0.0
	velocity = Vector3.ZERO
	rig.play(anim_name, 0.12, speed, true)

func _state_pickup(_delta: float) -> void:
	velocity.x = 0.0
	velocity.z = 0.0
	if rig.done() or state_t > 1.4:
		state = "move"
		state_t = 0.0

# ---- Locking on ----

func toggle_lock() -> void:
	if lock_target:
		lock_target = null
		return
	lock_target = _best_target(0)
	if lock_target:
		Sfx.play_ui("ui", -12.0, 1.4)

func switch_lock(side: int) -> void:
	if lock_target == null:
		return
	var t := _best_target(side)
	if t:
		lock_target = t

func _best_target(side: int) -> Actor:
	if world == null:
		return null
	var best: Actor = null
	var best_score := INF
	var yaw := cam.yaw if cam else rotation.y
	var view := Vector3(-sin(yaw), 0.0, -cos(yaw))
	var right := Vector3(cos(yaw), 0.0, -sin(yaw))
	var cur_side := 0.0
	if lock_target and side != 0:
		cur_side = right.dot(_flat_to(lock_target.global_position).normalized())
	for e in world.enemies_near(global_position, LOCK_RANGE):
		if e.dead or e == lock_target:
			continue
		var to := _flat_to(e.global_position)
		var d := to.length()
		var ang := view.angle_to(to.normalized()) if d > 0.01 else 0.0
		if side == 0 and ang > deg_to_rad(75.0) and d > 5.0:
			continue
		if side != 0:
			var s := right.dot(to.normalized())
			if (s - cur_side) * side <= 0.02:
				continue
		if not world.has_line_of_sight(chest(), e.chest()):
			continue
		var score := d + ang * 9.0
		if score < best_score:
			best_score = score
			best = e
	return best

func _check_lock() -> void:
	if lock_target == null:
		return
	if not is_instance_valid(lock_target) or lock_target.dead or _flat_to(lock_target.global_position).length() > LOCK_RANGE + 6.0:
		lock_target = null

# ---- Footsteps ----

func _footsteps(delta: float) -> void:
	if not is_on_floor() or state in ["dead", "rest"]:
		return
	var v := Vector2(velocity.x, velocity.z).length()
	if v < 0.8:
		_step_t = 0.0
		return
	_step_t += delta * v
	var stride := 1.25 if v < 3.0 else 1.75
	if _step_t >= stride:
		_step_t = 0.0
		var surface: String = world.surface_at(global_position) if world else "dirt"
		Sfx.play("step_" + surface, global_position, -9.0 if v < 3.0 else -5.0)
		if armor_id == "knight" and randf() < 0.5:
			Sfx.play("armor", global_position + Vector3.UP, -16.0)
