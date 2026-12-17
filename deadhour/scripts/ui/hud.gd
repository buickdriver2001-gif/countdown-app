class_name Hud
extends CanvasLayer
## What the player sees over the game: portrait with health, stamina and experience; the clock; fuses found; the
## gun and its bullets; an arrow to the next objective; banners and short notes; the perk cards on levelling up;
## and the touch controls.

signal pause_pressed

var run: Run
var touch: Touch
var root: Control
var draw_layer: Control
var _banner: VBoxContainer
var _banner_title: Label
var _banner_sub: Label
var _banner_left := 0.0
var _toasts: VBoxContainer
var _fade: ColorRect
var _fade_tween: Tween
var _hurt: TextureRect
var _hurt_level := 0.0
var _cards: Control
var _cards_row: HBoxContainer
var _cards_title: Label
var _reroll: Button
var _cards_ready := 0.0
var _fps: Label
var minimap: MiniMap
var full_map: FullMap
var _pause_rect := Rect2()
var _shown_hp := 100.0
var _heartbeat := 0.0
var _plate_box: StyleBoxFlat
## Bites: [time, screen direction they came from].
var _marks: Array = []

func _ready() -> void:
	layer = 5
	process_mode = Node.PROCESS_MODE_ALWAYS
	root = Control.new()
	root.name = "Root"
	root.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	root.mouse_filter = Control.MOUSE_FILTER_IGNORE
	root.theme = Ui.theme()
	add_child(root)
	_hurt = TextureRect.new()
	_hurt.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	_hurt.mouse_filter = Control.MOUSE_FILTER_IGNORE
	_hurt.texture = _vignette()
	_hurt.stretch_mode = TextureRect.STRETCH_SCALE
	_hurt.expand_mode = TextureRect.EXPAND_IGNORE_SIZE
	_hurt.modulate = Color(1, 1, 1, 0)
	root.add_child(_hurt)
	touch = Touch.new()
	touch.name = "Touch"
	touch.hud = self
	root.add_child(touch)
	draw_layer = Control.new()
	draw_layer.name = "Gauges"
	draw_layer.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	draw_layer.mouse_filter = Control.MOUSE_FILTER_IGNORE
	draw_layer.draw.connect(_draw_gauges)
	root.add_child(draw_layer)
	minimap = MiniMap.new()
	minimap.name = "MiniMap"
	minimap.position = Vector2(14, 140)
	root.add_child(minimap)
	# Banner (centre)
	_banner = VBoxContainer.new()
	_banner.set_anchors_and_offsets_preset(Control.PRESET_CENTER)
	_banner.grow_horizontal = Control.GROW_DIRECTION_BOTH
	_banner.grow_vertical = Control.GROW_DIRECTION_BOTH
	_banner.alignment = BoxContainer.ALIGNMENT_CENTER
	_banner.mouse_filter = Control.MOUSE_FILTER_IGNORE
	_banner.position.y -= 90
	_banner_title = Ui.shadowed(Ui.label("", 84, Ui.TEXT, true), 0.8)
	_banner_title.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	_banner_sub = Ui.shadowed(Ui.label("", 24, Ui.AMBER, false, 500), 0.8)
	_banner_sub.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	_banner.add_child(_banner_title)
	_banner.add_child(_banner_sub)
	_banner.modulate.a = 0.0
	root.add_child(_banner)
	# Short notes (under the clock)
	_toasts = VBoxContainer.new()
	_toasts.set_anchors_and_offsets_preset(Control.PRESET_CENTER_TOP)
	_toasts.grow_horizontal = Control.GROW_DIRECTION_BOTH
	_toasts.position.y = 128
	_toasts.alignment = BoxContainer.ALIGNMENT_BEGIN
	_toasts.mouse_filter = Control.MOUSE_FILTER_IGNORE
	root.add_child(_toasts)
	_fps = Ui.label("", 16, Ui.DIM)
	_fps.position = Vector2(12, 700)
	_fps.set_anchors_and_offsets_preset(Control.PRESET_BOTTOM_LEFT)
	_fps.position.y -= 30
	root.add_child(_fps)
	_build_cards()
	full_map = FullMap.new()
	full_map.name = "FullMap"
	full_map.visible = false
	full_map.closed.connect(close_map)
	root.add_child(full_map)
	_fade = ColorRect.new()
	_fade.color = Color(0, 0, 0, 0)
	_fade.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	_fade.mouse_filter = Control.MOUSE_FILTER_IGNORE
	root.add_child(_fade)

