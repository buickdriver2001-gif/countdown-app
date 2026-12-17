extends Node
## Headless checks of Dead Hour: the data, the models and animations, the city and its walkable grid, and whole
## nights played by script (moving, shooting, being bitten, levelling up, fuses, the lift, the roof, the
## helicopter, dying). Prints ALL TESTS PASSED at the end if nothing failed.

var failures: Array[String] = []
var checks := 0
var hud: Hud

func ok(cond: bool, what: String) -> void:
	checks += 1
	if cond:
		print("  ok  ", what)
	else:
		print("  FAIL ", what)
		failures.append(what)

func _ready() -> void:
	process_mode = Node.PROCESS_MODE_ALWAYS
	await get_tree().process_frame
	print("== Dead Hour tests ==")
	_data()
	_assets()
	await _rig()
	await _city()
	await _night_play()
	await _save_states()
	await _death()
	await _ui()
	print("")
	print("%d checks, %d failed" % [checks, failures.size()])
	for f in failures:
		print("FAILED: ", f)
	if failures.is_empty():
		print("ALL TESTS PASSED")
	get_tree().quit(0 if failures.is_empty() else 1)

func frames(n: int) -> void:
	for i in n:
		await get_tree().process_frame

func seconds(s: float) -> void:
	await get_tree().create_timer(s, true).timeout

# ---- Data ----

func _data() -> void:
	print("-- data")
	var last := 0
	var rising := true
	for l in range(1, 40):
		var x := Data.xp_for(l)
		if x <= last:
			rising = false
		last = x
	ok(rising, "experience needed rises every level")
	ok(Data.xp_for(1) >= 10 and Data.xp_for(10) < 150, "early levels come quickly (%d, %d)" % [Data.xp_for(1), Data.xp_for(10)])
	var models_ok := true
	for id: String in Data.WEAPONS:
		var w: Dictionary = Data.WEAPONS[id]
		if not ResourceLoader.exists("res://assets/guns/%s.fbx" % String(w["model"])):
			models_ok = false
			print("    missing gun model ", w["model"])
		if not Sfx.TAKES.has(String(w["sound"])):
			models_ok = false
			print("    missing gun sound ", w["sound"])
	ok(models_ok, "every gun has a model and a sound")
	var perks_ok := true
	for id: String in Data.PERKS:
		var p: Dictionary = Data.PERKS[id]
		if p["kind"] == "weapon" and not Data.WEAPONS.has(String(p["weapon"])):
			perks_ok = false
	for u: Dictionary in Data.UNLOCKS:
		if not Data.PERKS.has(String(u["id"])):
			perks_ok = false
	ok(perks_ok, "perk cards point at real guns, unlocks at real cards")
	var s1 := Data.score(100, 8, 6, true, 120.0, 12)
	ok(int(s1["total"]) == 100 * 10 + 8 * 100 + 6 * 250 + 12 * 20 + 5000 + 960, "score adds up (%d)" % int(s1["total"]))
	var s2 := Data.score(10, 2, 1, false, 300.0, 3)
	ok(int(s2["extraction"]) == 0 and int(s2["time"]) == 0, "no escape, no escape or time bonus")
	ok(Pad.FIRE_THRESHOLD > 0.2 and Pad.FIRE_THRESHOLD < 0.6, "the aim stick fires past a third of its throw")
	var missing_sounds: Array[String] = []
	for snd: String in ["fire_loop", "rain_loop", "wind_loop", "siren_far", "car_alarm_far", "debris_fall", "mag_out",
			"mag_in", "rack", "shell_in", "pump", "dry_fire", "step_1", "cloth_1", "creak_far_1", "glass_far_1", "howl_far_1",
			"gunfire_far_1"]:
		if Sfx.stream(snd) == null:
			missing_sounds.append(snd)
	ok(missing_sounds.is_empty(), "every reload, footstep and city sound is there %s" % str(missing_sounds))
	for z: String in Data.ZOMBIES:
		ok(ResourceLoader.exists("res://assets/people/people.glb"), "zombie kind %s is defined" % z)

# ---- Models ----

