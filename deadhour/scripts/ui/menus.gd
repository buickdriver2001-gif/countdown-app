class_name Menus
extends CanvasLayer
## The menus: the title screen over the living city, pause, settings, controls, the leaderboard, credits, the end
## of night card, and a confirm box. Panels only close with their own buttons, never by a stray tap outside.

signal play_pressed(new_game: bool)
signal resume_saved_pressed
signal resume_pressed
signal quit_run_pressed
signal next_night_pressed
signal main_menu_pressed

var root: Control
var _screen: Control
var _stack: Array[Control] = []
var in_run := false

func _ready() -> void:
	layer = 10
	process_mode = Node.PROCESS_MODE_ALWAYS
	root = Control.new()
	root.name = "Root"
	root.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	root.mouse_filter = Control.MOUSE_FILTER_IGNORE
	root.theme = Ui.theme()
	add_child(root)

func clear() -> void:
	for c in root.get_children():
		c.queue_free()
	_stack.clear()
	_screen = null

func is_open() -> bool:
	return root.get_child_count() > 0 and _screen != null

## Something to go back from (the phone's back button): closes the top panel. Returns true if it did.
func back() -> bool:
	if _stack.size() > 1:
		var top: Control = _stack.pop_back()
		top.queue_free()
		_stack.back().visible = true
		Sfx.play_ui("ui_close_001", -6.0)
		return true
	return false

func _push(c: Control) -> void:
	if not _stack.is_empty():
		_stack.back().visible = false
	_stack.append(c)
	root.add_child(c)
	_screen = c

func _full() -> Control:
	var c := Control.new()
	c.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	c.mouse_filter = Control.MOUSE_FILTER_STOP
	return c

func _dim(c: Control, alpha: float) -> void:
	var d := ColorRect.new()
	d.color = Color(0, 0, 0, alpha)
	d.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	d.mouse_filter = Control.MOUSE_FILTER_STOP
	c.add_child(d)

## A centred panel with a title, on a dimmed screen; returns the panel's column to fill.
func _dialog(title: String, width := 620.0, dim := 0.7) -> VBoxContainer:
	var c := _full()
	_dim(c, dim)
	var center := CenterContainer.new()
	center.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	c.add_child(center)
	var p := Ui.panel()
	p.custom_minimum_size = Vector2(width, 0)
	center.add_child(p)
	var v := VBoxContainer.new()
	v.add_theme_constant_override("separation", 12)
	p.add_child(v)
	var t := Ui.label(title, 54, Ui.TEXT, true)
	v.add_child(t)
	_push(c)
	return v

func _back_button(v: VBoxContainer, text := "BACK") -> Button:
	var b := Ui.button(text)
	b.pressed.connect(func() -> void: back())
	v.add_child(b)
	return b

# ---- Title screen ----

