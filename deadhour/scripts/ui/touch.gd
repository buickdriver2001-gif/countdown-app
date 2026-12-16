class_name Touch
extends Control
## The touch screen: a stick for each thumb that appears wherever it lands (left half moves, right half aims, and
## pushing the aim stick past a third of the way fires), plus buttons for sprint, med kit and reload.

const STICK := 92.0
const DEAD := 0.1

var scale_k := 1.0
var _move_id := -1
var _aim_id := -1
var _move_origin := Vector2.ZERO
var _aim_origin := Vector2.ZERO
var _move_knob := Vector2.ZERO
var _aim_knob := Vector2.ZERO
var _held := {}
var _flash := {}
var hud: Hud

func _ready() -> void:
	set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	mouse_filter = Control.MOUSE_FILTER_IGNORE
	Game.settings_changed.connect(_settings)
	_settings()

func _settings() -> void:
	scale_k = clampf(float(Game.settings.get("button_scale", 1.0)), 0.7, 1.5)
	queue_redraw()

## The buttons: name -> [centre, radius, label].
func buttons() -> Dictionary:
	var s := size
	var r := 44.0 * scale_k
	# (all on the right, in an arc above and beside where the aim thumb rests)
	return {
		"sprint": [Vector2(s.x - 360.0 * scale_k, s.y - 140.0 * scale_k), r, "SPRINT"],
		"medkit": [Vector2(s.x - 320.0 * scale_k, s.y - 285.0 * scale_k), r, "MED"],
		"reload": [Vector2(s.x - 175.0 * scale_k, s.y - 335.0 * scale_k), r, "RELOAD"],
	}

func _button_at(p: Vector2) -> String:
	var bs := buttons()
	for k: String in bs:
		var b: Array = bs[k]
		if p.distance_to(b[0]) <= float(b[1]) * 1.25:
			return k
	return ""

func _input(event: InputEvent) -> void:
	if not visible or not is_visible_in_tree():
		return
	if event is InputEventScreenTouch:
		var t := event as InputEventScreenTouch
		var p := t.position
		if t.pressed:
			if hud and hud.blocks_touch(p):
				return
			var b := _button_at(p)
			if b != "":
				_held[t.index] = b
				_flash[b] = 0.25
				Pad.press(b)
				queue_redraw()
				get_viewport().set_input_as_handled()
				return
			# (touches on the top bar, where the gauges are, never start a stick)
			if p.y < 120.0:
				return
			if p.x < size.x * 0.5 and _move_id == -1:
				_move_id = t.index
				_move_origin = _base_for(p, true)
				_move_knob = (p - _move_origin).limit_length(STICK * scale_k)
				Pad.touch_move = true
				Pad.move = _value(_move_knob)
			elif p.x >= size.x * 0.5 and _aim_id == -1:
				_aim_id = t.index
				_aim_origin = _base_for(p, false)
				_aim_knob = (p - _aim_origin).limit_length(STICK * scale_k)
				Pad.touch_aim = true
				Pad.aim = _value(_aim_knob)
			queue_redraw()
		else:
			_held.erase(t.index)
			if t.index == _move_id:
				_move_id = -1
				Pad.move = Vector2.ZERO
				Pad.touch_move = false
			elif t.index == _aim_id:
				_aim_id = -1
				Pad.aim = Vector2.ZERO
				Pad.touch_aim = false
			queue_redraw()
	elif event is InputEventScreenDrag:
		var d := event as InputEventScreenDrag
		var radius := STICK * scale_k
		if d.index == _move_id:
			_move_origin = _follow(_move_origin, d.position, radius, true)
			_move_knob = (d.position - _move_origin).limit_length(radius)
			Pad.move = _value(_move_knob)
			queue_redraw()
		elif d.index == _aim_id:
			_aim_origin = _follow(_aim_origin, d.position, radius, false)
			_aim_knob = (d.position - _aim_origin).limit_length(radius)
			Pad.aim = _value(_aim_knob)
			queue_redraw()

func fixed() -> bool:
	return bool(Game.settings.get("fixed_sticks", false))

## Where a stick's base goes for a thumb landing at [p]: right there (kept wholly on screen), or at its usual
## place when the sticks are fixed.
func _base_for(p: Vector2, left: bool) -> Vector2:
	if fixed():
		return _rest(left)
	return _on_screen(p)