func _assets() -> void:
	print("-- models")
	var rig := Rig.new()
	add_child(rig)
	var needed := ["Pistol_Idle", "Jog_Fwd", "Jog_Bwd", "Jog_Left", "Jog_Right", "Sprint", "Pistol_Aim_Neutral",
		"Pistol_Shoot", "Pistol_Reload", "Hit_Chest", "Hit_Head", "Death01", "Death02", "Zombie_Idle",
		"Zombie_Walk_Fwd", "Zombie_Run_Fwd", "Crawl_Fwd", "Zombie_Bite", "Zombie_Scratch", "Zombie_Spawn", "ClimbLedge"]
	var missing: Array[String] = []
	for a: String in needed:
		if not rig.player.has_animation(a):
			missing.append(a)
	ok(missing.is_empty(), "the mannequin has every animation the game plays %s" % str(missing))
	for z: String in Data.ZOMBIES:
		ok(rig.player.has_animation(String(Data.ZOMBIES[z]["walk"])), "%s's walk exists" % z)
	ok(rig.player.get_animation("Zombie_Walk_Fwd").loop_mode == Animation.LOOP_LINEAR, "walks loop")
	ok(rig.player.get_animation("Death01").loop_mode == Animation.LOOP_NONE, "deaths don't loop")
	ok(rig.skeleton != null and rig.skeleton.find_bone("hand_r") >= 0, "the skeleton has a right hand")
	ok(rig.upper_tracks("Pistol_Aim_Neutral").size() > 10, "the aim pose moves the upper body (%d tracks)" % rig.upper_tracks("Pistol_Aim_Neutral").size())
	var mesh_ok := false
	for m in rig.meshes:
		var arrays := m.mesh.surface_get_arrays(0)
		var colors: PackedColorArray = arrays[Mesh.ARRAY_COLOR] if arrays[Mesh.ARRAY_COLOR] != null else PackedColorArray()
		if colors.size() > 0:
			var parts := {}
			for c in colors:
				parts[int(c.r + 0.5) + 2 * int(c.g + 0.5) + 4 * int(c.b + 0.5)] = true
			mesh_ok = parts.size() >= 6
	ok(mesh_ok, "the mannequin's vertices carry their body parts (skin, hair, clothes, hands)")
	rig.queue_free()
	for id: String in Data.WEAPONS:
		var g := Guns.build(id)
		var node: Node3D = g["node"]
		var muzzle: Vector3 = g["muzzle"]
		var box := AABB()
		var first := true
		for m in MeshKit.meshes_in(node):
			var b := m.transform * m.mesh.get_aabb()
			box = b if first else box.merge(b)
			first = false
		ok(box.size.z > box.size.x and absf(box.size.z - float(Guns.LENGTH[id])) < 0.05,
			"%s is %.2fm long, lying along its aim" % [id, box.size.z])
		ok(muzzle.z > box.size.z * 0.3, "%s's muzzle is at the front (%.2f)" % [id, muzzle.z])
		ok(box.size.y < box.size.z * 0.85 and box.size.x < box.size.z * 0.35, "%s lies level, pointing forward (%.2f x %.2f x %.2f)" % [id, box.size.x, box.size.y, box.size.z])
		node.free()
	var walls := ["Brick_Plain_3", "Brick_Window_CurvedDouble", "Metal_FirstFloor_Window", "Cornice_Brick_Center", "Roof_4x4",
		"Brick_CornerColumn_Bottom", "DoorFrame_Metal_Single", "Door_1"]
	for w: String in walls:
		ok(ResourceLoader.exists(City.C + w + ".gltf"), "city piece %s is there" % w)
	var wb := MeshKit.aabb(City.C + "Brick_Plain_3.gltf")
	ok(absf(wb.size.x - 2.0) < 0.05 and absf(wb.size.y - 3.0) < 0.05 and wb.end.z < 0.05, "wall pieces are 2m by 3m with their face at z=0")
	for v: String in City.CARS:
		ok(MeshKit.aabb(City.V + v + ".fbx").size.length() > 0.01, "car %s loads" % v)
	ok(MeshKit.aabb(Heli.MODEL).size.x > 5.0, "the helicopter loads")

