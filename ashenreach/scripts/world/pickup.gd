class_name Pickup
extends Node3D
## Something lying in the world to take: a weapon, a shield, armour, a flask, or a cache of embers. A pale light
## marks it; once taken it's gone for good.

var id := ""
var item := ""
var world: Node
var interact_range := 2.2
var _light: OmniLight3D

func setup(w: Node, pickup_id: String, what: String) -> void:
	world = w
	id = pickup_id
	item = what
	var glow: CPUParticles3D = world.fx.embers(self, Color(0.85, 0.9, 1.0), 16, 1.2, 0.25)
	glow.position = Vector3(0.0, 0.3, 0.0)
	_light = OmniLight3D.new()
	_light.light_color = Color(0.8, 0.88, 1.0)
	_light.omni_range = 3.5
	_light.light_energy = 1.2
	_light.position = Vector3(0.0, 0.6, 0.0)
	add_child(_light)
	# What it is, lying on the ground
	var parts := item.split(":")
	var model := ""
	match parts[0]:
		"weapon": model = str(Data.WEAPONS[parts[1]]["model"])
		"shield": model = str(Data.SHIELDS[parts[1]]["model"])
	if model != "":
		var scene: PackedScene = load("res://assets/weapons/%s.gltf" % model)
		var m: Node3D = scene.instantiate()
		m.rotation = Vector3(PI / 2.0, randf() * TAU, 0.0)
		m.position = Vector3(0.0, 0.12, 0.0)
		add_child(m)

func interact_label() -> String:
	return "Pick up"

func interact_pos() -> Vector3:
	return global_position

func describe() -> Array:
	var parts := item.split(":")
	match parts[0]:
		"weapon":
			var w: Dictionary = Data.WEAPONS[parts[1]]
			return [str(w["name"]), str(w["about"])]
		"shield":
			var s: Dictionary = Data.SHIELDS[parts[1]]
			return [str(s["name"]), str(s["about"])]
		"armor":
			var a: Dictionary = Data.ARMOR[parts[1]]
			return [str(a["name"]), str(a["about"])]
		"flask":
			return ["Flask of Embers", "Another flask to carry: one more drink between shrines."]
		"embers":
			return ["%s embers" % parts[1], "Left here by someone who never came back for them."]
	return [item, ""]

func interact(p: Player) -> void:
	var parts := item.split(":")
	match parts[0]:
		"weapon":
			if not GameState.owned_weapons.has(parts[1]):
				GameState.owned_weapons.append(parts[1])
		"shield":
			if not GameState.owned_shields.has(parts[1]):
				GameState.owned_shields.append(parts[1])
		"armor":
			if not GameState.owned_armor.has(parts[1]):
				GameState.owned_armor.append(parts[1])
		"flask":
			GameState.flasks_max += 1
			GameState.flasks += 1
		"embers":
			GameState.add_embers(int(parts[1]))
	if not GameState.taken.has(id):
		GameState.taken.append(id)
	p.busy("PickUp", 1.6)
	Sfx.play("equip", global_position, 0.0)
	var d := describe()
	var tail := "  Equip it at a shrine." if parts[0] in ["weapon", "shield", "armor"] else ""
	world.banner("Found: " + str(d[0]), str(d[1]) + tail)
	GameState.changed.emit()
	world.save_soon()
	queue_free()
