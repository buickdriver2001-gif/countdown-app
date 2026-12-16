extends Node
## Sound effects (positioned in the world, a handful at once) and the music, which cross-fades between the
## forest, the ruins and the boss.

## Sounds with several takes: one is picked at random each time.
const TAKES := {
	"swing": ["swing_1", "swing_2", "swing_3", "swing_4", "swing_5", "swing_6", "swing_7", "swing_8"],
	"swing_heavy": ["swing_heavy_1", "swing_heavy_2", "swing_heavy_3", "swing_heavy_4", "swing_heavy_5"],
	"hit": ["hit_1", "hit_2", "hit_3", "hit_4", "hit_5", "hit_6", "hit_7", "hit_8", "hit_9", "hit_10"],
	"clash": ["clash_1", "clash_2", "clash_3", "clash_4", "clash_5", "clash_6", "clash_7", "clash_8", "clash_9", "clash_10"],
	"step_dirt": ["step_dirt_L1", "step_dirt_L2", "step_dirt_L3", "step_dirt_R1", "step_dirt_R2", "step_dirt_R3"],
	"step_stone": ["step_stone_L1", "step_stone_L2", "step_stone_L3", "step_stone_R1", "step_stone_R2", "step_stone_R3"],
	"armor": ["armor_1", "armor_2", "armor_3"],
	"boss": ["boss_1", "boss_2", "boss_3", "boss_4", "boss_5"],
	"brute": ["brute_1", "brute_2", "brute_3", "brute_4", "brute_5"],
	"skel": ["skel_1", "skel_2", "skel_3", "skel_4", "skel_5", "skel_6", "skel_7", "skel_8"],
	"ember": ["ember_1", "ember_2"],
	"roll": ["roll_1", "roll_2"],
	"ui": ["ui_1", "ui_2", "ui_3"],
	"monster": ["monster_1", "monster_2", "monster_3", "monster_4"],
}
const MUSIC := {
	"forest": "res://assets/audio/music/forest_ambience.ogg",
	"ruins": "res://assets/audio/music/ruins_ambience.ogg",
	"boss": "res://assets/audio/music/boss_battle.ogg",
	"rain": "res://assets/audio/music/rain_night.ogg",
}

var _cache := {}
var _players3d: Array[AudioStreamPlayer3D] = []
var _players2d: Array[AudioStreamPlayer] = []
var _next3d := 0
var _next2d := 0
var _music_a: AudioStreamPlayer
var _music_b: AudioStreamPlayer
var _rain: AudioStreamPlayer
var _music_name := ""
var _fade := 1.0
var _rain_target := 0.0
var _holder: Node3D

func _ready() -> void:
	process_mode = Node.PROCESS_MODE_ALWAYS
	_holder = Node3D.new()
	add_child(_holder)
	for i in 14:
		var p := AudioStreamPlayer3D.new()
		p.unit_size = 6.0
		p.max_distance = 60.0
		p.attenuation_filter_cutoff_hz = 9000.0
		_holder.add_child(p)
		_players3d.append(p)
	for i in 6:
		var p := AudioStreamPlayer.new()
		add_child(p)
		_players2d.append(p)
	_music_a = AudioStreamPlayer.new()
	_music_b = AudioStreamPlayer.new()
	_rain = AudioStreamPlayer.new()
	for p in [_music_a, _music_b, _rain]:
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
	return linear_to_db(maxf(0.0001, float(GameState.settings.get("sfx", 1.0))))

## Plays [sound] (or one of its takes) at [pos] in the world.
func play(sound: String, pos: Vector3, volume_db := 0.0, pitch := 1.0) -> void:
	var s := stream(_pick(sound))
	if s == null:
		return
	var p := _players3d[_next3d]
	_next3d = (_next3d + 1) % _players3d.size()
	p.stream = s
	p.global_position = pos
	p.volume_db = volume_db + _sfx_db()
	p.pitch_scale = pitch * randf_range(0.93, 1.07)
	p.play()

## Plays [sound] without a place (the interface, the player's own breath).
func play_ui(sound: String, volume_db := 0.0, pitch := 1.0) -> void:
	var s := stream(_pick(sound))
	if s == null:
		return
	var p := _players2d[_next2d]
	_next2d = (_next2d + 1) % _players2d.size()
	p.stream = s
	p.volume_db = volume_db + _sfx_db()
	p.pitch_scale = pitch
	p.play()

## Cross-fades to the music [track] ("forest", "ruins", "boss", or "" for silence).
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

## How much rain is falling (0..1): its sound fades in and out.
func rain(amount: float) -> void:
	_rain_target = amount
	if amount > 0.0 and not _rain.playing:
		var s: AudioStream = load(MUSIC["rain"])
		if s is AudioStreamOggVorbis:
			(s as AudioStreamOggVorbis).loop = true
		_rain.stream = s
		_rain.play()

func _process(delta: float) -> void:
	var vol := float(GameState.settings.get("music", 0.7))
	var boss_boost := 1.15 if _music_name == "boss" else 1.0
	_fade = minf(1.0, _fade + delta / 2.5)
	var top := linear_to_db(maxf(0.0001, vol * boss_boost))
	if _music_a.playing:
		_music_a.volume_db = lerpf(-60.0, top, _fade)
	if _music_b.playing:
		_music_b.volume_db = lerpf(top, -60.0, _fade)
		if _fade >= 1.0:
			_music_b.stop()
	if _rain.playing:
		var cur := db_to_linear(_rain.volume_db)
		var want := _rain_target * vol * 0.8
		cur = move_toward(cur, want, delta * 0.25)
		_rain.volume_db = linear_to_db(maxf(0.0001, cur))
		if cur <= 0.0005 and _rain_target <= 0.0:
			_rain.stop()

