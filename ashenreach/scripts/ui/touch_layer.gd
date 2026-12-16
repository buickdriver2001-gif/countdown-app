class_name TouchLayer
extends Control
## The touch controls and the heads-up display, drawn in one pass: the movement stick (it appears under your left
## thumb), the combat buttons on the right, camera turning anywhere else on the right (a touch that starts on a
## button never turns the camera), health and stamina, embers, flasks, the boss's health, the lock-on mark,
## the prompt for what's in reach, banners and messages.

signal menu_pressed

const BASE_BUTTONS := [
	# id, label, x from right, y from bottom, radius, colour
	["attack", "ATTACK", 150.0, 150.0, 68.0, Color(0.85, 0.32, 0.22)],
	["dodge", "DODGE", 300.0, 104.0, 56.0, Color(0.32, 0.62, 0.86)],
	["heavy", "HEAVY", 112.0, 302.0, 48.0, Color(0.88, 0.5, 0.2)],
	["block", "BLOCK", 262.0, 258.0, 48.0, Color(0.55, 0.6, 0.68)],
	["parry", "PARRY", 410.0, 190.0, 42.0, Color(0.85, 0.72, 0.3)],
	["lock", "LOCK", 248.0, 392.0, 38.0, Color(0.75, 0.75, 0.8)],
	["interact", "USE", 430.0, 340.0, 44.0, Color(0.55, 0.85, 0.6)],
]
const FLASK_BTN := ["flask", "FLASK", 120.0, 340.0, 42.0, Color(0.95, 0.7, 0.3)]

var world: World
var player: Player
var buttons: Array = []
var suppressed := false
var _font: Font
var _touch_button := {}
var _stick_finger := -1
var _stick_origin := Vector2.ZERO
var _stick_pos := Vector2.ZERO
var _cam_finger := -1
var _cam_start_t := 0.0
var _cam_start_pos := Vector2.ZERO
var _cam_flicked := false
var _dodge_down_t := 0.0
var _boss: Enemy = null
var _boss_shown_hp := 0.0
var _hp_shown := 1.0
var _banner := ""
var _banner_sub := ""
var _banner_t := 0.0
var _banner_color := Color(0.95, 0.85, 0.6)
var _toast := ""
var _toast_t := 0.0
var _died_t := -1.0
var _ember_gain := 0
var _ember_gain_t := 0.0
var _hurt_t := 0.0
var _fps_t := 0.0
var _fps := 0

func _ready() -> void:
	mouse_filter = Control.MOUSE_FILTER_IGNORE
	set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	_font = ThemeDB.fallback_font
	_layout()
	GameState.settings_changed.connect(_layout)
	resized.connect(_layout)

## The screen this layer covers (its own size; the window's while it has none yet).
func screen() -> Vector2:
	if size.x > 1.0 and size.y > 1.0:
		return size
	var vr := get_viewport_rect().size if is_inside_tree() else Vector2.ZERO
	return vr if vr.x > 1.0 and vr.y > 1.0 else Vector2(1280.0, 720.0)

func _layout() -> void:
	buttons.clear()
	var k := float(GameState.settings.get("button_scale", 1.0))
	var scr := screen()
	var w := scr.x
	var h := scr.y
	for b in BASE_BUTTONS:
		buttons.append({"id": b[0], "label": b[1], "pos": Vector2(w - float(b[2]) * k, h - float(b[3]) * k), "r": float(b[4]) * k, "color": b[5]})
	var f: Array = FLASK_BTN
	buttons.append({"id": f[0], "label": f[1], "pos": Vector2(float(f[2]) * k, h - float(f[3]) * k), "r": float(f[4]) * k, "color": f[5]})
	buttons.append({"id": "menu", "label": "II", "pos": Vector2(w - 48.0, 46.0), "r": 30.0, "color": Color(0.7, 0.7, 0.75)})

func button(id: String) -> Dictionary:
	for b in buttons:
		if b["id"] == id:
			return b
	return {}

func _button_at(p: Vector2) -> Dictionary:
	for b in buttons:
		if b["id"] == "interact" and (player == null or player.interact_target == null):
			continue
		if p.distance_to(b["pos"]) <= float(b["r"]) * 1.12:
			return b
	return {}

# ---- Touches ----

func _input(event: InputEvent) -> void:
	if suppressed or not visible:
		return
	if event is InputEventScreenTouch:
		_touch(event.index, event.position, event.pressed)
	elif event is InputEventScreenDrag:
		_drag(event.index, event.position, event.relative)

