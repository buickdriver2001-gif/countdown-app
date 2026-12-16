extends Node
## The player's lasting state: level, attributes, embers (the currency), gear, flasks, shrines, the embers left where
## they last died, what they've taken from the world, and their settings. Saved to user:// as JSON.

signal changed
signal settings_changed

const SAVE_PATH := "user://ashenreach_save.json"
const SETTINGS_PATH := "user://ashenreach_settings.json"
const ATTRS := ["vigor", "endurance", "strength", "dexterity"]
const ATTR_NAMES := {"vigor": "Vigor", "endurance": "Endurance", "strength": "Strength", "dexterity": "Dexterity"}
const ATTR_HELP := {
	"vigor": "More health.",
	"endurance": "More stamina, and heavier armour weighs on you less.",
	"strength": "Heavy weapons hit harder: the greatsword and the axe most.",
	"dexterity": "Quick weapons hit harder: the longsword most.",
}

var level := 1
var attrs := {"vigor": 10, "endurance": 10, "strength": 10, "dexterity": 10}
var embers := 0
var weapon := "longsword"
var shield := "round"
var armor := "knight"
var owned_weapons: Array = ["longsword"]
var owned_shields: Array = ["round"]
var owned_armor: Array = ["knight"]
var flasks_max := 4
var flasks := 4
var shrine := "glade"
var shrines_lit: Array = ["glade"]
## Embers left where the player last died: {"pos": [x, y, z], "amount": n}, or empty.
var lost := {}
var boss_dead := false
var taken: Array = []
var notes_read: Array = []
var deaths := 0
var kills := 0
var play_time := 0.0
var started := false

var settings := {
	"look_sens": 1.0,
	"button_scale": 1.0,
	"invert_y": false,
	"graphics": "medium",
	"music": 0.7,
	"sfx": 1.0,
	"show_fps": false,
	"camera_distance": 1.0,
}

func _ready() -> void:
	load_settings()

func _process(delta: float) -> void:
	if started:
		play_time += delta

# ---- Derived numbers ----

func attr(key: String) -> int:
	return int(attrs.get(key, 10))

func max_hp() -> float:
	return 320.0 + (attr("vigor") - 10) * 30.0

func max_stamina() -> float:
	return 100.0 + (attr("endurance") - 10) * 6.0

## Embers needed for the next level.
func level_cost() -> int:
	return int(round(110.0 + 40.0 * level + 3.2 * level * level))

func can_level() -> bool:
	return embers >= level_cost()

func level_up(attr_name: String) -> bool:
	if not attrs.has(attr_name) or not can_level() or attr(attr_name) >= 60:
		return false
	embers -= level_cost()
	attrs[attr_name] = attr(attr_name) + 1
	level += 1
	changed.emit()
	return true

func add_embers(n: int) -> void:
	embers = max(0, embers + n)
	changed.emit()

# ---- Saving ----

func to_dict() -> Dictionary:
	return {
		"version": 1, "level": level, "attrs": attrs, "embers": embers, "weapon": weapon, "shield": shield,
		"armor": armor, "owned_weapons": owned_weapons, "owned_shields": owned_shields, "owned_armor": owned_armor,
		"flasks_max": flasks_max, "flasks": flasks, "shrine": shrine, "shrines_lit": shrines_lit, "lost": lost,
		"boss_dead": boss_dead, "taken": taken, "notes_read": notes_read, "deaths": deaths, "kills": kills,
		"play_time": play_time,
	}

func from_dict(d: Dictionary) -> void:
	reset_game()
	level = int(d.get("level", 1))
	var a: Dictionary = d.get("attrs", {})
	for k in ATTRS:
		attrs[k] = clampi(int(a.get(k, 10)), 1, 99)
	embers = max(0, int(d.get("embers", 0)))
	owned_weapons = Array(d.get("owned_weapons", ["longsword"]))
	owned_shields = Array(d.get("owned_shields", ["round"]))
	owned_armor = Array(d.get("owned_armor", ["knight"]))
	weapon = str(d.get("weapon", "longsword"))
	if not owned_weapons.has(weapon):
		weapon = "longsword"
	shield = str(d.get("shield", "round"))
	if not owned_shields.has(shield):
		shield = "round"
	armor = str(d.get("armor", "knight"))
	if not owned_armor.has(armor):
		armor = "knight"
	flasks_max = clampi(int(d.get("flasks_max", 4)), 1, 12)
	flasks = clampi(int(d.get("flasks", flasks_max)), 0, flasks_max)
	shrine = str(d.get("shrine", "glade"))
	shrines_lit = Array(d.get("shrines_lit", ["glade"]))
	var l = d.get("lost", {})
	lost = l if l is Dictionary else {}
	boss_dead = bool(d.get("boss_dead", false))
	taken = Array(d.get("taken", []))
	notes_read = Array(d.get("notes_read", []))
	deaths = int(d.get("deaths", 0))
	kills = int(d.get("kills", 0))
	play_time = float(d.get("play_time", 0.0))

func has_save() -> bool:
	return FileAccess.file_exists(SAVE_PATH)

func save_game() -> void:
	var f := FileAccess.open(SAVE_PATH + ".tmp", FileAccess.WRITE)
	if f == null:
		push_warning("Couldn't save: %s" % FileAccess.get_open_error())
		return
	f.store_string(JSON.stringify(to_dict()))
	f.close()
	# (written whole, then swapped in, so a crash mid-save never leaves a broken file)
	DirAccess.rename_absolute(ProjectSettings.globalize_path(SAVE_PATH + ".tmp"), ProjectSettings.globalize_path(SAVE_PATH))

func load_game() -> bool:
	if not has_save():
		return false
	var f := FileAccess.open(SAVE_PATH, FileAccess.READ)
	if f == null:
		return false
	var parsed = JSON.parse_string(f.get_as_text())
	f.close()
	if not (parsed is Dictionary):
		return false
	from_dict(parsed)
	changed.emit()
	return true

func reset_game() -> void:
	level = 1
	attrs = {"vigor": 10, "endurance": 10, "strength": 10, "dexterity": 10}
	embers = 0
	weapon = "longsword"
	shield = "round"
	armor = "knight"
	owned_weapons = ["longsword"]
	owned_shields = ["round"]
	owned_armor = ["knight"]
	flasks_max = 4
	flasks = 4
	shrine = "glade"
	shrines_lit = ["glade"]
	lost = {}
	boss_dead = false
	taken = []
	notes_read = []
	deaths = 0
	kills = 0
	play_time = 0.0

func delete_save() -> void:
	if has_save():
		DirAccess.remove_absolute(ProjectSettings.globalize_path(SAVE_PATH))

# ---- Settings (kept apart from the save, so a new game keeps them) ----

func set_setting(key: String, value) -> void:
	settings[key] = value
	save_settings()
	settings_changed.emit()

func save_settings() -> void:
	var f := FileAccess.open(SETTINGS_PATH, FileAccess.WRITE)
	if f:
		f.store_string(JSON.stringify(settings))
		f.close()

func load_settings() -> void:
	if not FileAccess.file_exists(SETTINGS_PATH):
		return
	var f := FileAccess.open(SETTINGS_PATH, FileAccess.READ)
	if f == null:
		return
	var parsed = JSON.parse_string(f.get_as_text())
	f.close()
	if parsed is Dictionary:
		for k in parsed.keys():
			if settings.has(k):
				settings[k] = parsed[k]