func attach(r: Run) -> void:
	run = r
	_shown_hp = r.survivor.hp if r and r.survivor else 100.0
	if r and r.survivor:
		r.survivor.hurt.connect(_on_hurt)
	if r:
		minimap.setup(r)
		full_map.setup(r, minimap.city_tex)

func set_playing(on: bool) -> void:
	touch.visible = on
	draw_layer.visible = on
	minimap.visible = on
	if not on and full_map.visible:
		close_map()
	if not on:
		touch.release_all()

func sprinting() -> bool:
	return run != null and run.survivor != null and run.survivor.sprinting

func medkits() -> int:
	return run.survivor.medkits if run and run.survivor else 0

func cards_open() -> bool:
	return _cards.visible

## True where a touch belongs to the screen's own buttons (pause, cards), not to the sticks.
func blocks_touch(p: Vector2) -> bool:
	return _cards.visible or full_map.visible or get_tree().paused or _pause_rect.grow(14.0).has_point(p) \
		or _minimap_rect().has_point(p)

func _minimap_rect() -> Rect2:
	return Rect2(minimap.position, minimap.size).grow(12.0) if minimap.visible else Rect2()

# ---- The map ----

func map_open() -> bool:
	return full_map.visible

## Opens the full map; the night waits until it is closed.
func open_map() -> void:
	if run == null or run.survivor == null or full_map.visible or _cards.visible or get_tree().paused:
		return
	if run.phase == Run.ATTRACT or run.phase == Run.OUT or run.survivor.dead:
		return
	touch.release_all()
	full_map.visible = true
	get_tree().paused = true
	Sfx.play_ui("ui_open_001", -6.0)

func close_map() -> void:
	if not full_map.visible:
		return
	full_map.visible = false
	get_tree().paused = false
	Pad.clear()
	Sfx.play_ui("ui_close_001", -6.0)

# ---- Banners, notes, fades ----

func banner(title: String, sub: String, seconds: float) -> void:
	_banner_title.text = title
	_banner_sub.text = sub
	_banner_sub.visible = sub != ""
	_banner_left = seconds
	_banner.modulate.a = 0.0
	_banner.scale = Vector2.ONE
	Sfx.play_ui("jingle_hit05", -8.0)

func toast(text: String) -> void:
	var l := Ui.shadowed(Ui.label(text, 26, Ui.AMBER, false, 600), 0.9)
	l.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	_toasts.add_child(l)
	while _toasts.get_child_count() > 3:
		var old := _toasts.get_child(0)
		_toasts.remove_child(old)
		old.queue_free()
	var t := create_tween()
	t.tween_interval(1.8)
	t.tween_property(l, "modulate:a", 0.0, 0.5)
	t.tween_callback(l.queue_free)

func fade(to_black: bool, seconds: float) -> void:
	if _fade_tween:
		_fade_tween.kill()
	_fade_tween = create_tween()
	_fade_tween.tween_property(_fade, "color:a", 1.0 if to_black else 0.0, seconds)

func black(on: bool) -> void:
	if _fade_tween:
		_fade_tween.kill()
	_fade.color.a = 1.0 if on else 0.0

func _on_hurt(amount: float) -> void:
	_hurt_level = minf(1.0, _hurt_level + 0.25 + amount * 0.02)
	if run and run.survivor:
		var from := run.survivor.last_hit_from - run.survivor.global_position
		var d := Vector2(from.x, from.z)
		if d.length() > 0.05:
			_marks.append([Time.get_ticks_msec() / 1000.0, d.normalized()])

# ---- Perk cards ----

