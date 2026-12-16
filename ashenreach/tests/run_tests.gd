extends Node
## Headless checks of the whole game: the world builds, the knight moves, rolls, fights, blocks and parries, the
## enemies see, chase and strike, death drops your embers and resting brings back the dead, levelling and gear work,
## the boss fight runs through both phases, saves round-trip, and the touch controls do what they should.
## Prints "ALL TESTS PASSED" at the end, or the failures.

var failures := 0
var world: World
var hud: Hud
var player: Player
var stage := "start"

func check(ok: bool, what: String) -> void:
	if ok:
		print("  ok   ", what)
	else:
		failures += 1
		print("  FAIL ", what)

func _ready() -> void:
	# A script error inside a test stops it without ending the run, so a watchdog reports where it stopped.
	get_tree().create_timer(780.0).timeout.connect(func() -> void:
		print("TESTS STUCK in stage: ", stage)
		get_tree().quit(2))
	_run.call_deferred()

func begin(what: String) -> void:
	stage = what
	print("== ", what, " (", Time.get_ticks_msec() / 1000, " s)")

func secs(t: float) -> void:
	await get_tree().create_timer(t).timeout

func frames(n: int) -> void:
	for i in n:
		await get_tree().physics_frame

func _run() -> void:
	var t0 := Time.get_ticks_msec()
	GameState.reset_game()
	GameState.started = true
	world = World.new()
	world.name = "World"
	get_tree().root.add_child(world)
	world.freeze_time = true
	world._rain_timer = 99999.0
	hud = Hud.new()
	hud.name = "Hud"
	get_tree().root.add_child(hud)
	hud.setup(world)
	world.hud = hud
	player = world.player
	print("world built in %d ms" % (Time.get_ticks_msec() - t0))
	await secs(1.0)
	begin("world")
	await _test_world()
	begin("movement")
	await _test_movement()
	begin("roll")
	await _test_roll()
	begin("attack")
	await _test_attack()
	begin("block_parry")
	await _test_block_parry()
	begin("backstab")
	await _test_backstab()
	begin("enemy_ai")
	await _test_enemy_ai()
	begin("archer")
	await _test_archer()
	begin("death")
	await _test_death()
	begin("rest_and_level")
	await _test_rest_and_level()
	begin("gear")
	await _test_gear()
	begin("boss")
	await _test_boss()
	begin("save")
	_test_save()
	begin("touch")
	await _test_touch()
	begin("graphics")
	await _test_graphics()
	print("total %.1f s" % ((Time.get_ticks_msec() - t0) / 1000.0))
	print("ALL TESTS PASSED" if failures == 0 else "TESTS FAILED: %d" % failures)
	get_tree().quit(0 if failures == 0 else 1)

# ---- Helpers ----

func reset_player(at: Vector3, facing := Vector3(0, 0, -1)) -> void:
	Pad.clear()
	player.revive(world.at(at.x, at.z, 0.1), facing)
	player.lock_target = null
	world.cam.snap_behind()

## Puts an enemy of [kind] at [p] facing [facing] (thinking or not).
func enemy_at(kind: String, p: Vector3, facing: Vector3, thinking := true) -> Enemy:
	var e := Enemy.new()
	world.add_child(e)
	e.setup(world, kind, world.at(p.x, p.z, 0.05), Actor.yaw_of(facing))
	e.player = player
	world.enemies.append(e)
	e.set_physics_process(thinking)
	return e

func clear_enemies_near(p: Vector3, r: float) -> void:
	for e in world.enemies.duplicate():
		if is_instance_valid(e) and not (e is Boss) and e.global_position.distance_to(p) < r:
			world.enemies.erase(e)
			e.queue_free()
	await frames(2)

## A quiet spot on the forest road, with nobody near.
func quiet_spot() -> Vector3:
	return world.at(-100.0, 104.0)

# ---- The world ----