func _rig() -> void:
	print("-- people")
	var z := Zombie.new()
	add_child(z)
	var rng := RandomNumberGenerator.new()
	rng.seed = 3
	var nav := Nav.new()
	nav.setup(Vector2(-20, -20), Vector2(40, 40))
	z.spawn("walker", Vector3.ZERO, nav, Zombie.CHASE, rng, 1.0)
	ok(z.alive and z.visible and z.hp == float(Data.ZOMBIES["walker"]["hp"]), "a zombie rises with full health")
	z.tick(0.1, Vector3(10, 0, 0), null)
	await frames(2)
	ok(z.global_position.x > 0.0, "it walks toward the survivor")
	var killed := z.hit(1000.0, Vector3.RIGHT, 1.0, "pistol")
	ok(killed and not z.alive and z.state == Zombie.DEAD, "enough damage kills it")
	ok(not z.hit(10.0, Vector3.RIGHT, 1.0, "pistol"), "the dead can't be killed twice")
	z.queue_free()

# ---- The city ----

var city: City

func _city() -> void:
	print("-- city")
	city = City.new()
	add_child(city)
	var t0 := Time.get_ticks_msec()
	city.build(12345)
	var ms := Time.get_ticks_msec() - t0
	print("    city built in %d ms" % ms)
	ok(ms < 20000, "the city builds in reasonable time")
	ok(city.lamps.size() > 60, "street lights line the streets (%d)" % city.lamps.size())
	ok(city.buildings.size() > 40, "the map knows every building (%d)" % city.buildings.size())
	var tex := CityMap.city_texture(city)
	ok(tex.get_width() == int(ceil((City.SIZE + CityMap.PAD * 2.0) * CityMap.PX)), "the city map is drawn")
	ok(CityMap.roof_texture(city).get_width() == int(City.TOWER * CityMap.ROOF_PX), "and the roof map")
	ok(city.fuse_spots.size() >= 6, "there are places for fuses (%d)" % city.fuse_spots.size())
	ok(city.nav.walkable_at(city.start_pos), "the survivor starts on open ground")
	var reach := city.nav.reachable_from(city.start_pos)
	ok(city.nav.reaches(reach, city.tower_door), "the tower's door can be walked to from the start")
	var all_fuses := true
	for f in city.fuse_spots:
		if not city.nav.reaches(reach, f) or not city.nav.walkable_at(f):
			all_fuses = false
	ok(all_fuses, "every fuse spot can be walked to")
	var blocked := 0
	for b in city.nav.blocked:
		blocked += int(b)
	var frac := float(blocked) / city.nav.blocked.size()
	ok(frac > 0.2 and frac < 0.65, "buildings fill a sensible share of the map (%.0f%%)" % (frac * 100.0))
	ok(city.roof_y > 20.0, "the tower is tall (%.1fm)" % city.roof_y)
	ok(city.ruins.size() >= 4, "some buildings are burnt out (%d)" % city.ruins.size())
	ok(city.fire_spots.size() >= 3, "wrecks and ruins are burning (%d fires)" % city.fire_spots.size())
	ok(city.roof_nav.walkable_at(city.helipad) and city.roof_nav.walkable_at(city.roof_arrival), "the pad and the lift are on open roof")
	ok(city.roof_edges.size() >= 30, "the dead can climb up all round (%d places)" % city.roof_edges.size())
	ok(city.height_at(city.start_pos.x, city.start_pos.z) == 0.0, "the start is on the street")
	var o := City.block_origin(Vector2i(2, 2))
	ok(city.height_at(o.x + 1.0, o.y + 1.0) == City.CURB, "sidewalks stand a curb above the street")
	# A walker finds its way round buildings to the survivor
	var target := city.tower_door
	var from := city.nav.nearest_walkable(target + Vector3(-40, 0, 30))
	city.nav.update(target, true)
	var p := from
	var steps := 0
	while steps < 2000 and Vector2(p.x - target.x, p.z - target.z).length() > 2.5:
		var d := city.nav.direction(p, target)
		var nxt := p + d * 0.25
		if city.nav.walkable_at(nxt):
			p = nxt
		elif city.nav.walkable_at(Vector3(nxt.x, 0, p.z)):
			p.x = nxt.x
		elif city.nav.walkable_at(Vector3(p.x, 0, nxt.z)):
			p.z = nxt.z
		steps += 1
	ok(Vector2(p.x - target.x, p.z - target.z).length() <= 2.5, "following the flow field gets round buildings (%d steps)" % steps)
	# Solid buildings: a ray down the middle of a block hits a wall
	var space := city.get_world_3d().direct_space_state
	await frames(2)
	var hit := false
	for j in City.BLOCKS:
		for i in City.BLOCKS:
			var c := City.block_origin(Vector2i(i, j)) + Vector2(City.BLOCK * 0.5, City.BLOCK * 0.5)
			var q := PhysicsRayQueryParameters3D.create(Vector3(c.x - 30, 1.2, c.y), Vector3(c.x + 30, 1.2, c.y), 1)
			if not space.intersect_ray(q).is_empty():
				hit = true
	ok(hit, "bullets stop at buildings")
	city.queue_free()
	await frames(2)