func main_menu() -> void:
	clear()
	in_run = false
	var c := _full()
	c.mouse_filter = Control.MOUSE_FILTER_IGNORE
	# A dark wash on the left so the words read over the city
	var wash := TextureRect.new()
	var g := Gradient.new()
	g.set_color(0, Color(0, 0, 0, 0.85))
	g.set_color(1, Color(0, 0, 0, 0.0))
	var gt := GradientTexture2D.new()
	gt.gradient = g
	gt.fill_from = Vector2(0.0, 0.5)
	gt.fill_to = Vector2(1.0, 0.5)
	wash.texture = gt
	wash.set_anchors_and_offsets_preset(Control.PRESET_LEFT_WIDE)
	wash.offset_right = 760
	wash.stretch_mode = TextureRect.STRETCH_SCALE
	wash.expand_mode = TextureRect.EXPAND_IGNORE_SIZE
	wash.mouse_filter = Control.MOUSE_FILTER_IGNORE
	c.add_child(wash)
	var v := VBoxContainer.new()
	v.set_anchors_and_offsets_preset(Control.PRESET_LEFT_WIDE)
	v.offset_left = 64
	v.offset_right = 520
	v.offset_top = 40
	v.offset_bottom = -30
	v.alignment = BoxContainer.ALIGNMENT_CENTER
	v.add_theme_constant_override("separation", 10)
	c.add_child(v)
	var title := HBoxContainer.new()
	title.add_theme_constant_override("separation", 14)
	title.add_child(Ui.shadowed(Ui.label("DEAD", 112, Ui.TEXT, true), 0.9))
	title.add_child(Ui.shadowed(Ui.label("HOUR", 112, Ui.RED, true), 0.9))
	v.add_child(title)
	var tag := Ui.label("Six fuses. One tower. The night is coming.", 22, Ui.DIM, false, 400)
	v.add_child(tag)
	var gap := Control.new()
	gap.custom_minimum_size = Vector2(0, 14)
	v.add_child(gap)
	var saved := Game.load_run()
	if not saved.is_empty():
		var left := "ON THE ROOF" if bool(saved.get("roof", false)) else "%s LEFT" % Ui.clock(Data.RUN_SECONDS - float(saved.get("elapsed", 0.0)))
		var res := Ui.button("RESUME NIGHT %d  ·  %s" % [Game.night, left], 28, Ui.GREEN)
		res.pressed.connect(func() -> void: resume_saved_pressed.emit())
		v.add_child(res)
		var fresh := Ui.button("RESTART NIGHT %d" % Game.night, 22)
		fresh.pressed.connect(func() -> void:
			confirm("RESTART THE NIGHT?", "Your saved night will be lost.", "RESTART", func() -> void: play_pressed.emit(false)))
		v.add_child(fresh)
	elif Game.runs > 0:
		var cont := Ui.button("CONTINUE  -  NIGHT %d" % Game.night, 28)
		cont.pressed.connect(func() -> void: play_pressed.emit(false))
		v.add_child(cont)
	var newb := Ui.button("NEW GAME", 28)
	newb.pressed.connect(_new_game)
	v.add_child(newb)
	if Game.extractions > 0:
		var nm := Ui.button("NIGHTMARE MODE:  %s" % ("ON" if Game.nightmare else "OFF"), 24, Ui.RED)
		nm.pressed.connect(func() -> void:
			Game.nightmare = not Game.nightmare
			Game.save_profile()
			nm.text = "NIGHTMARE MODE:  %s" % ("ON" if Game.nightmare else "OFF"))
		v.add_child(nm)
	var row := HBoxContainer.new()
	row.add_theme_constant_override("separation", 10)
	for item: Array in [["SCORES", leaderboard], ["CONTROLS", controls], ["SETTINGS", settings]]:
		var b := Ui.button(item[0], 22)
		b.size_flags_horizontal = Control.SIZE_EXPAND_FILL
		b.alignment = HORIZONTAL_ALIGNMENT_CENTER
		b.pressed.connect(item[1])
		row.add_child(b)
	v.add_child(row)
	var row2 := HBoxContainer.new()
	row2.add_theme_constant_override("separation", 10)
	var cred := Ui.button("CREDITS", 22)
	cred.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	cred.alignment = HORIZONTAL_ALIGNMENT_CENTER
	cred.pressed.connect(credits)
	row2.add_child(cred)
	var ex := Ui.button("EXIT", 22)
	ex.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	ex.alignment = HORIZONTAL_ALIGNMENT_CENTER
	ex.pressed.connect(func() -> void: get_tree().quit())
	row2.add_child(ex)
	v.add_child(row2)
	# Stats, bottom right
	var stats := Ui.label("", 18, Ui.DIM, false, 400)
	stats.set_anchors_and_offsets_preset(Control.PRESET_BOTTOM_RIGHT)
	stats.grow_horizontal = Control.GROW_DIRECTION_BEGIN
	stats.grow_vertical = Control.GROW_DIRECTION_BEGIN
	stats.offset_right = -36
	stats.offset_bottom = -28
	stats.horizontal_alignment = HORIZONTAL_ALIGNMENT_RIGHT
	var next := _next_unlock()
	stats.text = "BEST %s   ·   KILLS %d   ·   ESCAPES %d%s" % [_num(Game.best_score), Game.total_kills, Game.extractions,
		("\n" + next) if next != "" else ""]
	c.add_child(stats)
	_push(c)