## A finger [i] goes down (or up) at [p] (screen pixels in the game's view).
func _touch(i: int, p: Vector2, pressed: bool) -> void:
	p = _to_local(p)
	if pressed:
		var b := _button_at(p)
		if not b.is_empty():
			_touch_button[i] = b["id"]
			_button_down(b["id"])
			return
		var scr := screen()
		if p.x < scr.x * 0.42 and _stick_finger < 0:
			_stick_finger = i
			var r := 80.0 * float(GameState.settings.get("button_scale", 1.0))
			_stick_origin = Vector2(clampf(p.x, r + 20.0, scr.x * 0.42), clampf(p.y, r + 20.0, scr.y - r - 20.0))
			_stick_pos = p
			_update_stick()
			Pad.touch_move = true
			return
		if _cam_finger < 0:
			_cam_finger = i
			_cam_start_t = Pad.clock
			_cam_start_pos = p
			_cam_flicked = false
	else:
		if _touch_button.has(i):
			_button_up(_touch_button[i])
			_touch_button.erase(i)
		elif i == _stick_finger:
			_stick_finger = -1
			Pad.move = Vector2.ZERO
			Pad.touch_move = false
		elif i == _cam_finger:
			_cam_finger = -1

func _drag(i: int, p: Vector2, rel: Vector2) -> void:
	p = _to_local(p)
	if i == _stick_finger:
		_stick_pos = p
		_update_stick()
	elif i == _cam_finger:
		var k := 0.22
		Pad.look += rel * k
		# A quick flick sideways while locked on switches to the next foe that way
		if player and player.lock_target and not _cam_flicked and Pad.clock - _cam_start_t < 0.3:
			var dx := p.x - _cam_start_pos.x
			if absf(dx) > 70.0:
				_cam_flicked = true
				Pad.press("lock_right" if dx > 0.0 else "lock_left")

func _to_local(p: Vector2) -> Vector2:
	return get_global_transform_with_canvas().affine_inverse() * p

func _update_stick() -> void:
	var r := 80.0 * float(GameState.settings.get("button_scale", 1.0))
	var d := (_stick_pos - _stick_origin) / r
	if d.length() > 1.0:
		d = d.normalized()
	# (a small dead zone; pushing near the rim runs)
	var m := d.length()
	var v := Vector2(d.x, -d.y)
	Pad.move = Vector2.ZERO if m < 0.12 else v.normalized() * clampf((m - 0.12) / 0.8, 0.0, 1.0)

func _button_down(id: String) -> void:
	match id:
		"block":
			Pad.block_held = true
		"dodge":
			Pad.dodge_held = true
			_dodge_down_t = Pad.clock
		"menu":
			menu_pressed.emit()
		_:
			Pad.press(id)

func _button_up(id: String) -> void:
	match id:
		"block":
			Pad.block_held = false
		"dodge":
			# A tap rolls; holding runs (sprints)
			if Pad.clock - _dodge_down_t < 0.28:
				Pad.press("dodge")
			Pad.dodge_held = false

## Lets go of everything (a menu opened over the controls).
func release_all() -> void:
	_touch_button.clear()
	_stick_finger = -1
	_cam_finger = -1
	Pad.touch_move = false
	Pad.clear()

# ---- What's shown ----

func banner(title: String, sub := "", color := Color(0.95, 0.85, 0.6)) -> void:
	_banner = title
	_banner_sub = sub
	_banner_t = 4.0
	_banner_color = color

func toast(text: String) -> void:
	_toast = text
	_toast_t = 2.4

func boss_bar(b: Enemy) -> void:
	_boss = b
	if b:
		_boss_shown_hp = b.hp

func you_died() -> void:
	_died_t = 0.0

func woke() -> void:
	_died_t = -1.0

func ember_gain(n: int) -> void:
	_ember_gain += n
	_ember_gain_t = 2.5

func hurt() -> void:
	_hurt_t = 0.5

func _process(delta: float) -> void:
	_banner_t = maxf(0.0, _banner_t - delta)
	_toast_t = maxf(0.0, _toast_t - delta)
	_hurt_t = maxf(0.0, _hurt_t - delta)
	if _died_t >= 0.0:
		_died_t += delta
	if _ember_gain_t > 0.0:
		_ember_gain_t -= delta
		if _ember_gain_t <= 0.0:
			_ember_gain = 0
	if player:
		_hp_shown = move_toward(_hp_shown, player.hp, maxf(40.0, absf(_hp_shown - player.hp) * 1.5) * delta)
	if _boss and is_instance_valid(_boss):
		_boss_shown_hp = move_toward(_boss_shown_hp, _boss.hp, maxf(150.0, absf(_boss_shown_hp - _boss.hp)) * delta)
	_fps_t += delta
	if _fps_t > 0.5:
		_fps_t = 0.0
		_fps = int(Engine.get_frames_per_second())
	queue_redraw()