func _test_world() -> void:
	print("-- the world")
	check(world.terrain.heights.size() == Terrain.N * Terrain.N, "the land is built (%d heights)" % world.terrain.heights.size())
	var forest: Forest = world.get_node("Forest")
	check(forest.tree_count > 400, "a forest grows (%d trees)" % forest.tree_count)
	check(world.shrines.size() == 3, "three shrines")
	check(world.enemies.size() >= 30, "the dead are at their posts (%d)" % world.enemies.size())
	check(world.boss != null, "the Warden waits in the keep")
	var g := world.ground(player.global_position.x, player.global_position.z)
	check(absf(player.global_position.y - g) < 0.6 and player.is_on_floor(), "the knight stands on the ground at the glade")
	var stuck := 0
	for e in world.enemies:
		var gy: float = world.ground(e.global_position.x, e.global_position.z)
		if absf(e.global_position.y - gy) > 1.5:
			stuck += 1
			print("    off the ground: %s at %s (ground %.1f)" % [e.name, str(e.global_position), gy])
	check(stuck == 0, "every enemy stands on the ground (%d off it)" % stuck)
	var anim := player.rig.anim
	check(anim.get_animation("Idle").loop_mode == Animation.LOOP_LINEAR, "idle and walking loop")

# ---- Moving ----

func _test_movement() -> void:
	print("-- moving")
	var spot := quiet_spot()
	await clear_enemies_near(spot, 30.0)
	reset_player(spot)
	await frames(10)
	var start := player.global_position
	Pad.move = Vector2(0, 1)
	await secs(1.2)
	var ran := Vector2(player.global_position.x - start.x, player.global_position.z - start.z).length()
	check(ran > 3.5, "pushing the stick runs (%.1f m in 1.2 s)" % ran)
	check(player.rig.current in ["Running_A", "Walking_A"], "with a running animation (%s)" % player.rig.current)
	var st0 := player.stamina
	Pad.dodge_held = true
	await secs(1.2)
	var v := Vector2(player.velocity.x, player.velocity.z).length()
	check(player.sprinting and v > 5.5, "holding dodge sprints (%.1f m/s)" % v)
	check(player.stamina < st0 - 5.0, "sprinting tires (stamina %.0f to %.0f)" % [st0, player.stamina])
	Pad.dodge_held = false
	Pad.move = Vector2.ZERO
	await secs(0.8)
	var v2 := Vector2(player.velocity.x, player.velocity.z).length()
	check(v2 < 0.5, "letting go comes to a stop (%.2f m/s)" % v2)
	check(player.rig.current == "Idle", "and stands idle")

func _test_roll() -> void:
	print("-- rolling")
	reset_player(quiet_spot())
	await secs(1.2)
	var start := player.global_position
	var st0 := player.stamina
	Pad.move = Vector2(1, 0)
	Pad.press("dodge")
	await frames(3)
	Pad.move = Vector2.ZERO
	check(player.state == "dodge", "tapping dodge rolls")
	await secs(0.15)
	check(player.iframes, "invulnerable mid-roll")
	var res := player.take_hit({"damage": 50.0, "poise": 20.0, "pos": player.global_position + Vector3(2, 0, 0), "kind": "light"})
	check(res == "dodged" and player.hp == player.max_hp, "a blow mid-roll passes through (%s)" % res)
	await secs(0.6)
	var moved := Vector2(player.global_position.x - start.x, player.global_position.z - start.z).length()
	check(moved > 2.5 and moved < 5.0, "the roll carries about 3.5 m (%.1f m)" % moved)
	check(player.stamina < st0, "rolling costs stamina")
	check(player.state == "move" and not player.iframes, "and ends")

# ---- Fighting ----