func _build_cards() -> void:
	_cards = Control.new()
	_cards.name = "Cards"
	_cards.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	_cards.mouse_filter = Control.MOUSE_FILTER_STOP
	_cards.visible = false
	var dim := ColorRect.new()
	dim.color = Color(0, 0, 0, 0.62)
	dim.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	dim.mouse_filter = Control.MOUSE_FILTER_STOP
	_cards.add_child(dim)
	var col := VBoxContainer.new()
	col.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	col.alignment = BoxContainer.ALIGNMENT_CENTER
	col.add_theme_constant_override("separation", 22)
	_cards.add_child(col)
	_cards_title = Ui.shadowed(Ui.label("LEVEL UP", 64, Ui.AMBER, true))
	_cards_title.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	col.add_child(_cards_title)
	_cards_row = HBoxContainer.new()
	_cards_row.alignment = BoxContainer.ALIGNMENT_CENTER
	_cards_row.add_theme_constant_override("separation", 26)
	col.add_child(_cards_row)
	var foot := HBoxContainer.new()
	foot.alignment = BoxContainer.ALIGNMENT_CENTER
	col.add_child(foot)
	_reroll = Ui.button("REROLL", 24)
	_reroll.alignment = HORIZONTAL_ALIGNMENT_CENTER
	_reroll.custom_minimum_size = Vector2(260, 60)
	_reroll.pressed.connect(_on_reroll)
	foot.add_child(_reroll)
	root.add_child(_cards)

func show_cards(ids: Array[String], rerolls: int) -> void:
	touch.release_all()
	_cards.visible = true
	_cards_title.text = "LEVEL %d" % run.level
	_fill_cards(ids, rerolls)
	# (a moment before the cards can be tapped, so thumbs coming off the sticks don't pick one by accident)
	_cards_ready = 0.6
	_cards.modulate.a = 0.0

func _fill_cards(ids: Array[String], rerolls: int) -> void:
	for c in _cards_row.get_children():
		c.queue_free()
	for id in ids:
		_cards_row.add_child(_card(id))
	_reroll.text = "REROLL  (%d)" % rerolls
	_reroll.disabled = rerolls <= 0

func _card(id: String) -> Button:
	var info: Dictionary = Data.PERKS[id]
	var kind := String(info["kind"])
	var accent := Ui.AMBER
	var tag := "PERK"
	match kind:
		"weapon":
			accent = Ui.RED
			tag = "WEAPON"
		"now":
			accent = Ui.GREEN
			tag = "RIGHT NOW"
	var b := Button.new()
	b.focus_mode = Control.FOCUS_NONE
	b.custom_minimum_size = Vector2(300, 330)
	var normal := Ui.box(Color(0.08, 0.085, 0.09, 0.97), Color(accent.r, accent.g, accent.b, 0.55), 14, 2)
	var hover := normal.duplicate() as StyleBoxFlat
	hover.bg_color = Color(0.13, 0.13, 0.14, 0.98)
	hover.border_color = accent
	var pressed := hover.duplicate() as StyleBoxFlat
	pressed.bg_color = Color(accent.r * 0.35, accent.g * 0.35, accent.b * 0.35, 0.98)
	b.add_theme_stylebox_override("normal", normal)
	b.add_theme_stylebox_override("hover", hover)
	b.add_theme_stylebox_override("pressed", pressed)
	b.add_theme_stylebox_override("focus", StyleBoxEmpty.new())
	var v := VBoxContainer.new()
	v.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	v.offset_left = 22
	v.offset_right = -22
	v.offset_top = 22
	v.offset_bottom = -22
	v.mouse_filter = Control.MOUSE_FILTER_IGNORE
	v.add_theme_constant_override("separation", 10)
	b.add_child(v)
	var t := Ui.label(tag, 16, accent, false, 600)
	t.mouse_filter = Control.MOUSE_FILTER_IGNORE
	v.add_child(t)
	var n := Ui.label(String(info["name"]).to_upper(), 44, Ui.TEXT, true)
	n.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	n.mouse_filter = Control.MOUSE_FILTER_IGNORE
	v.add_child(n)
	var d := Ui.label(String(info["text"]), 21, Ui.DIM, false, 400)
	d.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	d.size_flags_vertical = Control.SIZE_EXPAND_FILL
	d.mouse_filter = Control.MOUSE_FILTER_IGNORE
	v.add_child(d)
	if kind == "stat" and int(info["max"]) > 1:
		var have := run.survivor.stacks(id)
		var pips := ""
		for k in int(info["max"]):
			pips += ("■ " if k < have else "□ ")
		var p := Ui.label(pips.strip_edges(), 22, accent, false, 500)
		p.mouse_filter = Control.MOUSE_FILTER_IGNORE
		v.add_child(p)
	b.pressed.connect(_on_card.bind(id))
	return b