## The base follows a thumb that slides past the edge of the stick (so it never feels stuck), but never off
## the screen. Fixed sticks stay put.
func _follow(origin: Vector2, thumb: Vector2, radius: float, left: bool) -> Vector2:
	if fixed():
		return _rest(left)
	var off := thumb - origin
	if off.length() > radius:
		origin = thumb - off.normalized() * radius
	return _on_screen(origin)

func _on_screen(p: Vector2) -> Vector2:
	var m := STICK * scale_k + 14.0
	return Vector2(clampf(p.x, m, size.x - m), clampf(p.y, 120.0 + m * 0.5, size.y - m))

func _rest(left: bool) -> Vector2:
	var at := Vector2(190.0 * scale_k, size.y - 150.0 * scale_k) if left else Vector2(size.x - 190.0 * scale_k, size.y - 150.0 * scale_k)
	return _on_screen(at)

## The knob's offset as a stick value (y up), with a small dead zone and a smooth start.
func _value(knob: Vector2) -> Vector2:
	var radius := STICK * scale_k
	var v := knob / radius
	var l := v.length()
	if l <= DEAD:
		return Vector2.ZERO
	var k := (l - DEAD) / (1.0 - DEAD)
	v = v / l * minf(1.0, k)
	return Vector2(v.x, -v.y)

func release_all() -> void:
	_move_id = -1
	_aim_id = -1
	_held.clear()
	Pad.clear()
	queue_redraw()

func _process(delta: float) -> void:
	var any := false
	for k: String in _flash.keys():
		_flash[k] = float(_flash[k]) - delta
		if float(_flash[k]) <= 0.0:
			_flash.erase(k)
		any = true
	if any:
		queue_redraw()

func _draw() -> void:
	var radius := STICK * scale_k
	var s := size
	# Sticks: where the thumbs are, or a faint hint where they usually rest
	var move_at := _move_origin if _move_id != -1 else _rest(true)
	var aim_at := _aim_origin if _aim_id != -1 else _rest(false)
	_stick(move_at, _move_knob if _move_id != -1 else Vector2.ZERO, radius, _move_id != -1, Ui.TEXT, false)
	var firing := _aim_id != -1 and _aim_knob.length() / radius >= Pad.FIRE_THRESHOLD
	_stick(aim_at, _aim_knob if _aim_id != -1 else Vector2.ZERO, radius, _aim_id != -1, Ui.RED if firing else Ui.AMBER, true)
	# Buttons
	var bs := buttons()
	var font := Ui.font(600)
	for k: String in bs:
		var b: Array = bs[k]
		var c: Vector2 = b[0]
		var r: float = b[1]
		var lit := _flash.has(k) or (k == "sprint" and hud != null and hud.sprinting())
		draw_circle(c, r, Color(0, 0, 0, 0.35) if not lit else Color(Ui.AMBER.r, Ui.AMBER.g, Ui.AMBER.b, 0.55))
		draw_arc(c, r, 0, TAU, 40, Color(1, 1, 1, 0.35), 2.5, true)
		var text: String = b[2]
		if k == "medkit" and hud:
			text = "MED %d" % hud.medkits()
		var fs := int(15 * scale_k)
		var w := font.get_string_size(text, HORIZONTAL_ALIGNMENT_CENTER, -1, fs).x
		draw_string(font, c + Vector2(-w * 0.5, fs * 0.35), text, HORIZONTAL_ALIGNMENT_LEFT, -1, fs, Color(1, 1, 1, 0.85))
		if k == "medkit":
			draw_rect(Rect2(c + Vector2(-4, -r * 0.62), Vector2(8, 20) * scale_k), Color(0.9, 0.2, 0.15, 0.9))
			draw_rect(Rect2(c + Vector2(-10 * scale_k, -r * 0.62 + 6 * scale_k), Vector2(20, 8) * scale_k), Color(0.9, 0.2, 0.15, 0.9))

func _stick(at: Vector2, knob: Vector2, radius: float, active: bool, tint: Color, ring_marks: bool) -> void:
	var a := 0.32 if active else 0.12
	draw_circle(at, radius, Color(0, 0, 0, a * 0.9))
	draw_arc(at, radius, 0, TAU, 48, Color(1, 1, 1, a + 0.1), 2.0, true)
	if ring_marks:
		# (the ring where firing starts)
		draw_arc(at, radius * Pad.FIRE_THRESHOLD, 0, TAU, 32, Color(tint.r, tint.g, tint.b, a + 0.15), 1.5, true)
	draw_circle(at + knob, radius * 0.42, Color(tint.r, tint.g, tint.b, 0.25 + a))