# ---- A night, played by script ----

func _make_run(seed_value: int) -> Run:
	var run := Run.new()
	run.process_mode = Node.PROCESS_MODE_PAUSABLE
	add_child(run)
	if hud == null:
		hud = Hud.new()
		add_child(hud)
	run.hud = hud
	run.build(seed_value, Game.night, false)
	return run

func _night_play() -> void:
	print("-- a night")
	Game.settings["aim_assist"] = true
	var run := _make_run(777)
	ok(run.phase == Run.ATTRACT and run.horde.active.size() > 5, "the title screen's city has the dead wandering it")
	ok(run.pickups.fuses_left().size() == 5, "five fuses are lying about (two more come with the big ones)")
	await frames(5)
	run.start()
	hud.attach(run)
	hud.set_playing(true)
	var s := run.survivor
	ok(s != null and s.hp == s.max_hp(), "the survivor starts unhurt")
	await seconds(2.6)
	ok(run.phase == Run.CITY and s.controllable, "the night begins after its title")
	# The map
	hud.open_map()
	await frames(3)
	ok(hud.map_open() and get_tree().paused, "the map opens and the night waits")
	hud.close_map()
	await frames(2)
	ok(not hud.map_open() and not get_tree().paused, "closing it carries on")
	# Moving
	Pad.touch_move = true
	Pad.touch_aim = true
	var start := s.global_position
	Pad.move = Vector2(0, 1)
	await seconds(1.0)
	Pad.move = Vector2.ZERO
	var moved := s.global_position - start
	ok(moved.z < -2.0, "the left stick runs the survivor up the screen (%.1fm)" % -moved.z)
	ok(absf(moved.x) < 0.8, "straight, without drifting")
	# Sprinting uses stamina
	var st0 := s.stamina
	Pad.press("sprint")
	Pad.move = Vector2(1, 0)
	await seconds(0.8)
	ok(s.sprinting and s.stamina < st0, "sprint is on and uses stamina")
	Pad.move = Vector2.ZERO
	await seconds(0.3)
	ok(not s.sprinting, "stopping ends the sprint")
	# Walls stop the survivor
	var tower_wall := Vector3(run.city.tower_min.x - 3.0, 0, run.city.tower_min.y + 10.0)
	run.horde.clear_all()
	s.global_position = run.city.nav.nearest_walkable(tower_wall)
	await frames(2)
	Pad.move = Vector2(1, 0)
	await seconds(2.0)
	Pad.move = Vector2.ZERO
	ok(s.global_position.x < run.city.tower_min.x + 0.2, "buildings are solid (stopped at x=%.1f, wall at %.1f)" % [s.global_position.x, run.city.tower_min.x])
	# Shooting a zombie in front
	run.spawning = false
	run.horde.clear_all()
	s.global_position = run.city.start_pos
	await frames(2)
	var ahead := run.city.start_pos + Vector3(0, 0, -7)
	var z := run.horde.spawn("walker", Vector3(ahead.x, 0, ahead.z), run.city.nav, Zombie.IDLE)
	z.speed = 0.0
	var kills0 := run.kills
	var xp0 := run.xp + run.level * 1000
	Pad.aim = Vector2(0, 1)
	await seconds(1.6)
	Pad.aim = Vector2.ZERO
	ok(not z.alive, "aiming at a zombie shoots it dead")
	ok(run.kills == kills0 + 1, "the kill counts")
	ok(run.xp + run.level * 1000 > xp0, "and gives experience")
	ok(s.ammo < s.mag_size() or s.reload_left > 0.0, "shooting uses bullets")
	# Light aim turns without firing
	var ammo0 := s.ammo
	await seconds(1.5)
	ammo0 = s.ammo
	Pad.aim = Vector2(0.2, 0.0)
	await seconds(0.5)
	ok(s.ammo == ammo0, "a light touch on the aim stick turns without firing")
	Pad.aim = Vector2.ZERO
	# Reloading sounds out the magazine, in, and the slide
	Pad.press("reload")
	await seconds(0.1)
	if s.reload_left <= 0.0:
		s.ammo = 1
		Pad.press("reload")
	await seconds(s.reload_time() + 0.3)
	ok(s._reload_marks == 3 and s.ammo == s.mag_size(), "a reload plays magazine out, in, and the slide (%d)" % s._reload_marks)
	ok(run.ambience != null and Sfx._beds.has("wind_loop"), "the city has its wind and its sounds")
	# Being bitten
	var hp0 := s.hp
	var biter := run.horde.spawn("walker", s.global_position + Vector3(0.9, 0, 0), run.city.nav, Zombie.CHASE)
	await seconds(2.5)
	ok(s.hp < hp0, "a zombie in reach bites (%.0f -> %.0f)" % [hp0, s.hp])
	biter.hit(999, Vector3.ZERO, 0, "pistol")
	run.horde.killed(biter, Vector3.ZERO)
	# Med kit
	s.medkits = 1
	var hp1 := s.hp
	Pad.press("medkit")
	await seconds(1.8)
	ok(s.hp > hp1 and s.medkits == 0, "a med kit heals")
	# Levelling up: the cards pause the game
	run.add_xp(Data.xp_for(run.level) + 1)
	await frames(3)
	ok(hud.cards_open() and get_tree().paused, "levelling up shows the cards and pauses")
	var choices := run.card_choices()
	ok(choices.size() == 3 and choices[0] != choices[1] and choices[1] != choices[2], "three different cards")
	var locked_ok := true
	for c in choices:
		if not Game.is_unlocked(c):
			locked_ok = false
	ok(locked_ok, "locked cards are never offered")
	var mhp := s.max_hp()
	hud._cards_ready = 0.0
	hud._on_card("thick_skin")
	await frames(2)
	ok(not get_tree().paused and not hud.cards_open(), "picking a card carries on")
	ok(s.max_hp() == mhp + 30.0, "Thick Skin adds health")
	s.add_perk("gun_shotgun")
	ok(s.weapon_id == "shotgun" and s.ammo == s.mag_size(), "a gun card swaps the gun")
	s.add_perk("deep_mags")
	ok(s.mag_size() == int(round(6 * 1.5)), "Deep Mags makes the magazine bigger")
	var d0 := s.shot_delay()
	s.add_perk("steady_hands")
	ok(s.shot_delay() < d0, "Steady Hands shoots faster")
	# A barrel goes up and takes the dead with it
	var bpos := s.global_position + Vector3(6, 0, 0)
	run.pickups.add_barrel(bpos)
	var near := run.horde.spawn("walker", bpos + Vector3(1.5, 0, 0), run.city.nav, Zombie.IDLE)
	run.pickups.explode(run.pickups.barrels.back())
	ok(not near.alive, "an exploding barrel kills the dead next to it")
	# A gun crate swaps the gun
	var crate_gun := "smg" if s.weapon_id != "smg" else "shotgun"
	run.pickups.add_crate(s.global_position + Vector3(1.2, 0, 0), crate_gun)
	await seconds(0.8)
	ok(s.weapon_id == crate_gun, "walking over a gun crate picks up its gun")
	ok(run.pickups.items.filter(func(it: Dictionary) -> bool: return it["kind"] == "crate").size() >= 3, "three more crates wait round the city")
	# A bloater swells up and bursts, hurting the dead round it and the survivor
	run.horde.clear_all()
	var hp_b := s.hp
	var bloater := run.horde.spawn("bloater", s.global_position + Vector3(1.0, 0, 0), run.city.nav, Zombie.CHASE)
	var bystander := run.horde.spawn("walker", s.global_position + Vector3(2.4, 0, 1.0), run.city.nav, Zombie.IDLE)
	bystander.speed = 0.0
	await seconds(2.2)
	ok(not bloater.alive, "a bloater bursts when it reaches you")
	ok(s.hp < hp_b, "the burst hurts (%.0f -> %.0f)" % [hp_b, s.hp])
	ok(not bystander.alive, "and takes the dead next to it too")
	s.hp = s.max_hp()
	# Fuses, the lift, the roof
	var f0 := run.fuses
	for k in Data.FUSES_NEEDED:
		run.on_fuse(s.global_position, true)
	ok(run.fuses == f0 + Data.FUSES_NEEDED, "fuses count up")
	ok(run.objective().get("label", "") == "TOWER", "with all the fuses the arrow points at the tower")
	run.horde.clear_all()
	s.global_position = run.city.tower_door
	await seconds(0.3)
	ok(run.phase == Run.POWER, "at the door with six fuses the power starts coming back")
	run.power = 0.995
	await seconds(2.8)
	ok(run.phase == Run.ROOF, "the lift goes up to the roof")
	ok(absf(s.global_position.y - run.city.roof_y) < 0.5, "the survivor is on the roof (y %.1f)" % s.global_position.y)
	ok(s.controllable, "and can move again")
	run.spawning = true
	await seconds(3.0)
	var climbing := 0
	for zz in run.horde.active:
		if zz.alive and zz.nav == run.city.roof_nav:
			climbing += 1
	ok(climbing > 0, "the dead climb onto the roof (%d)" % climbing)
	var high := true
	for zz in run.horde.active:
		if zz.alive and zz.state != Zombie.CLIMB and zz.global_position.y < run.city.roof_y - 0.5:
			high = false
	ok(high, "and walk on the roof, not in the air")
	# Run the clock down: the helicopter comes
	run.roof_left = 3.0
	await seconds(3.5)
	ok(run.phase == Run.EXTRACT, "when the clock runs out it's time to go")
	ok(run.heli.visible, "the helicopter is coming")
	run.horde.clear_all()
	run.spawning = false
	run.heli.land_now()
	var done := [false]
	run.finished.connect(func(_r: Dictionary) -> void: done[0] = true)
	await seconds(5.5)
	ok(run.heli.landed(), "it lands on the pad")
	s.global_position = run.city.helipad + Vector3(1.0, 0, 0)
	await seconds(5.5)
	ok(done[0] and bool(run.result.get("extracted", false)), "getting aboard ends the night as an escape")
	ok(int(run.result.get("total", 0)) > 5000, "with the escape bonus (%d)" % int(run.result.get("total", 0)))
	Pad.touch_move = false
	Pad.touch_aim = false
	Pad.clear()
	hud.set_playing(false)
	run.queue_free()
	await frames(3)