func _text(t: String, p: Vector2, fsize: int, col: Color, align := HORIZONTAL_ALIGNMENT_LEFT, width := -1.0, outline := true) -> void:
	if outline:
		draw_string_outline(_font, p, t, align, width, fsize, 5, Color(0, 0, 0, col.a * 0.75))
	draw_string(_font, p, t, align, width, fsize, col)

func _bar(r: Rect2, frac: float, col: Color, ghost := -1.0) -> void:
	draw_rect(r.grow(2.0), Color(0, 0, 0, 0.55))
	draw_rect(r, Color(0.08, 0.07, 0.07, 0.85))
	if ghost > frac:
		draw_rect(Rect2(r.position, Vector2(r.size.x * clampf(ghost, 0.0, 1.0), r.size.y)), Color(0.95, 0.85, 0.6, 0.6))
	draw_rect(Rect2(r.position, Vector2(r.size.x * clampf(frac, 0.0, 1.0), r.size.y)), col)
	draw_rect(Rect2(r.position, Vector2(r.size.x * clampf(frac, 0.0, 1.0), r.size.y * 0.35)), Color(1, 1, 1, 0.12))

func _draw() -> void:
	if suppressed:
		return
	var W := screen().x
	var H := screen().y
	if player:
		# Health (wider as it grows) and stamina
		var hpw := clampf(player.max_hp * 0.95, 260.0, 560.0)
		var stw := clampf(player.max_stamina * 2.4, 200.0, 460.0)
		_bar(Rect2(28, 26, hpw, 15), player.hp / player.max_hp, Color(0.72, 0.12, 0.1), _hp_shown / player.max_hp)
		_bar(Rect2(28, 48, stw, 11), maxf(0.0, player.stamina) / player.max_stamina, Color(0.3, 0.62, 0.28))
		# Embers
		var ember_txt := "%d" % GameState.embers
		_text("EMBERS", Vector2(W - 300, 40), 16, Color(0.75, 0.7, 0.6, 0.9))
		_text(ember_txt, Vector2(W - 300, 70), 30, Color(1.0, 0.85, 0.55))
		if _ember_gain > 0:
			_text("+%d" % _ember_gain, Vector2(W - 300, 98), 22, Color(1.0, 0.75, 0.4, clampf(_ember_gain_t, 0.0, 1.0)))
		# Lock-on mark
		if player.lock_target and is_instance_valid(player.lock_target) and world and world.cam:
			var c3: Camera3D = world.cam.cam
			var tp := player.lock_target.chest()
			if not c3.is_position_behind(tp):
				var sp := c3.unproject_position(tp)
				sp = get_global_transform_with_canvas().affine_inverse() * sp
				draw_circle(sp, 9.0, Color(1, 1, 1, 0.9))
				draw_arc(sp, 15.0, 0.0, TAU, 32, Color(1, 0.9, 0.7, 0.8), 2.5)
	# The boss
	if _boss and is_instance_valid(_boss):
		var bw := minf(W * 0.46, 640.0)
		var bx := (W - bw) * 0.5
		_text(_boss.display_name, Vector2(bx, 92), 22, Color(0.95, 0.9, 0.8))
		_bar(Rect2(bx, 100, bw, 13), _boss.hp / _boss.max_hp, Color(0.62, 0.08, 0.06), _boss_shown_hp / _boss.max_hp)
	# The controls
	if _died_t < 0.0:
		_draw_controls(W, H)
	# What's in reach
	if player and player.interact_target and _died_t < 0.0:
		var b := button("interact")
		if not b.is_empty():
			var lab: String = player.interact_target.interact_label()
			_text(lab, b["pos"] + Vector2(-220, -float(b["r"]) - 14), 22, Color(1, 1, 1), HORIZONTAL_ALIGNMENT_CENTER, 440)
	# Banners and messages
	if _banner_t > 0.0:
		var a := clampf(_banner_t, 0.0, 1.0) * clampf((4.0 - _banner_t) * 3.0, 0.0, 1.0)
		var col := Color(_banner_color.r, _banner_color.g, _banner_color.b, a)
		if _banner != "":
			draw_rect(Rect2(0, H * 0.36, W, 110), Color(0, 0, 0, 0.45 * a))
			_text(_banner, Vector2(0, H * 0.36 + 62), 46, col, HORIZONTAL_ALIGNMENT_CENTER, W)
			_text(_banner_sub, Vector2(0, H * 0.36 + 96), 22, Color(0.9, 0.9, 0.9, a), HORIZONTAL_ALIGNMENT_CENTER, W)
		else:
			_text(_banner_sub, Vector2(0, H * 0.3), 26, Color(1.0, 0.8, 0.6, a), HORIZONTAL_ALIGNMENT_CENTER, W)
	if _toast_t > 0.0:
		_text(_toast, Vector2(0, H * 0.25), 26, Color(1, 0.95, 0.85, clampf(_toast_t, 0.0, 1.0)), HORIZONTAL_ALIGNMENT_CENTER, W)
	# Hurt, and near death
	if player and not player.dead and player.hp < player.max_hp * 0.25:
		var pulse := 0.25 + 0.12 * sin(Time.get_ticks_msec() * 0.006)
		draw_rect(Rect2(0, 0, W, H), Color(0.5, 0.0, 0.0, pulse * 0.35))
	if _died_t >= 0.0:
		var a2 := clampf(_died_t / 1.2, 0.0, 1.0)
		draw_rect(Rect2(0, 0, W, H), Color(0, 0, 0, 0.55 * a2))
		draw_rect(Rect2(0, H * 0.4, W, 120), Color(0, 0, 0, 0.6 * a2))
		_text("YOU DIED", Vector2(0, H * 0.4 + 82), 72, Color(0.72, 0.08, 0.06, a2), HORIZONTAL_ALIGNMENT_CENTER, W)
	if bool(GameState.settings.get("show_fps", false)):
		_text("%d FPS" % _fps, Vector2(30, H - 20), 18, Color(0.8, 1.0, 0.8))