func _next_unlock() -> String:
	for u: Dictionary in Data.UNLOCKS:
		if not Game.unlocked.has(String(u["id"])):
			return "Next card unlocks at %s total score (%s so far)" % [_num(int(u["score"])), _num(Game.total_score)]
	return ""

func _new_game() -> void:
	if Game.runs == 0:
		play_pressed.emit(true)
		return
	confirm("START OVER?", "Back to Night 1. Your scores and unlocked cards stay.", "START", func() -> void:
		play_pressed.emit(true))

# ---- Pause ----

func pause_menu() -> void:
	clear()
	in_run = true
	var v := _dialog("PAUSED", 520)
	var r := Ui.button("RESUME", 28)
	r.pressed.connect(func() -> void: resume_pressed.emit())
	v.add_child(r)
	var s := Ui.button("SETTINGS")
	s.pressed.connect(settings)
	v.add_child(s)
	var c := Ui.button("CONTROLS")
	c.pressed.connect(controls)
	v.add_child(c)
	var q := Ui.button("QUIT TO MENU", 26, Ui.RED)
	q.pressed.connect(func() -> void:
		confirm("LEAVE THIS NIGHT?", "It's saved: pick it up again from the title screen.", "LEAVE", func() -> void: quit_run_pressed.emit()))
	v.add_child(q)

# ---- Settings ----

func settings() -> void:
	var v := _dialog("SETTINGS", 680)
	v.add_child(_slider("MUSIC", "music"))
	v.add_child(_slider("SOUND", "sfx"))
	v.add_child(_choice("GRAPHICS", "graphics", ["low", "medium", "high"], "Low: fewer zombies, no shadows. Takes effect next night."))
	v.add_child(_toggle("AIM ASSIST", "aim_assist"))
	v.add_child(_toggle("VIBRATION", "vibration"))
	v.add_child(_slider("BUTTON SIZE", "button_scale", 0.7, 1.5))
	v.add_child(_toggle("SHOW FPS", "show_fps"))
	_back_button(v)

func _row(text: String) -> HBoxContainer:
	var h := HBoxContainer.new()
	h.custom_minimum_size = Vector2(0, 54)
	var l := Ui.label(text, 22, Ui.TEXT, false, 500)
	l.custom_minimum_size = Vector2(200, 0)
	h.add_child(l)
	return h

func _slider(text: String, key: String, lo := 0.0, hi := 1.0) -> Control:
	var h := _row(text)
	var s := HSlider.new()
	s.min_value = lo
	s.max_value = hi
	s.step = 0.05
	s.value = float(Game.settings.get(key, 1.0))
	s.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	s.size_flags_vertical = Control.SIZE_SHRINK_CENTER
	s.custom_minimum_size = Vector2(0, 40)
	s.focus_mode = Control.FOCUS_NONE
	s.add_theme_stylebox_override("slider", Ui.box(Color(0.2, 0.2, 0.2), Ui.EDGE, 4))
	s.add_theme_stylebox_override("grabber_area", Ui.box(Ui.AMBER, Ui.AMBER, 4))
	s.add_theme_stylebox_override("grabber_area_highlight", Ui.box(Ui.AMBER, Ui.AMBER, 4))
	s.add_theme_icon_override("grabber", _dot_icon(Ui.TEXT))
	s.add_theme_icon_override("grabber_highlight", _dot_icon(Ui.AMBER))
	s.value_changed.connect(func(val: float) -> void: Game.set_setting(key, val))
	h.add_child(s)
	return h

func _toggle(text: String, key: String) -> Control:
	var h := _row(text)
	var b := Ui.button("ON" if bool(Game.settings.get(key, false)) else "OFF", 22)
	b.custom_minimum_size = Vector2(140, 50)
	b.alignment = HORIZONTAL_ALIGNMENT_CENTER
	b.pressed.connect(func() -> void:
		var on := not bool(Game.settings.get(key, false))
		Game.set_setting(key, on)
		b.text = "ON" if on else "OFF")
	h.add_child(b)
	return h

