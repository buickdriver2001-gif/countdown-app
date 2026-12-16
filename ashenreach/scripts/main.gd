extends Node
## Starts Ashenreach: builds the world (as the save left it), then the title screen; or straight in after "New Game".

var world: World
var hud: Hud

func _ready() -> void:
	if not GameState.started and GameState.has_save():
		GameState.load_game()
	world = World.new()
	world.name = "World"
	add_child(world)
	hud = Hud.new()
	hud.name = "Hud"
	add_child(hud)
	hud.setup(world)
	world.hud = hud
	hud.title_choice.connect(_on_title)
	if GameState.started:
		_begin(false)
	else:
		Pad.enabled = false
		hud.open_title()

func _on_title(choice: String) -> void:
	if choice == "new" and GameState.has_save():
		GameState.reset_game()
		GameState.delete_save()
		GameState.started = true
		get_tree().reload_current_scene()
		return
	var fresh := choice == "new" or not GameState.has_save()
	if choice == "new":
		GameState.reset_game()
	GameState.started = true
	_begin(fresh)

func _begin(fresh: bool) -> void:
	Pad.enabled = true
	Pad.clear()
	if fresh or GameState.play_time < 1.0:
		world.banner("ASHENREACH", "The Ashen Glade")
		get_tree().create_timer(4.5).timeout.connect(func(): hud.toast("Kindle the shrine to rest. Then follow the path."))
	world.save_soon(2.0)
