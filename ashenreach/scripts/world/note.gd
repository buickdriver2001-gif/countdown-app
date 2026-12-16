class_name Note
extends Node3D
## Words left in the world: on gravestones, plaques and the walls of the dead. Read them for what happened here.

var id := ""
var title := ""
var text := ""
var world: Node
var interact_range := 2.4

func setup(w: Node, note_id: String, note_title: String, note_text: String) -> void:
	world = w
	id = note_id
	title = note_title
	text = note_text
	var glow: CPUParticles3D = world.fx.embers(self, Color(0.6, 0.75, 1.0), 6, 0.6, 0.3)
	glow.position = Vector3(0.0, 0.9, 0.0)

func interact_label() -> String:
	return "Read"

func interact_pos() -> Vector3:
	return global_position

func interact(_p: Player) -> void:
	if not GameState.notes_read.has(id):
		GameState.notes_read.append(id)
	Sfx.play_ui("ui", -6.0, 0.8)
	world.show_note(title, text)