func _on_card(id: String) -> void:
	if _cards_ready > 0.0:
		return
	_cards.visible = false
	run.take_card(id)

func _on_reroll() -> void:
	if _cards_ready > 0.0:
		return
	var ids := run.reroll()
	if not ids.is_empty():
		_fill_cards(ids, run.rerolls)

# ---- Every frame ----

func _process(delta: float) -> void:
	if _cards.visible:
		_cards_ready = maxf(0.0, _cards_ready - delta)
		_cards.modulate.a = minf(1.0, _cards.modulate.a + delta * 4.0)
		for c in _cards_row.get_children():
			if c is Button:
				(c as Button).disabled = _cards_ready > 0.0
		_reroll.disabled = _cards_ready > 0.0 or (run != null and run.rerolls <= 0)
	if _banner_left > 0.0:
		_banner_left -= delta
		var a := clampf(_banner_left / 0.4, 0.0, 1.0)
		_banner.modulate.a = minf(1.0, _banner.modulate.a + delta * 5.0) if _banner_left > 0.4 else a
	else:
		_banner.modulate.a = 0.0
	if Pad.consume("map"):
		if full_map.visible:
			close_map()
		else:
			open_map()
	if get_tree().paused:
		return
	_hurt_level = maxf(0.0, _hurt_level - delta * 1.2)
	var low := 0.0
	if run and run.survivor:
		var s := run.survivor
		_shown_hp = move_toward(_shown_hp, s.hp, delta * 60.0)
		var frac := s.hp / s.max_hp()
		if frac < 0.3 and not s.dead:
			low = (0.3 - frac) / 0.3 * (0.55 + 0.45 * absf(sin(Time.get_ticks_msec() / 300.0)))
			_heartbeat -= delta
			if _heartbeat <= 0.0:
				_heartbeat = 0.9
				Sfx.play_ui("heartbeat", -4.0)
	_hurt.modulate.a = clampf(maxf(_hurt_level, low), 0.0, 1.0)
	_fps.visible = bool(Game.settings.get("show_fps", false))
	if _fps.visible:
		_fps.text = "%d FPS" % Engine.get_frames_per_second()
	if Pad.consume("pause", 0.25) and run and run.phase != Run.ATTRACT and not _cards.visible:
		pause_pressed.emit()
	draw_layer.queue_redraw()

func _input(event: InputEvent) -> void:
	if not draw_layer.visible or get_tree().paused:
		return
	if event is InputEventScreenTouch and (event as InputEventScreenTouch).pressed:
		var at := (event as InputEventScreenTouch).position
		if _pause_rect.grow(14.0).has_point(at):
			Sfx.play_ui("ui_open_001", -6.0)
			pause_pressed.emit()
			get_viewport().set_input_as_handled()
		elif _minimap_rect().has_point(at):
			open_map()
			get_viewport().set_input_as_handled()

# ---- The gauges (drawn) ----

## A dark rounded backing so the numbers read over a bright street.
func _plate(c: Control, r: Rect2) -> void:
	if _plate_box == null:
		_plate_box = StyleBoxFlat.new()
		_plate_box.bg_color = Color(0.02, 0.02, 0.025, 0.55)
		_plate_box.set_corner_radius_all(14)
		_plate_box.border_color = Color(1, 1, 1, 0.07)
		_plate_box.set_border_width_all(1)
		_plate_box.anti_aliasing = true
	c.draw_style_box(_plate_box, r)

