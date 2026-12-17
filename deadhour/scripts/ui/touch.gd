class_name Touch
extends Control
## The touch screen: two stationary sticks, bottom left to move and bottom right to aim (pushing the aim stick past
## a third of the way fires). The sticks never move; only their knobs follow the thumbs. Plus buttons for sprint,
## med kit and reload.

const STICK := 100.0
## How far from a stick a thumb can land and still take hold of it (times its size).
const GRAB := 1.8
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
			var reach := STICK * scale_k * GRAB
			if p.x < size.x * 0.5 and _move_id == -1 and p.distance_to(_rest(true)) <= reach:
				_move_id = t.index
				_move_origin = _base_for(p, true)
				_move_knob = (p - _move_origin).limit_length(STICK * scale_k)
				Pad.touch_move = true
				Pad.move = _value(_move_knob)
			elif p.x >= size.x * 0.5 and _aim_id == -1 and p.distance_to(_rest(false)) <= reach:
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

## A stick's base: always at its own place.
func _base_for(_p: Vector2, left: bool) -> Vector2:
	return _rest(left)

## The base never moves, wherever the thumb slides (the knob just stays at the stick's edge).
func _follow(_origin: Vector2, _thumb: Vector2, _radius: float, left: bool) -> Vector2:
	return _rest(left)

func _on_screen(p: Vector2) -> Vector2:
	var m := STICK * scale_k + 14.0
	return Vector2(clampf(p.x, m, size.x - m), clampf(p.y, 120.0 + m * 0.5, size.y - m))

func _rest(left: bool) -> Vector2:
	var at := Vector2(200.0 * scale_k, size.y - 170.0 * scale_k) if left else Vector2(size.x - 200.0 * scale_k, size.y - 170.0 * scale_k)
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
	var move_at := _rest(true)
	var aim_at := _rest(false)
	_stick(move_at, _move_knob if _move_id != -1 else Vector2.ZERO, radius, _move_id != -1, Ui.TEXT, false, "MOVE")
	var firing := _aim_id != -1 and _aim_knob.length() / radius >= Pad.FIRE_THRESHOLD
	_stick(aim_at, _aim_knob if _aim_id != -1 else Vector2.ZERO, radius, _aim_id != -1, Ui.RED if firing else Ui.AMBER, true,
		"FIRE" if firing else "AIM")
	# Buttons: a dark disc, a bright ring, an icon and a word
	var bs := buttons()
	var font := Ui.font(700)
	for k: String in bs:
		var b: Array = bs[k]
		var c: Vector2 = b[0]
		var r: float = b[1]
		var on := k == "sprint" and hud != null and hud.sprinting()
		var pressed := _flash.has(k)
		var fill := Color(0.05, 0.05, 0.06, 0.62)
		if on:
			fill = Color(Ui.AMBER.r * 0.55, Ui.AMBER.g * 0.55, Ui.AMBER.b * 0.3, 0.8)
		if pressed:
			fill = Color(Ui.AMBER.r, Ui.AMBER.g, Ui.AMBER.b, 0.75)
		draw_circle(c, r, fill)
		draw_arc(c, r, 0, TAU, 48, Ui.AMBER if on else Color(1, 1, 1, 0.6), 3.0, true)
		var icon_col := Color(1, 1, 1, 0.95)
		var label := String(b[2])
		match k:
			"sprint":
				# (two chevrons, running forward)
				for o: float in [-7.0, 5.0]:
					var x := c.x + o * scale_k
					var y := c.y - 9.0 * scale_k
					draw_polyline(PackedVector2Array([Vector2(x - 5 * scale_k, y - 9 * scale_k), Vector2(x + 4 * scale_k, y),
						Vector2(x - 5 * scale_k, y + 9 * scale_k)]), icon_col, 3.5 * scale_k, true)
				if hud and hud.run and hud.run.survivor:
					var st := hud.run.survivor.stamina / hud.run.survivor.max_stamina()
					draw_arc(c, r - 5.0 * scale_k, -PI * 0.5, -PI * 0.5 + TAU * st, 40, Color(0.95, 0.88, 0.45, 0.9), 3.0, true)
			"medkit":
				var n := hud.medkits() if hud else 0
				var cross_col := Color(0.95, 0.25, 0.2) if n > 0 else Color(0.5, 0.5, 0.5)
				draw_rect(Rect2(c + Vector2(-4.5, -21) * scale_k, Vector2(9, 22) * scale_k), cross_col)
				draw_rect(Rect2(c + Vector2(-11, -14.5) * scale_k, Vector2(22, 9) * scale_k), cross_col)
				label = "MED x%d" % n
			"reload":
				draw_arc(c + Vector2(0, -9) * scale_k, 10.0 * scale_k, 0.4, TAU - 0.6, 24, icon_col, 3.5 * scale_k, true)
				var tip := c + Vector2(0, -9) * scale_k + Vector2(cos(0.4), sin(0.4)) * 10.0 * scale_k
				draw_colored_polygon(PackedVector2Array([tip + Vector2(-6, -3) * scale_k, tip + Vector2(5, -5) * scale_k,
					tip + Vector2(1, 6) * scale_k]), icon_col)
				if hud and hud.run and hud.run.survivor and hud.run.survivor.reload_left > 0.0:
					draw_arc(c, r - 5.0 * scale_k, -PI * 0.5, -PI * 0.5 + TAU * hud.run.survivor.reload_progress(), 40, Ui.AMBER, 4.0, true)
		var fs := int(16 * scale_k)
		var w := font.get_string_size(label, HORIZONTAL_ALIGNMENT_LEFT, -1, fs).x
		var tp := c + Vector2(-w * 0.5, r * 0.55)
		draw_string_outline(font, tp, label, HORIZONTAL_ALIGNMENT_LEFT, -1, fs, 4, Color(0, 0, 0, 0.8))
		draw_string(font, tp, label, HORIZONTAL_ALIGNMENT_LEFT, -1, fs, Color(1, 1, 1, 0.95))

func _stick(at: Vector2, knob: Vector2, radius: float, active: bool, tint: Color, ring_marks: bool, label: String) -> void:
	var a := 0.55 if active else 0.32
	draw_circle(at, radius, Color(0, 0, 0, a * 0.75))
	draw_arc(at, radius, 0, TAU, 64, Color(1, 1, 1, a + 0.15), 3.0, true)
	# (little ticks at the four directions)
	for i in 4:
		var d := Vector2.RIGHT.rotated(i * PI * 0.5)
		draw_line(at + d * radius * 0.86, at + d * radius * 0.97, Color(1, 1, 1, a), 2.0, true)
	if ring_marks:
		# (the ring where firing starts)
		draw_arc(at, radius * Pad.FIRE_THRESHOLD, 0, TAU, 40, Color(Ui.RED.r, Ui.RED.g, Ui.RED.b, a + 0.2), 2.0, true)
	var kc := at + knob
	draw_circle(kc, radius * 0.44, Color(0, 0, 0, 0.45))
	draw_circle(kc, radius * 0.4, Color(tint.r, tint.g, tint.b, 0.45 + a * 0.5))
	draw_arc(kc, radius * 0.4, 0, TAU, 40, Color(1, 1, 1, 0.7), 2.0, true)
	var font := Ui.font(700)
	var fs := int(15 * scale_k)
	var w := font.get_string_size(label, HORIZONTAL_ALIGNMENT_LEFT, -1, fs).x
	draw_string(font, kc + Vector2(-w * 0.5, fs * 0.36), label, HORIZONTAL_ALIGNMENT_LEFT, -1, fs, Color(0.05, 0.05, 0.05, 0.85))