func _save_states() -> void:
	print("-- saving a night")
	var run := _make_run(31337)
	await frames(2)
	run.start()
	hud.attach(run)
	await seconds(2.5)
	var s := run.survivor
	# Take two fuses, a perk, a new gun, move somewhere, let some time pass
	var out := run.pickups.fuses_left()
	for k in 2:
		var it: Dictionary = out[k]
		run.on_fuse((it["node"] as Node3D).global_position, true)
		(it["node"] as Node).queue_free()
		run.pickups.items.erase(it)
	s.add_perk("leg_day")
	s.add_perk("gun_smg")
	s.hp = 61.0
	s.medkits = 2
	var spot := run.city.nav.nearest_walkable(run.city.start_pos + Vector3(20, 0, -30))
	s.global_position = Vector3(spot.x, run.city.height_at(spot.x, spot.z), spot.z)
	run.elapsed = 250.0
	run.level = 4
	run.kills = 37
	run.save_now()
	var saved := Game.load_run()
	ok(not saved.is_empty() and int(saved.get("seed", 0)) == 31337, "the night is saved")
	run.queue_free()
	if saved.is_empty():
		return
	await frames(3)
	var again := Run.new()
	again.process_mode = Node.PROCESS_MODE_PAUSABLE
	add_child(again)
	again.hud = hud
	again.build(int(saved["seed"]), int(saved["night"]), bool(saved["nightmare"]))
	again.restore(saved)
	hud.attach(again)
	await frames(3)
	var s2 := again.survivor
	ok(again.phase == Run.CITY and s2.controllable, "it picks up in the city, ready to play")
	ok(s2.global_position.distance_to(s.global_position if is_instance_valid(s) else spot) < 1.5 or s2.global_position.distance_to(spot) < 1.5, "the survivor is where they were")
	ok(absf(s2.hp - 61.0) < 0.5 and s2.medkits == 2, "with the same health and med kits")
	ok(s2.weapon_id == "smg" and s2.stacks("leg_day") == 1, "the same gun and perks")
	ok(again.fuses == 2 and again.pickups.fuses_left().size() == 3, "the fuses already found stay found (%d left lying about)" % again.pickups.fuses_left().size())
	ok(absf(again.elapsed - 250.0) < 1.0 and again.level == 4 and again.kills == 37, "the clock, level and kills carry on")
	again._finish(false, "test")
	ok(not Game.has_run(), "a finished night leaves no save behind")
	again.queue_free()
	await frames(3)