func _draw_controls(W: float, H: float) -> void:
	# The stick
	var k := float(GameState.settings.get("button_scale", 1.0))
	var r := 80.0 * k
	if _stick_finger >= 0:
		draw_circle(_stick_origin, r, Color(0, 0, 0, 0.25))
		draw_arc(_stick_origin, r, 0.0, TAU, 48, Color(1, 1, 1, 0.35), 3.0)
		var off := (_stick_pos - _stick_origin).limit_length(r)
		draw_circle(_stick_origin + off, r * 0.42, Color(1, 1, 1, 0.45))
	else:
		var home := Vector2(200.0 * k, H - 170.0 * k)
		draw_arc(home, r, 0.0, TAU, 48, Color(1, 1, 1, 0.14), 2.0)
		draw_circle(home, r * 0.42, Color(1, 1, 1, 0.12))
	# The buttons
	for b in buttons:
		var id: String = b["id"]
		if id == "interact" and (player == null or player.interact_target == null):
			continue
		var held := _touch_button.values().has(id) or (id == "block" and Pad.block_held) or (id == "dodge" and Pad.dodge_held)
		var c: Color = b["color"]
		var pos: Vector2 = b["pos"]
		var rad: float = b["r"]
		var fill := Color(c.r, c.g, c.b, 0.42 if held else 0.22)
		if id == "lock" and player and player.lock_target:
			fill = Color(c.r, c.g, c.b, 0.5)
		if id == "flask" and GameState.flasks <= 0:
			fill = Color(0.3, 0.3, 0.3, 0.2)
		draw_circle(pos, rad, fill)
		draw_arc(pos, rad, 0.0, TAU, 40, Color(c.r, c.g, c.b, 0.85), 3.0 if not held else 4.5)
		var fs := int(clampf(rad * 0.36, 13.0, 24.0))
		_text(b["label"], pos + Vector2(-rad, fs * 0.36), fs, Color(1, 1, 1, 0.92), HORIZONTAL_ALIGNMENT_CENTER, rad * 2.0)
		if id == "flask":
			_text("%d" % GameState.flasks, pos + Vector2(rad * 0.55, -rad * 0.55), 22, Color(1.0, 0.85, 0.5))
		if id == "dodge":
			_text("hold: run", pos + Vector2(-rad, rad + 18), 13, Color(1, 1, 1, 0.55), HORIZONTAL_ALIGNMENT_CENTER, rad * 2.0)
