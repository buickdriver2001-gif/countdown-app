extends Node
## Screenshots for checking how the game looks: the title screen, the street at sunset, a fight, the night, the
## level-up cards, the tower's door, the roof with the helicopter coming in, close-ups of the survivor and a zombie,
## the city from high up, and the end-of-night card. Saved to shots/ in the project folder.

var dir := ""
var hud: Hud
var menus: Menus

func _ready() -> void:
	process_mode = Node.PROCESS_MODE_ALWAYS
	var sub := "shots"
	for a in OS.get_cmdline_user_args():
		if a.begins_with("--shots="):
			sub = "shots/" + a.substr(8)
	dir = ProjectSettings.globalize_path("res://" + sub)
	DirAccess.make_dir_recursive_absolute(dir)
	var tag := RenderingServer.get_current_rendering_method()
	print("screens: renderer ", tag)
	await frames(2)
	await _all(tag)
	print("SCREENS DONE")
	get_tree().quit()

func frames(n: int) -> void:
	for i in n:
		await get_tree().process_frame

func shot(shot_name: String) -> void:
	await RenderingServer.frame_post_draw
	var img := get_viewport().get_texture().get_image()
	var path := dir.path_join(shot_name + ".png")
	img.save_png(path)
	print("saved ", path)

func _all(_tag: String) -> void:
	Game.settings["graphics"] = "high"
	var run := Run.new()
	run.process_mode = Node.PROCESS_MODE_PAUSABLE
	add_child(run)
	hud = Hud.new()
	add_child(hud)
	hud.set_playing(false)
	menus = Menus.new()
	add_child(menus)
	run.hud = hud
	run.build(2468, 3, false)
	menus.main_menu()
	await frames(30)
	await shot("01_title")
	menus.clear()
	# The street at sunset
	run.start()
	hud.attach(run)
	hud.set_playing(true)
	await frames(10)
	var s := run.survivor
	# (kept alive through every shot, so the close-ups show the survivor standing with each gun)
	s.hp = 1000000.0
	run.phase = Run.CITY
	run.phase_time = 10.0
	s.controllable = true
	run.night = 0.1
	run.elapsed = 60.0
	await frames(40)
	await shot("02_street_sunset")
	# A fight: the dead close in, the survivor firing
	run.spawning = false
	for k in 9:
		var a := -PI * 0.5 + (k - 4) * 0.22
		var p := s.global_position + Vector3(cos(a), 0, sin(a)) * (6.0 + (k % 3) * 1.6)
		if run.city.nav.walkable_at(p):
			p.y = run.city.height_at(p.x, p.z)
			var z := run.horde.spawn(["walker", "runner", "walker", "crawler", "brute"][k % 5], p, run.city.nav, Zombie.CHASE)
			if z:
				z.speed *= 0.3
	Pad.touch_aim = true
	Pad.aim = Vector2(0.1, 0.95)
	await frames(50)
	await shot("03_fight")
	Pad.aim = Vector2.ZERO
	hud.open_map()
	await frames(6)
	await shot("03b_full_map")
	hud.close_map()
	# Night
	run.horde.clear_all()
	for k in 6:
		var p2 := run.horde.find_spot(s.global_position, 8.0, 16.0)
		if p2 != Vector3.INF:
			run.horde.spawn("walker", p2, run.city.nav, Zombie.WANDER)
	run.night = 1.0
	run.elapsed = Data.RUN_SECONDS * 0.7
	await frames(60)
	await shot("04_night")
	# Level-up cards
	run.add_xp(Data.xp_for(run.level) + 2)
	await frames(30)
	await shot("05_cards")
	hud._cards_ready = 0.0
	hud._on_card(run.card_choices()[0])
	await frames(5)
	# (a card like Thick Skin resets health to the normal maximum: top it back up for the rest of the shots)
	s.hp = 1000000.0
	# The tower's door with the fuses in
	run.horde.clear_all()
	run.fuses = 4
	s.global_position = run.city.tower_door + Vector3(-3.0, 0, 5.0)
	run.cam.snap(s.global_position)
	run.night = 0.8
	await frames(50)
	await shot("06_tower_gate")
	# The roof, the dead climbing, the helicopter coming in
	run.fuses = 6
	s.global_position = run.city.roof_arrival
	s.ground_y = run.city.roof_y + 0.02
	run.cam.roof = true
	run.cam.snap(s.global_position)
	run.phase = Run.ROOF
	run.roof_left = 20.0
	run.city.roof_nav.update(s.global_position, true)
	run.spawning = true
	run.horde.city_mode = false
	run.heli.call_in(run.city.helipad, 6.0)
	await frames(120)
	run.spawning = false
	await shot("07_roof")
	await frames(140)
	await shot("08_heli_landing")
	# Close-ups: the survivor with each gun, a zombie
	run.horde.clear_all()
	run.heli.visible = false
	run.phase = Run.CITY
	run.cam.roof = false
	s.global_position = run.city.start_pos
	s.ground_y = 0.0
	run.night = 0.15
	run.elapsed = 60.0
	var cam := run.cam
	cam.target = null
	cam.set_process(false)
	s.hp = 1000000.0
	print("survivor alive for close-ups: ", not s.dead)
	for id: String in ["pistol", "shotgun", "rifle"]:
		s.set_weapon(id)
		s.facing = Vector3(1, 0, 0)
		s.rotation.y = atan2(1.0, 0.0)
		Pad.aim = Vector2(1, 0)
		Pad.touch_aim = true
		await frames(12)
		Pad.aim = Vector2(0.25, 0)
		await frames(20)
		cam.global_position = s.global_position + Vector3(0.5, 1.6, 4.2)
		cam.look_at(s.global_position + Vector3(0.4, 1.1, 0), Vector3.UP)
		await frames(2)
		await shot("09_survivor_" + id)
	Pad.aim = Vector2.ZERO
	var zp := s.global_position + Vector3(2.5, 0, 0)
	var zz := run.horde.spawn("walker", zp, run.city.nav, Zombie.IDLE)
	var bb := run.horde.spawn("brute", zp + Vector3(2.0, 0, -1.0), run.city.nav, Zombie.IDLE)
	s.controllable = false
	s.visible = false
	if zz:
		zz.speed = 0.0
		zz.rotation.y = 0.0
	if bb:
		bb.speed = 0.0
	run.horde.view = Rect2(zp.x - 30, zp.z - 30, 60, 60)
	await frames(20)
	cam.global_position = zp + Vector3(0.8, 1.7, 4.0)
	cam.look_at(zp + Vector3(0.8, 1.1, 0), Vector3.UP)
	await frames(3)
	await shot("10_zombies_close")
	# The city from high up
	run.horde.clear_all()
	var mid := Vector3(City.SIZE * 0.5, 0, City.SIZE * 0.5)
	cam.far = 600.0
	cam.global_position = mid + Vector3(0, 230, 150)
	cam.look_at(mid, Vector3.UP)
	run.night = 0.0
	await frames(10)
	await shot("11_city_overview")
	cam.global_position = run.city.tower_door + Vector3(-20, 34, 40)
	cam.look_at(run.city.tower_door + Vector3(0, 12, 0), Vector3.UP)
	await frames(5)
	await shot("12_tower")
	cam.global_position = run.city.start_pos + Vector3(14, 9, 18)
	cam.look_at(run.city.start_pos + Vector3(0, 2, -6), Vector3.UP)
	await frames(5)
	await shot("13_street_level")
	# The end of the night
	s.visible = true
	hud.set_playing(false)
	menus.results({"extracted": true, "reason": "", "night": 3, "level": 9, "time": 540.0, "fuses": 6, "kills": 212,
		"streak": 31, "weapon": "Shotgun", "base": 5120, "extraction": 5000, "time_bonus": 2880, "total": 13000,
		"nightmare": false, "unlocks": ["gun_rifle"], "phase": 0})
	await frames(10)
	await shot("14_results")
	menus.clear()
	menus.pause_menu()
	await frames(5)
	await shot("15_pause")
	menus.settings()
	await frames(5)
	await shot("16_settings")
