extends Node
## Sound effects (placed in the world, a pool of players) and music, which cross-fades between the city at dusk,
## the night, and the rooftop.

## Sounds with several takes: one is picked at random each time.
const TAKES := {
	"shot_pistol": ["shot_pistol_1", "shot_pistol_2", "shot_pistol_3"],
	"shot_revolver": ["shot_revolver_1", "shot_revolver_2", "shot_revolver_3"],
	"shot_smg": ["shot_smg_1", "shot_smg_2", "shot_smg_3"],
	"shot_rifle": ["shot_rifle_1", "shot_rifle_2", "shot_rifle_3"],
	"shot_shotgun": ["shot_shotgun_1", "shot_shotgun_2", "shot_shotgun_3"],
	"hit": ["hit_1", "hit_2", "hit_3", "hit_4", "hit_5"],
	"thud": ["thud_1", "thud_2", "thud_3", "thud_4", "thud_5"],
	"metal": ["metal_1", "metal_2", "metal_3", "metal_4", "metal_5"],
	"clang": ["clang_1", "clang_2", "clang_3", "clang_4", "clang_5"],
	"glass": ["glass_1", "glass_2", "glass_3", "glass_4", "glass_5"],
	"step": ["step_1", "step_2", "step_3", "step_4", "step_5"],
	"cloth": ["cloth_1", "cloth_2", "cloth_3", "cloth_4"],
	"creak_far": ["creak_far_1", "creak_far_2", "creak_far_3"],
	"glass_far": ["glass_far_1", "glass_far_2", "glass_far_3"],
	"howl_far": ["howl_far_1", "howl_far_2", "howl_far_3"],
	"gunfire_far": ["gunfire_far_1", "gunfire_far_2", "gunfire_far_3"],
	"groan": ["zombie_1", "zombie_2", "zombie_4", "zombie_8", "zombie_9", "zombie_12", "zombie_15", "zombie_16",
		"zombie_17", "zombie_18", "zombie_19", "zombie_20", "zombie_21", "zombie_23"],
	"snarl": ["zombie_3", "zombie_5", "zombie_6", "zombie_7", "zombie_10", "zombie_11", "zombie_13", "zombie_14",
		"zombie_22", "zombie_24"],
}
const MUSIC := {
	"dusk": "res://assets/audio/music/ruins_ambience.ogg",
	"night": "res://assets/audio/music/rain_night.ogg",
	"roof": "res://assets/audio/music/boss_battle.ogg",
}

var _cache := {}
var _players3d: Array[AudioStreamPlayer3D] = []
var _players2d: Array[AudioStreamPlayer] = []
var _next3d := 0
var _next2d := 0
var _music_a: AudioStreamPlayer
var _music_b: AudioStreamPlayer
var _loop: AudioStreamPlayer
var _music_name := ""
var _fade := 1.0
var _loop_target := -80.0
var _holder: Node3D
## Background loops (wind, rain): name -> [player, target volume].
var _beds := {}
## Throttles: the last time each sound played (so a horde doesn't stack forty groans at once).
var _last := {}

func _ready() -> void:
	process_mode = Node.PROCESS_MODE_ALWAYS
	_holder = Node3D.new()
	add_child(_holder)
	for i in 18:
		var p := AudioStreamPlayer3D.new()
		p.unit_size = 8.0
		p.max_distance = 70.0
		p.attenuation_filter_cutoff_hz = 10000.0
		_holder.add_child(p)
		_players3d.append(p)
	for i in 8:
		var p := AudioStreamPlayer.new()
		add_child(p)
		_players2d.append(p)
	_music_a = AudioStreamPlayer.new()
	_music_b = AudioStreamPlayer.new()
	_loop = AudioStreamPlayer.new()
	for p: AudioStreamPlayer in [_music_a, _music_b, _loop]:
		p.volume_db = -80.0
		add_child(p)

func stream(sound: String) -> AudioStream:
	if _cache.has(sound):
		return _cache[sound]
	var path := "res://assets/audio/sfx/%s.ogg" % sound
	var s: AudioStream = load(path) if ResourceLoader.exists(path) else null
	_cache[sound] = s
	return s