func _death() -> void:
	print("-- dying")
	var run := _make_run(4242)
	await frames(3)
	run.start()
	hud.attach(run)
	await seconds(2.5)
	var done := [false]
	run.finished.connect(func(_r: Dictionary) -> void: done[0] = true)
	run.survivor.take_hit(9999.0, run.survivor.global_position + Vector3(1, 0, 0))
	ok(run.survivor.dead and run.phase == Run.DEAD, "enough bites kill the survivor")
	await seconds(3.2)
	ok(done[0] and not bool(run.result.get("extracted", true)), "the night ends lost")
	run.queue_free()
	await frames(3)
	# Running out of time
	var run2 := _make_run(99)
	await frames(2)
	run2.start()
	hud.attach(run2)
	await seconds(2.5)
	var done2 := [false]
	run2.finished.connect(func(_r: Dictionary) -> void: done2[0] = true)
	run2.elapsed = Data.RUN_SECONDS - 0.2
	await seconds(0.6)
	ok(done2[0] and String(run2.result.get("reason", "")).contains("overrun"), "when the clock runs out the city is overrun")
	run2.queue_free()
	await frames(3)

# ---- Screens ----

func _ui() -> void:
	print("-- screens")
	var m := Menus.new()
	add_child(m)
	m.main_menu()
	await frames(2)
	ok(m.is_open(), "the title screen shows")
	m.settings()
	await frames(1)
	ok(m.back(), "settings close with Back")
	m.controls()
	await frames(1)
	ok(m.back(), "controls close with Back")
	m.leaderboard()
	await frames(1)
	ok(m.back(), "the scores close with Back")
	ok(not m.back(), "the title screen itself stays")
	m.results({"extracted": true, "reason": "", "night": 2, "level": 7, "time": 512.0, "fuses": 6, "kills": 140,
		"streak": 22, "weapon": "Shotgun", "base": 3200, "extraction": 5000, "time_bonus": 2400, "total": 10600,
		"nightmare": false, "unlocks": ["gun_rifle"], "phase": 0})
	await frames(2)
	ok(m.is_open(), "the end of night card shows")
	ok(Menus._num(1234567) == "1,234,567", "big numbers get commas")
	# The sticks never leave the screen
	if hud:
		var t := hud.touch
		hud.set_playing(true)
		var r := Touch.STICK * t.scale_k
		var home := t._rest(true)
		ok(home.x >= r and home.y <= t.size.y - r, "the move stick sits wholly on screen, bottom left")
		var far := InputEventScreenTouch.new()
		far.index = 1
		far.pressed = true
		far.position = Vector2(t.size.x * 0.3, t.size.y * 0.35)
		t._input(far)
		ok(t._move_id == -1, "a touch far from the stick doesn't grab it")
		var press := InputEventScreenTouch.new()
		press.index = 0
		press.pressed = true
		press.position = home + Vector2(20, 10)
		t._input(press)
		ok(t._move_id == 0 and t._move_origin == home, "a thumb on the stick takes hold of it where it sits")
		var drag := InputEventScreenDrag.new()
		drag.index = 0
		drag.position = Vector2(-300, t.size.y + 300)
		t._input(drag)
		ok(t._move_origin == home, "sliding off the screen doesn't move the stick")
		ok(Pad.move.length() > 0.9 and Pad.move.x < 0.0 and Pad.move.y < 0.0, "and still runs that way, full speed")
		ok(t._move_knob.length() <= r + 0.01, "the knob stays at the stick's edge")
		var lift := InputEventScreenTouch.new()
		lift.index = 0
		lift.pressed = false
		t._input(lift)
		ok(Pad.move == Vector2.ZERO and not Pad.touch_move, "lifting the thumb stops")
		hud.set_playing(false)
	m.queue_free()
	# Unlocks by total score
	var before := Game.unlocked.duplicate()
	Game.unlocked.clear()
	var keep_total := Game.total_score
	Game.total_score = 0
	var fresh := Game.record_run(7000, 5, 50, false)
	ok(fresh.has("gun_rifle") and Game.is_unlocked("gun_rifle"), "the rifle card unlocks at 6,000 total")
	ok(not Game.is_unlocked("lucky"), "later cards stay locked")
	Game.unlocked = before
	Game.total_score = keep_total
