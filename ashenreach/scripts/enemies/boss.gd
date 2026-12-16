class_name Boss
extends Enemy
## The Hollow Warden: a giant skeleton knight with a great axe, waiting in the ruined keep. Sweeps, overhead slams
## that crack the ground, a leaping chop from afar, a spinning flurry and a lunging thrust. Below half health it
## roars, its axe catches fire, it moves faster, chains its blows together and calls the dead up out of the ground.

signal phase_changed(phase: int)
signal defeated

var phase := 1
var arena_center := Vector3.ZERO
var arena_radius := 24.0
var fight_started := false
var _summoned := false
var _roared := false

func setup_boss(world_node: Node, pos: Vector3, yaw: float, center: Vector3, r: float) -> void:
	setup(world_node, "warden", pos, yaw)
	arena_center = center
	arena_radius = r
	leash = 9999.0
	rig.play("Idle_Combat", 0.0)

## The knight has come through the fog: the fight begins.
func begin_fight() -> void:
	if fight_started or dead:
		return
	fight_started = true
	alerted = true
	state = "intro"
	state_t = 0.0
	rig.play("Taunt", 0.2, 0.8, true)
	Sfx.play("boss", chest(), 4.0, 0.7)

func _sense() -> void:
	# Waits on its throne until the fight begins
	if not fight_started:
		return
	if not _player_ok():
		return

func _state_idle(delta: float) -> void:
	_slow_down(delta)
	rig.play("Idle_Combat", 0.3)

func _state_other(delta: float) -> void:
	match state:
		"intro":
			_slow_down(delta)
			if _player_ok():
				turn_towards(_to_player(), 3.0, delta)
			if state_t > 1.6:
				state = "chase"
				state_t = 0.0
				cooldown = 0.6
		"roar":
			_slow_down(delta)
			if state_t > 0.9 and not _roared:
				_roared = true
				world.shockwave(self, global_position, 8.5, 25.0, true)
				Sfx.play("boss", chest(), 6.0, 0.6)
			if state_t > 2.6:
				state = "chase"
				state_t = 0.0
				cooldown = 0.2
		"summon":
			_slow_down(delta)
			if state_t > 1.3 and not _summoned:
				_summoned = true
				world.summon_thralls(self, 2)
			if state_t > 2.8:
				state = "chase"
				state_t = 0.0

func _state_chase(delta: float) -> void:
	if phase == 2 and not _summoned and hp < max_hp * 0.4 and _player_ok() and dist_to_player() > 5.0:
		state = "summon"
		state_t = 0.0
		rig.play("Spellcast_Summon", 0.2, 1.6, true)
		Sfx.play("boss", chest(), 2.0, 0.8)
		return
	super._state_chase(delta)
	# Never leaves its ruin
	var off := global_position - arena_center
	off.y = 0.0
	if off.length() > arena_radius - 2.0:
		velocity -= off.normalized() * 3.0

func take_hit(hit: Dictionary) -> String:
	if not fight_started:
		begin_fight()
	var res := super.take_hit(hit)
	if not dead and phase == 1 and hp < max_hp * 0.55:
		_phase_two()
	return res

func take_crit(p: Player, dmg: float) -> void:
	super.take_crit(p, dmg)
	if not dead and phase == 1 and hp < max_hp * 0.55:
		_phase_two()

func _phase_two() -> void:
	phase = 2
	speed_mult = 1.15
	rig.weapon_glow = 1.6
	attack = {}
	swing_rest()
	state = "roar"
	state_t = 0.0
	_roared = false
	rig.play("Taunt_Longer", 0.15, 1.15, true)
	phase_changed.emit(2)

func _end_attack() -> void:
	var was := str(attack.get("id", ""))
	super._end_attack()
	# In its fury it chains a sweep into a slam
	if phase == 2 and was == "sweep" and randf() < 0.6 and _player_ok() and dist_to_player() < 6.5:
		for a in cfg["attacks"]:
			if str(a.get("id", "")) == "slam":
				start_attack(a)
				return
	if phase == 2:
		cooldown *= 0.6

func die(killer) -> void:
	if dead:
		return
	super.die(killer)
	rig.weapon_glow = 0.0
	defeated.emit()
