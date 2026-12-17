extends Node
## The game's top: builds the night's city (as the title screen's backdrop), starts and ends runs, pauses, and
## goes back to the menu. Each night is a new city.

var run: Run
var hud: Hud
var menus: Menus
var _building := false

func _ready() -> void:
	process_mode = Node.PROCESS_MODE_ALWAYS
	get_tree().quit_on_go_back = false
	get_tree().auto_accept_quit = true
	hud = Hud.new()
	hud.name = "Hud"
	add_child(hud)
	hud.set_playing(false)
	hud.pause_pressed.connect(_pause)
	menus = Menus.new()
	menus.name = "Menus"
	add_child(menus)
	menus.play_pressed.connect(_on_play)
	menus.resume_saved_pressed.connect(_on_resume_saved)
	menus.resume_pressed.connect(_resume)
	menus.quit_run_pressed.connect(_quit_run)
	menus.next_night_pressed.connect(_next_night)
	menus.main_menu_pressed.connect(_to_menu)
	_apply_settings()
	Game.settings_changed.connect(_apply_settings)
	_new_city(true)

func _apply_settings() -> void:
	var vp := get_viewport()
	var g := String(Game.settings.get("graphics", "medium"))
	vp.msaa_3d = Viewport.MSAA_DISABLED if g == "low" else Viewport.MSAA_2X
	vp.scaling_3d_scale = 0.75 if g == "low" else 1.0

## Builds the city for the coming night (behind a loading card) and shows the title screen, or starts at once.
func _new_city(show_menu: bool, saved := {}) -> void:
	if _building:
		return
	_building = true
	get_tree().paused = false
	hud.set_playing(false)
	hud.black(false)
	menus.loading()
	await get_tree().process_frame
	await get_tree().process_frame
	if run:
		run.queue_free()
		run = null
		await get_tree().process_frame
	Sfx.loop("", -80.0)
	run = Run.new()
	run.name = "Run"
	run.process_mode = Node.PROCESS_MODE_PAUSABLE
	add_child(run)
	move_child(run, 0)
	run.hud = hud
	var seed_value := Game.night * 7907 + Game.runs * 131 + int(Time.get_unix_time_from_system()) % 100000
	if not saved.is_empty():
		seed_value = int(saved.get("seed", seed_value))
	run.build(seed_value, Game.night, bool(saved.get("nightmare", Game.nightmare and Game.extractions > 0)))
	run.finished.connect(_on_finished)
	_building = false
	if not saved.is_empty():
		menus.clear()
		run.restore(saved)
		hud.attach(run)
		hud.set_playing(true)
	elif show_menu:
		Sfx.music("dusk")
		menus.main_menu()
	else:
		_start()

## Carries on the saved night: the same city, rebuilt from its seed, and everything as it was.
func _on_resume_saved() -> void:
	var saved := Game.load_run()
	if saved.is_empty():
		_new_city(true)
		return
	_new_city(false, saved)

func _on_play(new_game: bool) -> void:
	Game.clear_run()
	if new_game:
		Game.night = 1
		Game.save_profile()
		# (the title screen's city will do for night 1 if it was built for it: no second loading screen)
		if run and run.night_no == 1:
			_start()
		else:
			_new_city(false)
		return
	# (the title screen's city is already tonight's)
	if run and run.night_no == Game.night:
		_start()
	else:
		_new_city(false)

func _start() -> void:
	menus.clear()
	run.nightmare = Game.nightmare and Game.extractions > 0
	run.start()
	hud.attach(run)
	hud.set_playing(true)

func _pause() -> void:
	if run == null or run.phase == Run.ATTRACT or run.phase == Run.OUT or hud.cards_open() or hud.map_open() or get_tree().paused:
		return
	run.save_now()
	get_tree().paused = true
	hud.touch.release_all()
	menus.pause_menu()

func _resume() -> void:
	menus.clear()
	Pad.clear()
	get_tree().paused = false

func _quit_run() -> void:
	# (the night is kept: it can be picked up from the title screen)
	if run:
		run.save_now()
	get_tree().paused = false
	_new_city(true)

func _on_finished(_result: Dictionary) -> void:
	hud.set_playing(false)
	menus.results(run.result)

func _next_night() -> void:
	_new_city(false)

func _to_menu() -> void:
	_new_city(true)

func _notification(what: int) -> void:
	match what:
		NOTIFICATION_WM_GO_BACK_REQUEST:
			# The phone's back button: close the map or a panel, pause a night, or leave from the title screen
			if hud.map_open():
				hud.close_map()
				return
			if menus.back():
				return
			if run and run.phase != Run.ATTRACT and run.phase != Run.OUT and not get_tree().paused:
				_pause()
			elif get_tree().paused and menus.in_run and not hud.cards_open():
				_resume()
		NOTIFICATION_APPLICATION_FOCUS_OUT, NOTIFICATION_APPLICATION_PAUSED, NOTIFICATION_WM_CLOSE_REQUEST:
			if run:
				run.save_now()
			if run and run.phase != Run.ATTRACT and run.phase != Run.OUT and what != NOTIFICATION_WM_CLOSE_REQUEST:
				_pause()

func _process(_delta: float) -> void:
	if get_tree().paused and menus.in_run and Pad.consume("pause") and not hud.cards_open() and run.phase != Run.OUT:
		_resume()