func _pick(sound: String) -> String:
	if TAKES.has(sound):
		var takes: Array = TAKES[sound]
		return takes[randi() % takes.size()]
	return sound

func _sfx_db() -> float:
	return linear_to_db(maxf(0.0001, float(Game.settings.get("sfx", 1.0))))

func _music_db() -> float:
	return linear_to_db(maxf(0.0001, float(Game.settings.get("music", 0.7)))) - 6.0

## Plays [sound] at [pos] in the world. [min_gap] seconds keeps the same sound from piling up.
func play(sound: String, pos: Vector3, db := 0.0, pitch := 1.0, min_gap := 0.0) -> void:
	if min_gap > 0.0:
		var now := Time.get_ticks_msec() / 1000.0
		if now - float(_last.get(sound, -99.0)) < min_gap:
			return
		_last[sound] = now
	var s := stream(_pick(sound))
	if s == null:
		return
	var p := _players3d[_next3d]
	_next3d = (_next3d + 1) % _players3d.size()
	p.stream = s
	p.global_position = pos
	p.volume_db = db + _sfx_db()
	p.pitch_scale = pitch * randf_range(0.95, 1.05)
	p.play()

## Plays [sound] without a place (menus, voice, the player's own gun).
func play_ui(sound: String, db := 0.0, pitch := 1.0) -> void:
	var s := stream(_pick(sound))
	if s == null:
		return
	var p := _players2d[_next2d]
	_next2d = (_next2d + 1) % _players2d.size()
	p.stream = s
	p.volume_db = db + _sfx_db()
	p.pitch_scale = pitch
	p.play()

## Cross-fades to the music [track] ("" for silence).
func music(track: String) -> void:
	if track == _music_name:
		return
	_music_name = track
	var old := _music_a
	_music_a = _music_b
	_music_b = old
	if track != "" and MUSIC.has(track):
		var s: AudioStream = load(MUSIC[track])
		if s is AudioStreamOggVorbis:
			(s as AudioStreamOggVorbis).loop = true
		_music_a.stream = s
		_music_a.volume_db = -60.0
		_music_a.play()
	_fade = 0.0

## A background loop ([sound]) faded toward [db]: -80 to fade it out.
func bed(sound: String, db: float) -> void:
	if not _beds.has(sound):
		if db <= -79.0:
			return
		var p := AudioStreamPlayer.new()
		var s := stream(sound)
		if s is AudioStreamOggVorbis:
			(s as AudioStreamOggVorbis).loop = true
		p.stream = s
		p.volume_db = -60.0
		add_child(p)
		p.play()
		_beds[sound] = [p, db]
	else:
		_beds[sound][1] = db

func stop_beds() -> void:
	for k: String in _beds:
		_beds[k][1] = -80.0

## A looping sound (the helicopter) that fades in and out: [db] -80 to stop.
func loop(sound: String, db: float) -> void:
	if sound != "" and (_loop.stream == null or not _loop.playing):
		var s := stream(sound)
		if s is AudioStreamOggVorbis:
			(s as AudioStreamOggVorbis).loop = true
		_loop.stream = s
		_loop.volume_db = -60.0
		_loop.play()
	_loop_target = db

func _process(delta: float) -> void:
	for k: String in _beds.keys():
		var b: Array = _beds[k]
		var p: AudioStreamPlayer = b[0]
		var want: float = b[1] + _sfx_db() if float(b[1]) > -79.0 else -80.0
		p.volume_db = move_toward(p.volume_db, want, delta * 12.0)
		if want <= -79.0 and p.volume_db <= -79.0:
			p.queue_free()
			_beds.erase(k)
	_fade = minf(1.0, _fade + delta / 2.5)
	var target := _music_db()
	if _music_a.playing:
		_music_a.volume_db = lerpf(-60.0, target, _fade)
	if _music_b.playing:
		_music_b.volume_db = lerpf(target, -60.0, _fade)
		if _fade >= 1.0:
			_music_b.stop()
	if _loop.playing:
		var want := _loop_target + _sfx_db() if _loop_target > -79.0 else -80.0
		_loop.volume_db = move_toward(_loop.volume_db, want, delta * 30.0)
		if _loop_target <= -79.0 and _loop.volume_db <= -79.0:
			_loop.stop()