func _choice(text: String, key: String, options: Array, note: String) -> Control:
	var v := VBoxContainer.new()
	var h := _row(text)
	v.add_child(h)
	var buttons: Array[Button] = []
	for o: String in options:
		var b := Ui.button(o.to_upper(), 20)
		b.custom_minimum_size = Vector2(120, 48)
		b.alignment = HORIZONTAL_ALIGNMENT_CENTER
		b.toggle_mode = true
		b.button_pressed = String(Game.settings.get(key, "")) == o
		buttons.append(b)
		h.add_child(b)
	for i in buttons.size():
		var me := buttons[i]
		var value: String = options[i]
		me.pressed.connect(func() -> void:
			Game.set_setting(key, value)
			for other in buttons:
				other.button_pressed = other == me)
	var n := Ui.label(note, 16, Ui.DIM, false, 400)
	v.add_child(n)
	return v

static func _dot_icon(c: Color) -> Texture2D:
	var img := Image.create(28, 28, false, Image.FORMAT_RGBA8)
	for y in 28:
		for x in 28:
			var d := Vector2(x - 13.5, y - 13.5).length()
			img.set_pixel(x, y, Color(c.r, c.g, c.b, clampf(13.0 - d, 0.0, 1.0)))
	return ImageTexture.create_from_image(img)

# ---- Controls ----

func controls() -> void:
	var v := _dialog("CONTROLS", 760)
	var lines := [
		["LEFT STICK", "Bottom left. Push the knob to run; the stick itself stays put."],
		["RIGHT STICK", "Bottom right. Push to aim; past the inner ring it fires."],
		["SPRINT", "Sprint on and off. Uses stamina; aiming stops it."],
		["MED", "Patch yourself up with a med kit."],
		["RELOAD", "Reload early (it reloads by itself when empty)."],
		["MAP", "Tap the small map (top left) for the whole city. The night waits while it's open."],
		["THE NIGHT", "Find 6 fuses (follow the arrow and the beams of light), power the tower's lift, hold the roof until the helicopter lands, then get aboard."],
		["GAME PAD", "Sticks to move and aim, L3 or LB sprint, Y or R3 med kit, X reload, Start pause."],
	]
	for l: Array in lines:
		var h := HBoxContainer.new()
		h.add_theme_constant_override("separation", 16)
		var k := Ui.label(l[0], 20, Ui.AMBER, false, 600)
		k.custom_minimum_size = Vector2(170, 0)
		h.add_child(k)
		var t := Ui.label(l[1], 19, Ui.TEXT, false, 400)
		t.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
		t.size_flags_horizontal = Control.SIZE_EXPAND_FILL
		h.add_child(t)
		v.add_child(h)
	_back_button(v)

# ---- Leaderboard ----

func leaderboard() -> void:
	var v := _dialog("BEST NIGHTS", 700)
	if Game.leaderboard.is_empty():
		v.add_child(Ui.label("No nights survived yet. Get out there.", 22, Ui.DIM, false, 400))
	var i := 1
	for e: Dictionary in Game.leaderboard:
		var h := HBoxContainer.new()
		var rank := Ui.label("%d." % i, 26, Ui.AMBER, true)
		rank.custom_minimum_size = Vector2(48, 0)
		h.add_child(rank)
		var score := Ui.label(_num(int(e.get("score", 0))), 30, Ui.TEXT, true)
		score.custom_minimum_size = Vector2(150, 0)
		h.add_child(score)
		var tags := "Night %d · Level %d · %d kills" % [int(e.get("night", 1)), int(e.get("level", 1)), int(e.get("kills", 0))]
		if bool(e.get("extracted", false)):
			tags += " · ESCAPED"
		if bool(e.get("nightmare", false)):
			tags += " · NIGHTMARE"
		h.add_child(Ui.label(tags, 18, Ui.DIM, false, 400))
		v.add_child(h)
		i += 1
	_back_button(v)

# ---- Credits ----

func credits() -> void:
	var v := _dialog("CREDITS", 820)
	var scroll := ScrollContainer.new()
	scroll.custom_minimum_size = Vector2(0, 380)
	scroll.horizontal_scroll_mode = ScrollContainer.SCROLL_MODE_DISABLED
	v.add_child(scroll)
	var t := Ui.label(CREDITS_TEXT, 17, Ui.TEXT, false, 400)
	t.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	t.custom_minimum_size = Vector2(740, 0)
	scroll.add_child(t)
	_back_button(v)