func _test_attack() -> void:
	print("-- attacking")
	var spot := quiet_spot()
	reset_player(spot, Vector3(0, 0, -1))
	await secs(1.0)
	var e := enemy_at("thrall", player.global_position + Vector3(0, 0, -1.7), Vector3(0, 0, 1), false)
	await frames(5)
	var hp0 := e.hp
	Pad.press("attack")
	await secs(0.9)
	check(e.hp < hp0, "a swing of the sword strikes the skeleton in front (%.0f to %.0f)" % [hp0, e.hp])
	var hp1 := e.hp
	Pad.press("attack")
	await secs(0.45)
	Pad.press("attack")
	await secs(0.5)
	check(player.combo >= 1 or e.hp < hp1, "attacks chain into a combo")
	await secs(1.0)
	var emb := GameState.embers
	var guard := 0
	while not e.dead and guard < 12:
		Pad.press("heavy")
		await secs(1.3)
		guard += 1
	check(e.dead, "struck down")
	check(GameState.embers > emb, "and it leaves embers (%d to %d)" % [emb, GameState.embers])
	var far := enemy_at("thrall", player.global_position + Vector3(0, 0, -6.0), Vector3(0, 0, 1), false)
	await frames(3)
	Pad.press("attack")
	await secs(1.0)
	check(far.hp == far.max_hp, "a swing doesn't reach six metres")
	world.enemies.erase(far)
	far.queue_free()

func _test_block_parry() -> void:
	print("-- blocking and parrying")
	var spot := quiet_spot()
	reset_player(spot, Vector3(0, 0, -1))
	await secs(1.0)
	var e := enemy_at("knight", player.global_position + Vector3(0, 0, -2.0), Vector3(0, 0, 1), false)
	e.alerted = true
	await frames(3)
	Pad.block_held = true
	await frames(5)
	var hp0 := player.hp
	var st0 := player.stamina
	var res := player.take_hit({"damage": 60.0, "poise": 20.0, "from": e, "pos": e.global_position, "kind": "light", "parryable": true})
	check(res == "blocked", "a blow from the front on a raised shield is blocked (%s)" % res)
	check(hp0 - player.hp < 15.0 and player.stamina < st0, "costing stamina, little health (%.0f hp, %.0f stamina)" % [hp0 - player.hp, st0 - player.stamina])
	var behind := player.take_hit({"damage": 30.0, "poise": 10.0, "from": e, "pos": player.global_position + Vector3(0, 0, 3.0), "kind": "light"})
	check(behind == "hit", "but not from behind")
	Pad.block_held = false
	await secs(1.0)
	player.hp = player.max_hp
	Pad.press("parry")
	await frames(6)
	check(player.parry_active(), "the parry's window opens")
	var p := player.take_hit({"damage": 60.0, "poise": 20.0, "from": e, "pos": e.global_position, "kind": "light", "parryable": true})
	check(p == "parried" and player.hp == player.max_hp, "a blow in the window is parried (%s)" % p)
	check(e.state == "stunned", "throwing the knight off balance (%s)" % e.state)
	e.set_physics_process(true)
	await secs(0.5)
	var hp1 := e.hp
	Pad.press("attack")
	await secs(1.6)
	check(e.hp < hp1 - 100.0 or e.dead, "and a critical strike follows (%.0f damage)" % (hp1 - e.hp))
	await secs(1.5)
	if not e.dead:
		e.state = "chase"
		Pad.press("parry")
		await secs(0.5)
		var late := player.take_hit({"damage": 20.0, "poise": 5.0, "from": e, "pos": e.global_position, "kind": "light", "parryable": true})
		check(late != "parried", "a mistimed parry is no parry (%s)" % late)
	world.enemies.erase(e)
	e.queue_free()

func _test_backstab() -> void:
	print("-- backstab")
	var spot := quiet_spot()
	reset_player(spot, Vector3(0, 0, -1))
	player.refill()
	await secs(1.0)
	var e := enemy_at("knight", player.global_position + Vector3(0, 0, -1.4), Vector3(0, 0, -1), true)
	e.state = "idle"
	await frames(2)
	check(e.crit_open(player), "an unaware enemy, from behind, is open to a backstab")
	var hp0 := e.hp
	Pad.press("attack")
	await secs(1.6)
	check(hp0 - e.hp > 120.0 or e.dead, "a backstab deals heavy damage (%.0f)" % (hp0 - e.hp))
	world.enemies.erase(e)
	e.queue_free()