func _text(c: Control, font: Font, at: Vector2, text: String, fs: int, col: Color, outline := 5) -> void:
	c.draw_string_outline(font, at, text, HORIZONTAL_ALIGNMENT_LEFT, -1, fs, outline, Color(0, 0, 0, 0.75))
	c.draw_string(font, at, text, HORIZONTAL_ALIGNMENT_LEFT, -1, fs, col)

func _draw_gauges() -> void:
	if run == null or run.survivor == null:
		return
	var c := draw_layer
	var s := run.survivor
	var w := c.size.x
	var big := Ui.title_font()
	var f := Ui.font(600)
	var fb := Ui.font(700)
	var t := Time.get_ticks_msec() / 1000.0
	# Left: portrait, level, health, stamina, experience, med kits
	_plate(c, Rect2(10, 10, 418, 118))
	var pc := Vector2(68, 62)
	c.draw_circle(pc, 46, Color(0, 0, 0, 0.6))
	c.draw_circle(pc, 42, Color(0.16, 0.17, 0.15))
	_portrait(c, pc)
	c.draw_arc(pc, 44, 0, TAU, 48, Ui.AMBER, 3.0, true)
	var lv := "LV.%d" % run.level
	var lw := big.get_string_size(lv, HORIZONTAL_ALIGNMENT_LEFT, -1, 28).x
	c.draw_rect(Rect2(pc + Vector2(-lw * 0.5 - 9, 32), Vector2(lw + 18, 28)), Color(0.06, 0.06, 0.06, 0.97))
	c.draw_rect(Rect2(pc + Vector2(-lw * 0.5 - 9, 32), Vector2(lw + 18, 28)), Ui.AMBER, false, 1.5)
	c.draw_string(big, pc + Vector2(-lw * 0.5, 55), lv, HORIZONTAL_ALIGNMENT_LEFT, -1, 28, Ui.AMBER)
	var x0 := 126.0
	var hp_frac := clampf(s.hp / s.max_hp(), 0.0, 1.0)
	var shown := clampf(_shown_hp / s.max_hp(), 0.0, 1.0)
	var hp_col := Color(0.85, 0.15, 0.12)
	if hp_frac < 0.3:
		hp_col = hp_col.lerp(Color(1.0, 0.45, 0.35), 0.5 + 0.5 * sin(t * 8.0))
	_bar(c, Rect2(x0, 24, 284, 26), shown, Color(1, 1, 1, 0.55), hp_frac, hp_col)
	_text(c, fb, Vector2(x0 + 9, 44), "%d" % int(ceil(minf(s.hp, s.max_hp()))), 20, Ui.TEXT, 4)
	var mh := "/ %d" % int(s.max_hp())
	var mhw := f.get_string_size(mh, HORIZONTAL_ALIGNMENT_LEFT, -1, 15).x
	_text(c, f, Vector2(x0 + 284 - mhw - 8, 43), mh, 15, Color(1, 1, 1, 0.75), 3)
	var st := s.stamina / s.max_stamina()
	_bar(c, Rect2(x0, 58, 250, 11), st, Color(0, 0, 0, 0), st, Color(0.95, 0.88, 0.45) if not s._exhausted else Color(0.6, 0.45, 0.3))
	var need := float(Data.xp_for(run.level))
	_bar(c, Rect2(x0, 76, 284, 9), float(run.xp) / need, Color(0, 0, 0, 0), float(run.xp) / need, Ui.CYAN)
	for i in s.medkit_cap():
		var r := Rect2(x0 + i * 34, 92, 28, 28)
		c.draw_rect(r, Color(0, 0, 0, 0.55))
		c.draw_rect(r, Color(1, 1, 1, 0.12), false, 1.0)
		var col := Color(0.9, 0.18, 0.14) if i < s.medkits else Color(0.3, 0.3, 0.3, 0.6)
		c.draw_rect(Rect2(r.position + Vector2(11, 5), Vector2(6, 18)), col)
		c.draw_rect(Rect2(r.position + Vector2(5, 11), Vector2(18, 6)), col)
	# Centre: the clock and what to do
	var clock_s := run.time_left
	var line := ""
	match run.phase:
		Run.CITY, Run.INTRO:
			line = "FIND THE FUSES" if run.fuses < Data.FUSES_NEEDED else "GET TO THE TOWER"
		Run.POWER:
			line = "RESTORING POWER  %d%%" % int(run.power * 100.0)
		Run.ROOF, Run.RIDE:
			clock_s = run.roof_left
			line = "HOLD THE ROOF"
		Run.EXTRACT:
			clock_s = 0.0
			line = "GET TO THE CHOPPER"
	var ct := Ui.clock(clock_s)
	var urgent := run.phase == Run.CITY and clock_s < 60.0
	var cw := big.get_string_size(ct, HORIZONTAL_ALIGNMENT_LEFT, -1, 68).x
	var lw2 := f.get_string_size(line, HORIZONTAL_ALIGNMENT_LEFT, -1, 22).x
	var pw := maxf(cw, lw2) + 48.0
	_plate(c, Rect2(w * 0.5 - pw * 0.5, 8, pw, 112 if run.phase == Run.POWER else 100))
	var clock_col := Ui.TEXT
	if urgent:
		clock_col = Ui.RED.lerp(Color(1, 0.6, 0.55), 0.5 + 0.5 * sin(t * 6.0))
	_text(c, big, Vector2(w * 0.5 - cw * 0.5, 66), ct, 68, clock_col, 6)
	_text(c, fb, Vector2(w * 0.5 - lw2 * 0.5, 94), line, 22, Ui.AMBER, 4)
	if run.phase == Run.POWER:
		_bar(c, Rect2(w * 0.5 - 140, 102, 280, 10), run.power, Color(0, 0, 0, 0), run.power, Ui.GREEN)
	# Right: fuses, the gun and its bullets, the streak; the pause button
	_plate(c, Rect2(w - 330, 10, 236, 150))
	_pause_rect = Rect2(w - 82, 14, 66, 66)
	var pcen := _pause_rect.get_center()
	c.draw_circle(pcen, 30, Color(0, 0, 0, 0.62))
	c.draw_arc(pcen, 30, 0, TAU, 40, Color(1, 1, 1, 0.55), 2.5, true)
	c.draw_rect(Rect2(pcen + Vector2(-10, -12), Vector2(7, 24)), Ui.TEXT)
	c.draw_rect(Rect2(pcen + Vector2(3, -12), Vector2(7, 24)), Ui.TEXT)
	var fx0 := w - 300.0
	_fuse_icon(c, Vector2(fx0, 48))
	var fuse_text := "%d/%d" % [mini(run.fuses, Data.FUSES_NEEDED), Data.FUSES_NEEDED]
	_text(c, big, Vector2(fx0 + 26, 66), fuse_text, 50, Ui.GREEN if run.fuses >= Data.FUSES_NEEDED else Ui.TEXT, 5)
	_text(c, f, Vector2(fx0 + 30 + big.get_string_size(fuse_text, HORIZONTAL_ALIGNMENT_LEFT, -1, 50).x, 64), "FUSES", 15, Ui.DIM, 3)
	var gun_name := String(s.weapon["name"]).to_upper()
	var ammo := "%d / %d" % [s.ammo, s.mag_size()]
	var ammo_col := Ui.TEXT
	var low := s.ammo <= int(ceil(s.mag_size() * 0.25))
	if s.reload_left > 0.0:
		ammo = "RELOADING"
		ammo_col = Ui.AMBER
	elif s.ammo == 0:
		ammo_col = Ui.RED
	elif low:
		ammo_col = Ui.AMBER.lerp(Ui.RED, 0.5 + 0.5 * sin(t * 9.0))
	var gx := w - 110.0
	_text(c, fb, Vector2(fx0 - 8, 100), gun_name, 20, Ui.DIM, 3)
	_text(c, big, Vector2(fx0 - 8, 140), ammo, 42, ammo_col, 5)
	if s.reload_left > 0.0:
		_bar(c, Rect2(fx0 - 8, 146, 200, 6), s.reload_progress(), Color(0, 0, 0, 0), s.reload_progress(), Ui.AMBER)
	if run.streak >= 3:
		var sk := "x%d STREAK" % run.streak
		var sw := fb.get_string_size(sk, HORIZONTAL_ALIGNMENT_LEFT, -1, 24).x
		_text(c, fb, Vector2(gx + 80 - sw, 190), sk, 24, Ui.AMBER, 4)
	_hits(c)
	_damage_marks(c)
	_objective(c)

