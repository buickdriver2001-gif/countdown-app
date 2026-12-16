extends Node
## Pictures of the game for review (run on a desktop with a screen): the glade, a fight, the village, the
## graveyard, the Warden, a menu, and the forest at night. Saved into shots/.

var world: World
var hud: Hud
var player: Player

func _ready() -> void:
	get_tree().create_timer(500.0).timeout.connect(func() -> void:
		print("SCREENSHOTS STUCK")
		get_tree().quit(2))
	_run.call_deferred()

func secs(t: float) -> void:
	await get_tree().create_timer(t).timeout

func shot(name: String) -> void:
	await get_tree().process_frame
	await get_tree().process_frame
	var img := get_viewport().get_texture().get_image()
	img.save_png(ProjectSettings.globalize_path("res://shots/%s.png" % name))
	print("saved shots/%s.png %s" % [name, str(img.get_size())])

func place(x: float, z: float, facing: Vector3, yaw_off := 0.0, pitch := -0.25) -> void:
	Pad.clear()
	player.revive(world.at(x, z, 0.1), facing)
	world.cam.snap_behind()
	world.cam.yaw += yaw_off
	world.cam.pitch = pitch

func _run() -> void:
	DirAccess.make_dir_recursive_absolute(ProjectSettings.globalize_path("res://shots"))
	GameState.reset_game()
	GameState.started = true
	world = World.new()
	world.name = "World"
	get_tree().root.add_child(world)
	world.freeze_time = true
	world._rain_timer = 99999.0
	world.time_of_day = 0.36
	hud = Hud.new()
	hud.name = "Hud"
	get_tree().root.add_child(hud)
	hud.setup(world)
	world.hud = hud
	player = world.player
	await secs(2.0)
	# The glade where you wake
	var s: Shrine = world.shrines["glade"]
	var w := s.wake_point()
	place(w.x, w.z, s.global_transform.basis.z, PI, -0.2)
	await secs(1.5)
	await shot("01_glade")
	# A fight on the forest road
	place(-70.0, 79.0, Vector3(0.6, 0, -0.8), 0.0, -0.22)
	await secs(0.3)
	for e in world.enemies:
		if e.global_position.distance_to(player.global_position) < 25.0:
			e.alert()
	player.max_hp = 99999.0
	player.hp = 99999.0
	await secs(2.5)
	Pad.press("lock")
	await secs(0.6)
	Pad.press("attack")
	await secs(0.35)
	await shot("02_fight")
	await secs(0.25)
	await shot("03_fight_swing")
	# The village
	for e in world.enemies:
		e.set_physics_process(false)
	place(World.VILLAGE.x - 5.0, World.VILLAGE.y + 26.0, Vector3(0, 0, -1), 0.0, -0.18)
	await secs(1.5)
	await shot("04_village")
	# The graveyard
	place(World.GRAVEYARD.x - 20.0, World.GRAVEYARD.y + 14.0, Vector3(0.7, 0, -0.7), 0.0, -0.2)
	await secs(1.5)
	await shot("05_graveyard")
	# The Warden
	var gp := world.gate.global_position
	place(gp.x, gp.z - 3.0, Vector3(0, 0, -1), 0.0, -0.05)
	world.enter_boss_arena()
	await secs(0.2)
	world.boss.set_physics_process(true)
	await secs(2.4)
	await shot("06_warden")
	world.boss.set_physics_process(false)
	# The hill and its hanging tree, from the village road
	place(60.0, 80.0, Vector3(0.6, 0, 0.6), 0.0, -0.05)
	await secs(1.5)
	await shot("07_hanging_tree")
	# A menu
	var sh: Shrine = world.shrines["village"]
	place(sh.wake_point().x, sh.wake_point().z, sh.global_transform.basis.z, PI, -0.2)
	await secs(0.5)
	sh.interact(player)
	await secs(1.2)
	hud.open_level()
	await secs(0.4)
	await shot("08_level_up")
	hud.leave_rest()
	await secs(1.0)
	# Night in the forest
	world.time_of_day = 0.02
	place(-96.0, 101.0, Vector3(0.5, 0, -0.8), 0.0, -0.15)
	await secs(1.5)
	await shot("09_night")
	# Rain at dusk
	world.time_of_day = 0.71
	world.set_rain(1.0)
	world.raining = 1.0
	place(-40.0, 40.0, Vector3(0.6, 0, -0.8), 0.0, -0.15)
	await secs(1.5)
	await shot("10_rain_dusk")
	get_tree().quit(0)