func _test_enemy_ai() -> void:
	print("-- enemies")
	var spot := quiet_spot()
	reset_player(spot, Vector3(0, 0, -1))
	player.max_hp = 5000.0
	player.hp = 5000.0
	await secs(0.5)
	var e := enemy_at("knight", player.global_position + Vector3(0, 0, -9.0), Vector3(0, 0, 1), true)
	var states := {}
	var glinted := false
	var got_close := false
	for i in 140:
		await secs(0.1)
		states[e.state] = true
		if e.rig._glint > 0.0:
			glinted = true
		if e.dist_to_player() < 3.0:
			got_close = true
		if player.hp < 5000.0:
			break
	check(e.alerted, "a grave knight sees the knight")
	check(got_close, "closes in")
	check(states.has("attack"), "and attacks (states: %s)" % ", ".join(states.keys()))
	check(glinted, "its blows are telegraphed (a glint before the strike)")
	check(player.hp < 5000.0, "and the blow lands on a knight who stands still")
	world.enemies.erase(e)
	e.queue_free()
	var d := Enemy.new()
	world.add_child(d)
	d.setup(world, "thrall", world.at(spot.x + 6.0, spot.z, 0.05), 0.0, [], true)
	d.player = player
	world.enemies.append(d)
	await secs(0.3)
	check(d.state in ["waking", "chase"], "the dead lying in wait rise as you pass (%s)" % d.state)
	await secs(2.6)
	check(d.state != "dormant" and d.alerted, "and come for you")
	world.enemies.erase(d)
	d.queue_free()
	player.equip_all()
	player.refill()

func _test_archer() -> void:
	print("-- archers")
	var spot := quiet_spot()
	reset_player(spot, Vector3(0, 0, -1))
	player.max_hp = 5000.0
	player.hp = 5000.0
	await secs(0.5)
	var a := enemy_at("archer", player.global_position + Vector3(0, 0, -11.0), Vector3(0, 0, 1), true)
	var saw_bolt := false
	for i in 120:
		await secs(0.1)
		for c in world.get_children():
			if c is Bolt:
				saw_bolt = true
		if player.hp < 5000.0:
			break
	check(saw_bolt, "a bone archer shoots crossbow bolts")
	check(player.hp < 5000.0, "that strike a knight who stands still")
	world.enemies.erase(a)
	a.queue_free()
	player.equip_all()
	player.refill()

# ---- Death, resting, levelling ----

func _test_death() -> void:
	print("-- dying")
	var spot := quiet_spot()
	reset_player(spot)
	await secs(0.5)
	GameState.embers = 500
	player.hp = 1.0
	var died_at := player.global_position
	player.take_hit({"damage": 50.0, "poise": 20.0, "pos": player.global_position + Vector3(1, 0, 0), "kind": "light"})
	check(player.dead, "a mortal blow kills")
	await secs(4.5)
	check(not player.dead and player.hp == player.max_hp, "you wake again")
	var shrine: Shrine = world.shrines[GameState.shrine]
	check(player.global_position.distance_to(shrine.global_position) < 5.0, "at the shrine you last rested at")
	check(GameState.embers == 0 and world.stain != null, "your embers left where you fell")
	if world.stain:
		check(world.stain.global_position.distance_to(died_at) < 1.5 and world.stain.amount == 500, "all 500 of them")
		player.global_position = world.stain.global_position + Vector3(0.8, 0.3, 0)
		await secs(0.5)
		check(player.interact_target == world.stain, "you can reach them")
		Pad.press("interact")
		await secs(0.5)
		check(GameState.embers == 500, "and take them back")

