class_name EmberStain
extends Node3D
## The embers you carried when you fell, glowing where you fell. Reach them before you fall again, or they're lost.

var amount := 0
var world: Node
var interact_range := 2.4

func setup(w: Node, n: int) -> void:
	world = w
	amount = n
	var e: CPUParticles3D = world.fx.embers(self, Color(0.5, 1.0, 0.7), 34, 1.8, 0.45)
	e.position = Vector3(0.0, 0.3, 0.0)
	var l := OmniLight3D.new()
	l.light_color = Color(0.5, 1.0, 0.7)
	l.omni_range = 5.0
	l.light_energy = 1.6
	l.position = Vector3(0.0, 0.8, 0.0)
	add_child(l)

func interact_label() -> String:
	return "Recover %d embers" % amount

func interact_pos() -> Vector3:
	return global_position

func interact(p: Player) -> void:
	GameState.add_embers(amount)
	GameState.lost = {}
	p.busy("PickUp", 1.8)
	Sfx.play("ember", global_position, 2.0)
	world.banner("EMBERS RECOVERED", "+%d" % amount)
	world.stain = null
	world.save_soon()
	queue_free()