## A cross where a shot lands (red when it kills), so every hit is felt.
func _hits(c: Control) -> void:
	if run.last_hit_time < 0.0:
		return
	var age := Time.get_ticks_msec() / 1000.0 - run.last_hit_time
	if age > 0.16 or run.cam.is_position_behind(run.last_hit_pos):
		return
	var p := run.cam.unproject_position(run.last_hit_pos)
	var kill := run.last_hit_killed
	var col := Ui.RED if kill else Color(1, 1, 1, 0.95)
	var k := 1.0 - age / 0.16
	var r := (9.0 if kill else 7.0) + 4.0 * (1.0 - k)
	col.a *= k
	for d: Vector2 in [Vector2(1, 1), Vector2(-1, 1), Vector2(1, -1), Vector2(-1, -1)]:
		c.draw_line(p + d.normalized() * r * 0.45, p + d.normalized() * r * 1.25, Color(0, 0, 0, 0.6 * k), 5.0, true)
		c.draw_line(p + d.normalized() * r * 0.45, p + d.normalized() * r * 1.25, col, 2.5, true)

## Red wedges at the screen's edge on the side a bite came from.
func _damage_marks(c: Control) -> void:
	var now := Time.get_ticks_msec() / 1000.0
	var centre := c.size * 0.5
	for m: Array in _marks:
		var age := now - float(m[0])
		if age > 0.9:
			continue
		var dir: Vector2 = m[1]
		var a := (1.0 - age / 0.9) * 0.85
		var radius := minf(c.size.x, c.size.y) * 0.42
		var mid := centre + dir * radius
		var n := Vector2(-dir.y, dir.x)
		var pts := PackedVector2Array([mid + dir * 30.0, mid + n * 46.0, mid - n * 46.0])
		c.draw_colored_polygon(pts, Color(0.95, 0.1, 0.08, a))
	while not _marks.is_empty() and now - float(_marks[0][0]) > 1.0:
		_marks.pop_front()