func _test_rest_and_level() -> void:
	print("-- resting and levelling")
	var shrine: Shrine = world.shrines["glade"]
	reset_player(shrine.wake_point())
	await secs(0.5)
	var before := world.enemies.size()
	var victim: Enemy = null
	for e in world.enemies:
		if is_instance_valid(e) and not (e is Boss) and not e.dead:
			victim = e
			break
	victim.die(player)
	await secs(0.2)
	player.hp = 50.0
	GameState.flasks = 0
	shrine.interact(player)
	await secs(1.0)
	check(player.state == "rest", "sitting by the fire")
	check(player.hp == player.max_hp and GameState.flasks == GameState.flasks_max, "health and flasks restored")
	check(world.enemies.size() >= before, "the dead are back at their posts (%d)" % world.enemies.size())
	check(hud.menu_open(), "the shrine's menu is open")
	GameState.embers = GameState.level_cost() + 10
	var hp0 := GameState.max_hp()
	check(GameState.level_up("vigor"), "embers buy a level")
	check(GameState.level == 2 and GameState.max_hp() > hp0, "vigor raises health (%.0f to %.0f)" % [hp0, GameState.max_hp()])
	check(not GameState.level_up("vigor"), "and you can't level without embers")
	hud.leave_rest()
	await secs(1.5)
	check(player.state == "move", "and get up again")
	check(player.max_hp == GameState.max_hp(), "stronger")

func _test_gear() -> void:
	print("-- gear")
	var p: Pickup = null
	for it in world.interactables:
		if is_instance_valid(it) and it is Pickup and it.item == "weapon:greatsword":
			p = it
	check(p != null, "a greatsword lies in the hidden grove")
	if p == null:
		return
	reset_player(p.global_position + Vector3(1.0, 0, 0))
	await clear_enemies_near(p.global_position, 30.0)
	await secs(0.6)
	check(player.interact_target == p, "you can reach it")
	Pad.press("interact")
	await secs(1.0)
	check(GameState.owned_weapons.has("greatsword"), "and take it")
	GameState.weapon = "greatsword"
	player.equip_all()
	check(player.weapon_id == "greatsword" and player.two_handed() and player.shield_id == "", "equipped, two-handed, no shield")
	await secs(1.6)
	var e := enemy_at("thrall", player.global_position + player.forward() * 1.9, -player.forward(), false)
	await frames(3)
	var hp0 := e.hp
	Pad.press("attack")
	await secs(1.3)
	check(e.hp < hp0 - 60.0 or e.dead, "the greatsword hits hard (%.0f)" % (hp0 - e.hp))
	world.enemies.erase(e)
	e.queue_free()
	GameState.owned_armor.append("barbarian")
	GameState.armor = "barbarian"
	player.equip_all()
	check(player.armor_id == "barbarian" and player.rig.model != null, "armour changes the knight's look")
	GameState.weapon = "longsword"
	GameState.armor = "knight"
	player.equip_all()

# ---- The boss ----

func _test_boss() -> void:
	print("-- the Hollow Warden")
	var b := world.boss
	var gate_p := world.gate.global_position
	reset_player(gate_p + Vector3(0, 0, 2.0), Vector3(0, 0, -1))
	await clear_enemies_near(gate_p, 25.0)
	player.max_hp = 99999.0
	player.hp = 99999.0
	await secs(0.6)
	check(player.interact_target == world.gate, "the fog gate is before you")
	Pad.press("interact")
	await secs(0.5)
	check(world.boss_fight and b.fight_started, "passing the fog starts the fight")
	check(player.global_position.z < gate_p.z, "you're inside")
	check(hud.touch._boss == b, "the Warden's health shows")
	var seen := {}
	for i in 80:
		await secs(0.1)
		seen[b.state] = true
		player.hp = 99999.0
	check(seen.has("chase") or seen.has("attack"), "it comes for you (%s)" % ", ".join(seen.keys()))
	b.take_hit({"damage": b.max_hp * 0.5, "poise": 10.0, "from": player, "pos": player.global_position, "kind": "heavy"})
	await secs(0.3)
	check(b.phase == 2 and b.state == "roar", "below half, it roars into its second phase (%s)" % b.state)
	check(b.rig.weapon_glow > 0.0, "its axe catches fire")
	for i in 80:
		await secs(0.1)
		player.hp = 99999.0
	b.take_hit({"damage": b.max_hp * 0.2, "poise": 10.0, "from": player, "pos": player.global_position, "kind": "heavy"})
	var summoned := false
	for i in 120:
		await secs(0.1)
		player.hp = 99999.0
		for c in world.get_children():
			if c is Enemy and str(c.name).begins_with("Summoned"):
				summoned = true
		if summoned:
			break
	check(summoned, "it calls up the dead")
	var emb := GameState.embers
	b.take_hit({"damage": b.max_hp, "poise": 10.0, "from": player, "pos": player.global_position, "kind": "heavy"})
	await secs(0.5)
	check(b.dead and GameState.boss_dead, "the Warden falls")
	check(GameState.embers >= emb + 3000, "leaving a hoard of embers")
	check(not world.gate.visible, "and the fog lifts")
	player.equip_all()
	player.refill()

