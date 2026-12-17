class_name Ambience
extends Node3D
## The sound of a city falling apart: wind by day, rain by night, fires crackling by the burning wrecks, and now
## and then, somewhere off in the dark, a siren, a car alarm, glass falling, a building groaning, the dead howling,
## or someone else still shooting.

const FIRE_PLAYERS := 3
const EVENTS := [
	["siren_far", 0.0, 1.0, 1.0],
	["car_alarm_far", -3.0, 1.0, 1.0],
	["howl_far", -2.0, 1.0, 2.0],
	["gunfire_far", -2.0, 1.0, 1.4],
	["glass_far", -4.0, 1.0, 1.3],
	["creak_far", -2.0, 1.0, 1.2],
	["debris_fall", 0.0, 1.0, 1.0],
]

var run: Run
var _fires: Array[AudioStreamPlayer3D] = []
var _next_event := 6.0
var _last_event := ""
var _scan := 0.0

func setup(r: Run) -> void:
	run = r
	var fire_stream := Sfx.stream("fire_loop")
	if fire_stream is AudioStreamOggVorbis:
		(fire_stream as AudioStreamOggVorbis).loop = true
	for i in FIRE_PLAYERS:
		var p := AudioStreamPlayer3D.new()
		p.stream = fire_stream
		p.unit_size = 4.0
		p.max_distance = 34.0
		p.volume_db = -4.0
		add_child(p)
		_fires.append(p)

func _process(delta: float) -> void:
	if run == null:
		return
	var focus := run.cam.focus()
	var rain := run.lighting.rain
	var on_roof := run.cam.roof
	# Beds: wind fading as the rain takes over; higher and windier on the roof
	Sfx.bed("wind_loop", lerpf(-15.0, -24.0, rain) + (5.0 if on_roof else 0.0))
	Sfx.bed("rain_loop", lerpf(-60.0, -9.0, rain) if rain > 0.02 else -80.0)
	# Crackling at the fires nearest the camera
	_scan -= delta
	if _scan <= 0.0:
		_scan = 0.5
		var spots := run.fx.fire_positions()
		spots.sort_custom(func(a: Vector3, b: Vector3) -> bool: return a.distance_squared_to(focus) < b.distance_squared_to(focus))
		for i in _fires.size():
			var p := _fires[i]
			if i < spots.size() and spots[i].distance_to(focus) < 40.0 and not on_roof:
				p.global_position = spots[i]
				if not p.playing:
					p.play(randf() * 5.0)
			elif p.playing:
				p.stop()
	# Now and then, something far off
	_next_event -= delta
	if _next_event <= 0.0:
		_next_event = randf_range(5.0, 12.0)
		_event(focus, on_roof)

func _event(focus: Vector3, on_roof: bool) -> void:
	var total := 0.0
	for e: Array in EVENTS:
		total += float(e[3])
	var r := randf() * total
	var pick: Array = EVENTS[0]
	for e: Array in EVENTS:
		r -= float(e[3])
		if r <= 0.0:
			pick = e
			break
	var sound := String(pick[0])
	if sound == _last_event:
		return
	_last_event = sound
	# Debris falls near a ruined building if one is close, else anywhere off in the dark
	var at := focus + Vector3.FORWARD.rotated(Vector3.UP, randf() * TAU) * randf_range(26.0, 44.0)
	if sound == "debris_fall" or sound == "creak_far":
		var best := Vector3.INF
		for p in run.city.ruins:
			var d := p.distance_to(focus)
			if d > 14.0 and d < 50.0 and (best == Vector3.INF or d < best.distance_to(focus)):
				best = p
		if best != Vector3.INF:
			at = best
	if on_roof:
		at.y = run.city.roof_y - 6.0
	else:
		at.y = 3.0
	Sfx.play(sound, at, float(pick[1]) + 10.0, randf_range(0.9, 1.08) * float(pick[2]))