func _bar(c: Control, r: Rect2, ghost: float, ghost_col: Color, value: float, col: Color) -> void:
	c.draw_rect(r.grow(2), Color(0, 0, 0, 0.6))
	c.draw_rect(r, Color(0.15, 0.15, 0.15, 0.9))
	if ghost_col.a > 0.0 and ghost > value:
		c.draw_rect(Rect2(r.position, Vector2(r.size.x * clampf(ghost, 0.0, 1.0), r.size.y)), ghost_col)
	c.draw_rect(Rect2(r.position, Vector2(r.size.x * clampf(value, 0.0, 1.0), r.size.y)), col)

## A simple drawn face: the survivor's portrait.
func _portrait(c: Control, at: Vector2) -> void:
	var skin := Color(0.84, 0.64, 0.5)
	var jacket := Color(0.24, 0.27, 0.17)
	c.draw_circle(at + Vector2(0, 40), 30, jacket)
	c.draw_rect(Rect2(at + Vector2(-7, 6), Vector2(14, 14)), skin.darkened(0.15))
	c.draw_circle(at + Vector2(0, -4), 17, skin)
	c.draw_arc(at + Vector2(0, -6), 17, PI, TAU, 20, Color(0.2, 0.12, 0.07), 9.0)
	c.draw_circle(at + Vector2(-6, -4), 2.2, Color(0.1, 0.08, 0.06))
	c.draw_circle(at + Vector2(6, -4), 2.2, Color(0.1, 0.08, 0.06))
	if run and run.survivor and run.survivor.hp / run.survivor.max_hp() < 0.5:
		c.draw_line(at + Vector2(4, 4), at + Vector2(10, 10), Color(0.6, 0.05, 0.05), 2.5)