const CREDITS_TEXT := """DEAD HOUR — an original game. Made with the Godot Engine (MIT licence).

PEOPLE AND ANIMATIONS: Universal Animation Library 1 and 2 by Quaternius (CC0).
CITY: Downtown City MegaKit by Quaternius (CC0). City Builder Bits by Kay Lousberg / KayKit (CC0).
CARS, BUS, PLANE AND GUNS: Quaternius — Realistic Car Pack, Public Transport, Airplane, Animated FPS Guns (CC0).
HELICOPTER: Low Poly Helicopter by AURAS1K (MIT licence).
SOUNDS: zombie voices by artisticdude (OpenGameArt, CC0); impacts, footsteps, glass, metal latches and clicks, cloth, creaks, interface sounds, voice-over and jingles by Kenney (CC0); gathered through the Open Game SFX Index. Gunshots, explosion, helicopter, lift bell, heartbeat, fire, rain, wind, sirens, car alarms, falling debris and distant gunfire made for this game; reloads put together from Kenney's latches and clicks.
MUSIC: "Dungeon Ambience" by yd, "Dark Rainy Night" by kindland, "Epic Boss Battle" by Juhani Junkala (all CC0, OpenGameArt).
FONTS: Bebas Neue by Dharma Type, Oswald by the Oswald Project Authors (SIL Open Font Licence).

Thank you to everyone who gives their work away for free."""

# ---- End of the night ----

func results(r: Dictionary) -> void:
	clear()
	in_run = true
	var got_out := bool(r.get("extracted", false))
	var v := _dialog("NIGHT %d  %s" % [int(r["night"]), "SURVIVED" if got_out else "LOST"], 720, 0.55)
	var title := v.get_child(0) as Label
	title.add_theme_color_override("font_color", Ui.GREEN if got_out else Ui.RED)
	if String(r.get("reason", "")) != "":
		v.add_child(Ui.label(String(r["reason"]), 20, Ui.DIM, false, 400))
	var grid := GridContainer.new()
	grid.columns = 4
	grid.add_theme_constant_override("h_separation", 26)
	grid.add_theme_constant_override("v_separation", 4)
	v.add_child(grid)
	var rows := [
		["LEVEL", str(r["level"])], ["TIME", Ui.clock(float(r["time"]))],
		["FUSES", "%d/%d" % [int(r["fuses"]), Data.FUSES_NEEDED]], ["KILLS", str(r["kills"])],
		["BEST STREAK", str(r["streak"])], ["BEST GUN", String(r["weapon"]).to_upper()],
	]
	for row: Array in rows:
		grid.add_child(Ui.label(row[0], 18, Ui.DIM, false, 500))
		grid.add_child(Ui.label(row[1], 26, Ui.TEXT, true))
	var sep := HSeparator.new()
	v.add_child(sep)
	var score_rows := [["SCORE", int(r["base"])]]
	if int(r["extraction"]) > 0:
		score_rows.append(["ESCAPE BONUS", int(r["extraction"])])
	if int(r["time_bonus"]) > 0:
		score_rows.append(["TIME BONUS", int(r["time_bonus"])])
	if bool(r.get("nightmare", false)):
		score_rows.append(["NIGHTMARE", "x1.5"])
	for sr: Array in score_rows:
		var h := HBoxContainer.new()
		var a := Ui.label(sr[0], 20, Ui.DIM, false, 500)
		a.size_flags_horizontal = Control.SIZE_EXPAND_FILL
		h.add_child(a)
		h.add_child(Ui.label(_num(sr[1]) if sr[1] is int else str(sr[1]), 26, Ui.TEXT, true))
		v.add_child(h)
	var total := HBoxContainer.new()
	var tl := Ui.label("TOTAL", 30, Ui.AMBER, true)
	tl.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	total.add_child(tl)
	total.add_child(Ui.label(_num(int(r["total"])), 44, Ui.AMBER, true))
	v.add_child(total)
	var unlocks: Array = r.get("unlocks", [])
	for u: String in unlocks:
		v.add_child(Ui.label("NEW CARD UNLOCKED: %s" % String(Data.PERKS[u]["name"]).to_upper(), 22, Ui.GREEN, false, 600))
	var buttons := HBoxContainer.new()
	buttons.add_theme_constant_override("separation", 12)
	var nxt := Ui.button("NEXT NIGHT" if got_out else "TRY AGAIN", 28)
	nxt.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	nxt.alignment = HORIZONTAL_ALIGNMENT_CENTER
	nxt.pressed.connect(func() -> void: next_night_pressed.emit())
	buttons.add_child(nxt)
	var menu := Ui.button("MAIN MENU", 24)
	menu.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	menu.alignment = HORIZONTAL_ALIGNMENT_CENTER
	menu.pressed.connect(func() -> void: main_menu_pressed.emit())
	buttons.add_child(menu)
	v.add_child(buttons)