func _test_save() -> void:
	print("-- saving")
	GameState.embers = 1234
	GameState.level = 7
	GameState.owned_weapons = ["longsword", "axe"]
	var d := GameState.to_dict()
	GameState.save_game()
	GameState.reset_game()
	check(GameState.embers == 0, "(state cleared)")
	check(GameState.load_game(), "the save loads")
	check(GameState.embers == 1234 and GameState.level == 7 and GameState.owned_weapons.has("axe"), "with everything as it was")
	check(JSON.stringify(GameState.to_dict()) == JSON.stringify(d), "exactly")

# ---- Touch ----

func _test_touch() -> void:
	print("-- touch controls")
	var t := hud.touch
	reset_player(quiet_spot())
	await frames(3)
	# (a headless run has no window, so the layer goes by its fallback screen size)
	var size := t.screen()
	var inside := true
	for b: Dictionary in t.buttons:
		var bp: Vector2 = b["pos"]
		if bp.x < 0.0 or bp.y < 0.0 or bp.x > size.x or bp.y > size.y:
			inside = false
	check(size.x >= 1000.0 and inside, "the buttons are laid out on the screen (%s)" % str(size))
	t._touch(0, Vector2(220, size.y - 200), true)
	t._drag(0, Vector2(220, size.y - 280), Vector2(0, -80))
	check(Pad.move.y > 0.5, "pushing the stick up moves forward (%s)" % str(Pad.move))
	Pad.look = Vector2.ZERO
	var atk: Dictionary = t.button("attack")
	t._touch(1, atk["pos"], true)
	t._drag(1, atk["pos"] + Vector2(30, 0), Vector2(30, 0))
	check(Pad.pending("attack"), "tapping ATTACK attacks")
	check(Pad.look == Vector2.ZERO, "and dragging off a button doesn't turn the camera")
	t._touch(1, atk["pos"], false)
	Pad.consume("attack")
	t._touch(2, Vector2(size.x * 0.62, size.y * 0.3), true)
	t._drag(2, Vector2(size.x * 0.62 + 40, size.y * 0.3), Vector2(40, 0))
	check(Pad.look.x > 0.0, "dragging on the right turns the camera")
	t._touch(2, Vector2.ZERO, false)
	t._touch(0, Vector2.ZERO, false)
	check(Pad.move == Vector2.ZERO, "lifting the thumb stops")
	var blk: Dictionary = t.button("block")
	t._touch(3, blk["pos"], true)
	check(Pad.block_held, "holding BLOCK blocks")
	t._touch(3, blk["pos"], false)
	check(not Pad.block_held, "letting go lowers the shield")
	var dg: Dictionary = t.button("dodge")
	t._touch(4, dg["pos"], true)
	t._touch(4, dg["pos"], false)
	check(Pad.pending("dodge"), "a tap on DODGE rolls")
	Pad.clear()
	var r0: float = t.button("attack")["r"]
	GameState.set_setting("button_scale", 1.3)
	check(float(t.button("attack")["r"]) > r0 * 1.2, "the button size setting works")
	GameState.set_setting("button_scale", 1.0)

func _test_graphics() -> void:
	print("-- graphics and the hour")
	for g in ["low", "high", "medium"]:
		GameState.set_setting("graphics", g)
		await frames(2)
	check(world.sun.shadow_enabled, "presets apply (medium: shadows on)")
	world.time_of_day = 0.0
	world._update_light(0.0)
	check(world.is_night() and world.moon.light_energy > 0.1, "night falls, by moonlight")
	world.time_of_day = 0.5
	world._update_light(0.0)
	check(not world.is_night() and world.sun.light_energy > 1.0, "and day returns")