func _fuse_icon(c: Control, at: Vector2) -> void:
	c.draw_rect(Rect2(at + Vector2(-8, -14), Vector2(16, 28)), Color(0.92, 0.88, 0.8))
	c.draw_rect(Rect2(at + Vector2(-8, -3), Vector2(16, 6)), Ui.AMBER)
	c.draw_rect(Rect2(at + Vector2(-10, -18), Vector2(20, 6)), Color(0.85, 0.5, 0.28))
	c.draw_rect(Rect2(at + Vector2(-10, 12), Vector2(20, 6)), Color(0.85, 0.5, 0.28))

func _objective(c: Control) -> void:
	var o := run.objective()
	if o.is_empty() or run.survivor.dead:
		return
	var p: Vector3 = o["pos"]
	var cam := run.cam
	var at := p + Vector3(0, 1.5, 0)
	var size := c.size
	var on_screen := not cam.is_position_behind(at)
	var sp := cam.unproject_position(at)
	var margin := 70.0
	var inside := on_screen and Rect2(Vector2(margin, margin + 90), size - Vector2(margin * 2, margin * 2 + 90)).has_point(sp)
	var dist := int(Vector2(p.x - run.survivor.global_position.x, p.z - run.survivor.global_position.z).length())
	var col := Ui.AMBER if o["label"] != "CHOPPER" else Ui.GREEN
	var f := Ui.font(600)
	if inside:
		var bob := sin(Time.get_ticks_msec() / 200.0) * 4.0
		var tip := sp + Vector2(0, -26 + bob)
		c.draw_colored_polygon(PackedVector2Array([tip, tip + Vector2(-11, -16), tip + Vector2(11, -16)]), col)
		return
	# Off screen: an arrow at the edge, pointing the way
	var centre := size * 0.5
	var dir := (sp - centre)
	if not on_screen:
		dir = -dir
	if dir.length() < 1.0:
		return
	dir = dir.normalized()
	var half := size * 0.5 - Vector2(margin, margin)
	var k := minf(half.x / maxf(0.001, absf(dir.x)), half.y / maxf(0.001, absf(dir.y)))
	var edge := centre + dir * k
	edge.y = maxf(edge.y, 170.0)
	var n := Vector2(-dir.y, dir.x)
	var pts := PackedVector2Array([edge + dir * 22.0, edge - dir * 6.0 + n * 14.0, edge - dir * 6.0 - n * 14.0])
	c.draw_colored_polygon(pts, col)
	var text := "%s  %dm" % [o["label"], dist]
	var tw := f.get_string_size(text, HORIZONTAL_ALIGNMENT_LEFT, -1, 18).x
	var tp := edge - dir * 34.0 + Vector2(-tw * 0.5, 6)
	c.draw_string(f, tp + Vector2(1, 1), text, HORIZONTAL_ALIGNMENT_LEFT, -1, 18, Color(0, 0, 0, 0.7))
	c.draw_string(f, tp, text, HORIZONTAL_ALIGNMENT_LEFT, -1, 18, col)

static func _vignette() -> Texture2D:
	var g := Gradient.new()
	g.set_color(0, Color(0.6, 0.0, 0.0, 0.0))
	g.set_color(1, Color(0.6, 0.0, 0.0, 0.85))
	g.add_point(0.55, Color(0.6, 0.0, 0.0, 0.0))
	var t := GradientTexture2D.new()
	t.gradient = g
	t.fill = GradientTexture2D.FILL_RADIAL
	t.fill_from = Vector2(0.5, 0.5)
	t.fill_to = Vector2(1.05, 0.5)
	t.width = 256
	t.height = 256
	return t