# ---- Confirm ----

func confirm(title: String, text: String, yes: String, then: Callable) -> void:
	var v := _dialog(title, 560)
	var t := Ui.label(text, 20, Ui.DIM, false, 400)
	t.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	v.add_child(t)
	var h := HBoxContainer.new()
	h.add_theme_constant_override("separation", 12)
	var y := Ui.button(yes, 24, Ui.RED)
	y.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	y.alignment = HORIZONTAL_ALIGNMENT_CENTER
	y.pressed.connect(func() -> void:
		back()
		then.call())
	h.add_child(y)
	var n := Ui.button("CANCEL", 24)
	n.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	n.alignment = HORIZONTAL_ALIGNMENT_CENTER
	n.pressed.connect(func() -> void: back())
	h.add_child(n)
	v.add_child(h)

## The loading card shown while a city is being built.
const TIPS := [
	"Bloaters burst when they reach you. Shoot them in a crowd.",
	"Red barrels explode. So do bloaters next to them.",
	"Tap the minimap for the whole city.",
	"A big one with a yellow ring on the map is carrying a fuse.",
	"Gun crates glow green. Walk over one to take its gun.",
	"Your night saves when you pause or leave the game.",
	"Sprint uses stamina. Aiming ends a sprint.",
	"Push the aim stick past its inner ring to fire.",
]

## The card shown while a city is being built. (The night's number comes on the night's own title, once.)
func loading(text := "") -> void:
	clear()
	var c := _full()
	var bg := ColorRect.new()
	bg.color = Color(0.02, 0.02, 0.03)
	bg.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	c.add_child(bg)
	var v := VBoxContainer.new()
	v.set_anchors_and_offsets_preset(Control.PRESET_CENTER)
	v.grow_horizontal = Control.GROW_DIRECTION_BOTH
	v.grow_vertical = Control.GROW_DIRECTION_BOTH
	v.alignment = BoxContainer.ALIGNMENT_CENTER
	v.add_theme_constant_override("separation", 8)
	c.add_child(v)
	var title := HBoxContainer.new()
	title.alignment = BoxContainer.ALIGNMENT_CENTER
	title.add_theme_constant_override("separation", 12)
	title.add_child(Ui.label("DEAD", 72, Ui.TEXT, true))
	title.add_child(Ui.label("HOUR", 72, Ui.RED, true))
	v.add_child(title)
	var sub := Ui.label(text if text != "" else "Loading the city...", 22, Ui.DIM, false, 500)
	sub.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	v.add_child(sub)
	var tip := Ui.label("TIP: " + String(TIPS[randi() % TIPS.size()]), 19, Ui.AMBER, false, 400)
	tip.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	tip.custom_minimum_size = Vector2(0, 60)
	tip.vertical_alignment = VERTICAL_ALIGNMENT_BOTTOM
	v.add_child(tip)
	_push(c)

static func _num(n: int) -> String:
	var s := str(absi(n))
	var out := ""
	while s.length() > 3:
		out = "," + s.substr(s.length() - 3) + out
		s = s.substr(0, s.length() - 3)
	return ("-" if n < 0 else "") + s + out
