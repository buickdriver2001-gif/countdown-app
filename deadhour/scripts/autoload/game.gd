extends Node
## The player's profile, kept between runs: which night is next, scores, the local leaderboard, unlocks and
## settings. Saved as JSON in the app's own storage (written to a temporary file first, then swapped in).

const SAVE_PATH := "user://deadhour_profile.json"
const SETTINGS_PATH := "user://deadhour_settings.json"
## A night in progress, saved so it can be picked up again.
const RUN_PATH := "user://deadhour_night.json"
## (2: cities gained ruins and fires, so nights saved before then no longer rebuild the same)
const RUN_VERSION := 2

signal settings_changed

## The next night to play (a run is a night).
var night := 1
var runs := 0
var extractions := 0
var total_score := 0
var best_score := 0
var total_kills := 0
## Perk and weapon cards unlocked by total score (see Data.UNLOCKS).
var unlocked: Array[String] = []
## The harder mode (offered after the first escape).
var nightmare := false
## Best runs: [{score, night, level, kills, extracted, nightmare}], best first.
var leaderboard: Array = []

var settings := {
	"music": 0.7,
	"sfx": 1.0,
	"graphics": "medium",
	"aim_assist": true,
	"button_scale": 1.0,
	"show_fps": false,
	"vibration": true,
	"fixed_sticks": false,
}

func _ready() -> void:
	process_mode = Node.PROCESS_MODE_ALWAYS
	load_settings()
	load_profile()

# ---- Profile ----

func reset_profile() -> void:
	night = 1
	runs = 0
	extractions = 0
	total_score = 0
	best_score = 0
	total_kills = 0
	unlocked.clear()
	nightmare = false
	leaderboard.clear()
	clear_run()
	save_profile()

## Records a finished run. Returns the cards it unlocked (ids).
func record_run(score: int, level: int, kills: int, extracted: bool) -> Array[String]:
	runs += 1
	night += 1
	total_score += score
	total_kills += kills
	best_score = maxi(best_score, score)
	if extracted:
		extractions += 1
	leaderboard.append({"score": score, "night": night - 1, "level": level, "kills": kills,
		"extracted": extracted, "nightmare": nightmare})
	leaderboard.sort_custom(func(a: Dictionary, b: Dictionary) -> bool: return int(a["score"]) > int(b["score"]))
	if leaderboard.size() > 10:
		leaderboard.resize(10)
	var fresh: Array[String] = []
	for u: Dictionary in Data.UNLOCKS:
		var id: String = u["id"]
		if total_score >= int(u["score"]) and not unlocked.has(id):
			unlocked.append(id)
			fresh.append(id)
	save_profile()
	return fresh

func is_unlocked(id: String) -> bool:
	for u: Dictionary in Data.UNLOCKS:
		if u["id"] == id:
			return unlocked.has(id)
	return true

func save_profile() -> void:
	var data := {
		"night": night, "runs": runs, "extractions": extractions, "total_score": total_score,
		"best_score": best_score, "total_kills": total_kills, "unlocked": unlocked, "nightmare": nightmare,
		"leaderboard": leaderboard,
	}
	_write(SAVE_PATH, data)

func load_profile() -> void:
	var data := _read(SAVE_PATH)
	if data.is_empty():
		return
	night = maxi(1, int(data.get("night", 1)))
	runs = int(data.get("runs", 0))
	extractions = int(data.get("extractions", 0))
	total_score = int(data.get("total_score", 0))
	best_score = int(data.get("best_score", 0))
	total_kills = int(data.get("total_kills", 0))
	unlocked.clear()
	for u: Variant in data.get("unlocked", []):
		unlocked.append(str(u))
	nightmare = bool(data.get("nightmare", false)) and extractions > 0
	leaderboard.clear()
	for e: Variant in data.get("leaderboard", []):
		if e is Dictionary:
			leaderboard.append(e)

# ---- A night in progress ----

func save_run(data: Dictionary) -> void:
	_write(RUN_PATH, data)

## The saved night, if there is one for tonight (else empty).
func load_run() -> Dictionary:
	var d := _read(RUN_PATH)
	if int(d.get("version", 0)) != RUN_VERSION or int(d.get("night", -1)) != night:
		return {}
	return d

func has_run() -> bool:
	return not load_run().is_empty()

func clear_run() -> void:
	if FileAccess.file_exists(RUN_PATH):
		DirAccess.remove_absolute(ProjectSettings.globalize_path(RUN_PATH))

# ---- Settings ----

func set_setting(key: String, value: Variant) -> void:
	settings[key] = value
	save_settings()
	settings_changed.emit()

func save_settings() -> void:
	_write(SETTINGS_PATH, settings)

func load_settings() -> void:
	var data := _read(SETTINGS_PATH)
	for k: String in data.keys():
		if settings.has(k):
			settings[k] = data[k]

# ---- Files ----

func _write(path: String, data: Dictionary) -> void:
	var tmp := path + ".tmp"
	var f := FileAccess.open(tmp, FileAccess.WRITE)
	if f == null:
		return
	f.store_string(JSON.stringify(data))
	f.close()
	DirAccess.rename_absolute(ProjectSettings.globalize_path(tmp), ProjectSettings.globalize_path(path))

func _read(path: String) -> Dictionary:
	if not FileAccess.file_exists(path):
		return {}
	var text := FileAccess.get_file_as_string(path)
	var parsed: Variant = JSON.parse_string(text)
	return parsed if parsed is Dictionary else {}
