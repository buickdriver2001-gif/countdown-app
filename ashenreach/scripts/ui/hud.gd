class_name Hud
extends CanvasLayer
## The screen over the game: the touch controls and readouts (TouchLayer), and the menus: the title, the pause menu,
## settings, resting at a shrine (levelling up, changing gear, travelling between shrines), notes, how to play.

var world: World
var player: Player
var touch: TouchLayer
var _menu: Control = null
var _menu_kind := ""
var _shrine: Shrine = null
var _theme: Theme
var title_open := false

signal title_choice(choice: String)

func setup(w: World) -> void:
	world = w
	player = w.player
	layer = 10
	process_mode = Node.PROCESS_MODE_ALWAYS
	_theme = _make_theme()
	touch = TouchLayer.new()
	touch.name = "Touch"
	touch.world = w
	touch.player = w.player
	add_child(touch)
	touch.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	touch.menu_pressed.connect(open_pause)
	player.said.connect(func(t): touch.toast(t))

func _make_theme() -> Theme:
	var t := Theme.new()
	var font := ThemeDB.fallback_font
	t.default_font = font
	t.default_font_size = 26
	var normal := StyleBoxFlat.new()
	normal.bg_color = Color(0.1, 0.09, 0.08, 0.88)
	normal.border_color = Color(0.62, 0.52, 0.36)
	normal.set_border_width_all(2)
	normal.set_corner_radius_all(6)
	normal.content_margin_left = 22
	normal.content_margin_right = 22
	normal.content_margin_top = 12
	normal.content_margin_bottom = 12
	var hover := normal.duplicate() as StyleBoxFlat
	hover.bg_color = Color(0.2, 0.16, 0.11, 0.95)
	var pressed := normal.duplicate() as StyleBoxFlat
	pressed.bg_color = Color(0.35, 0.26, 0.14, 0.95)
	var disabled := normal.duplicate() as StyleBoxFlat
	disabled.bg_color = Color(0.08, 0.08, 0.08, 0.6)
	disabled.border_color = Color(0.3, 0.3, 0.3)
	for kind in ["Button"]:
		t.set_stylebox("normal", kind, normal)
		t.set_stylebox("hover", kind, hover)
		t.set_stylebox("pressed", kind, pressed)
		t.set_stylebox("disabled", kind, disabled)
		t.set_stylebox("focus", kind, StyleBoxEmpty.new())
		t.set_color("font_color", kind, Color(0.95, 0.9, 0.8))
		t.set_color("font_disabled_color", kind, Color(0.5, 0.5, 0.5))
	var panel := StyleBoxFlat.new()
	panel.bg_color = Color(0.04, 0.035, 0.03, 0.9)
	panel.border_color = Color(0.5, 0.42, 0.3)
	panel.set_border_width_all(2)
	panel.set_corner_radius_all(8)
	panel.content_margin_left = 30
	panel.content_margin_right = 30
	panel.content_margin_top = 24
	panel.content_margin_bottom = 24
	t.set_stylebox("panel", "PanelContainer", panel)
	t.set_color("font_color", "Label", Color(0.92, 0.88, 0.8))
	return t

# ---- Building blocks ----

func _open(kind: String, pause := false) -> VBoxContainer:
	_close_menu()
	touch.release_all()
	touch.suppressed = true
	_menu_kind = kind
	var shade := ColorRect.new()
	shade.color = Color(0, 0, 0, 0.55)
	shade.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	shade.theme = _theme
	add_child(shade)
	_menu = shade
	var center := CenterContainer.new()
	center.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	shade.add_child(center)
	var panel := PanelContainer.new()
	panel.custom_minimum_size = Vector2(560, 0)
	center.add_child(panel)
	var scroll := ScrollContainer.new()
	scroll.horizontal_scroll_mode = ScrollContainer.SCROLL_MODE_DISABLED
	scroll.custom_minimum_size = Vector2(0, 0)
	panel.add_child(scroll)
	var box := VBoxContainer.new()
	box.add_theme_constant_override("separation", 12)
	box.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	scroll.add_child(box)
	# (sized to its contents, at most most of the screen; scrolls past that)
	box.resized.connect(func(): scroll.custom_minimum_size.y = minf(box.size.y, get_viewport().get_visible_rect().size.y * 0.84))
	if pause:
		get_tree().paused = true
	return box

func _close_menu() -> void:
	if _menu:
		_menu.queue_free()
		_menu = null
	_menu_kind = ""
	get_tree().paused = false
	touch.suppressed = false

func menu_open() -> bool:
	return _menu != null

func _title(box: Control, text: String, sub := "") -> void:
	var l := Label.new()
	l.text = text
	l.add_theme_font_size_override("font_size", 40)
	l.add_theme_color_override("font_color", Color(0.96, 0.84, 0.58))
	l.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	box.add_child(l)
	if sub != "":
		var s := Label.new()
		s.text = sub
		s.add_theme_font_size_override("font_size", 20)
		s.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
		s.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
		s.custom_minimum_size = Vector2(500, 0)
		box.add_child(s)

func _label(box: Control, text: String, fsize := 22, color := Color(0.88, 0.85, 0.78)) -> Label:
	var l := Label.new()
	l.text = text
	l.add_theme_font_size_override("font_size", fsize)
	l.add_theme_color_override("font_color", color)
	l.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	l.custom_minimum_size = Vector2(500, 0)
	box.add_child(l)
	return l

func _button(box: Control, text: String, cb: Callable, enabled := true) -> Button:
	var b := Button.new()
	b.text = text
	b.custom_minimum_size = Vector2(500, 64)
	b.disabled = not enabled
	b.pressed.connect(func():
		Sfx.play_ui("ui", -8.0)
		cb.call())
	box.add_child(b)
	return b

# ---- Title ----

func open_title() -> void:
	title_open = true
	var box := _open("title")
	_title(box, "ASHENREACH", "The fire went out. The dead walk the wood. Somewhere past the graves, the Warden keeps the gate.")
	if GameState.has_save():
		_button(box, "Continue", func(): _title_pick("continue"))
	_button(box, "New Game", func():
		if GameState.has_save():
			_confirm_new_game()
		else:
			_title_pick("new"))
	_button(box, "Settings", func(): open_settings("title"))
	_button(box, "How to Play", func(): open_help("title"))
	_button(box, "Credits", func(): open_credits("title"))

func _confirm_new_game() -> void:
	var box := _open("confirm")
	_title(box, "Start again?", "Your journey so far will be lost: your level, your embers and everything you've found.")
	_button(box, "Start a new journey", func(): _title_pick("new"))
	_button(box, "Back", open_title)

func _title_pick(choice: String) -> void:
	title_open = false
	_close_menu()
	title_choice.emit(choice)

# ---- Pause ----

func open_pause() -> void:
	if _menu or player.dead or title_open:
		return
	var box := _open("pause", true)
	_title(box, "Paused", "Level %d   ·   %d embers   ·   %d flasks" % [GameState.level, GameState.embers, GameState.flasks])
	_button(box, "Resume", _close_menu)
	_button(box, "Settings", func(): open_settings("pause"))
	_button(box, "How to Play", func(): open_help("pause"))
	_button(box, "Save and Quit to Title", func():
		GameState.save_game()
		get_tree().paused = false
		GameState.started = false
		get_tree().reload_current_scene())

# ---- Settings ----

func open_settings(back: String) -> void:
	var paused := back == "pause"
	var box := _open("settings", paused)
	_title(box, "Settings")
	_slider(box, "Camera sensitivity", "look_sens", 0.3, 2.5, 0.05)
	_slider(box, "Button size", "button_scale", 0.75, 1.35, 0.05)
	_slider(box, "Camera distance", "camera_distance", 0.75, 1.4, 0.05)
	_slider(box, "Music volume", "music", 0.0, 1.0, 0.05)
	_slider(box, "Sound volume", "sfx", 0.0, 1.0, 0.05)
	_toggle(box, "Invert camera up and down", "invert_y")
	_toggle(box, "Show frames per second", "show_fps")
	_label(box, "Graphics", 24, Color(0.96, 0.84, 0.58))
	var row := HBoxContainer.new()
	row.add_theme_constant_override("separation", 10)
	box.add_child(row)
	for g in [["low", "Low"], ["medium", "Medium"], ["high", "High"]]:
		var b := Button.new()
		b.text = g[1] + (" ✓" if GameState.settings["graphics"] == g[0] else "")
		b.custom_minimum_size = Vector2(160, 60)
		var gid: String = g[0]
		b.pressed.connect(func():
			GameState.set_setting("graphics", gid)
			open_settings(back))
		row.add_child(b)
	_label(box, "Low is smoothest on older phones; High draws farther with sharper shadows.", 18)
	_button(box, "Back", func():
		if back == "title":
			open_title()
		elif back == "pause":
			open_pause()
		else:
			_close_menu())

func _slider(box: Control, text: String, key: String, lo: float, hi: float, step: float) -> void:
	var l := _label(box, "%s: %.2f" % [text, float(GameState.settings[key])], 22)
	var s := HSlider.new()
	s.min_value = lo
	s.max_value = hi
	s.step = step
	s.value = float(GameState.settings[key])
	s.custom_minimum_size = Vector2(500, 44)
	s.value_changed.connect(func(v):
		l.text = "%s: %.2f" % [text, v]
		GameState.set_setting(key, v))
	box.add_child(s)

func _toggle(box: Control, text: String, key: String) -> void:
	var c := CheckButton.new()
	c.text = text
	c.button_pressed = bool(GameState.settings[key])
	c.custom_minimum_size = Vector2(500, 56)
	c.toggled.connect(func(on): GameState.set_setting(key, on))
	box.add_child(c)

# ---- How to play, credits, notes ----

func open_help(back: String) -> void:
	var box := _open("help", back == "pause")
	_title(box, "How to Play")
	for line in [
		"MOVE with your left thumb anywhere on the left of the screen. TURN THE CAMERA by dragging on the right.",
		"ATTACK for quick blows, tapped again for a combo. HEAVY for a slower, harder blow that staggers.",
		"DODGE rolls: you can't be hurt in the middle of a roll. HOLD DODGE to run.",
		"Hold BLOCK to raise your shield: blows cost stamina instead of health. Run out and your guard breaks.",
		"PARRY just as a blow lands to throw the enemy off balance, then ATTACK for a critical strike. Sneak up behind an enemy that hasn't seen you for one too.",
		"LOCK keeps your eyes on one enemy (flick the camera sideways to change target).",
		"FLASK heals. Rest at a shrine (a bonfire) to refill your flasks and heal, but the dead you killed get back up.",
		"Enemies drop EMBERS. At a shrine, spend them to level up. If you die, your embers stay where you fell: get back there before you die again, or they're gone.",
		"Look for what others left behind: new weapons, shields, armour and flasks. Some are hidden off the paths.",
		"The Warden waits in the ruined keep to the north. Pass through the fog when you're ready.",
	]:
		_label(box, "• " + line, 20)
	_button(box, "Back", func():
		if back == "title":
			open_title()
		else:
			open_pause())

func open_credits(back: String) -> void:
	var box := _open("credits")
	_title(box, "Credits")
	_label(box, "Characters, weapons and animations: KayKit Adventurers and Skeletons by Kay Lousberg (CC0).\nForest, village and rocks: Quaternius (CC0). Graveyard and ruins: KayKit Halloween Bits and Dungeon Remastered (CC0).\nSounds: artisticdude, StarNinjas, Fantozzi, haeldb, Ogrebane, qubodup and remaxim (CC0).\nMusic: Creepy Forest, Dungeon Ambience, Epic Boss Battle by Juhani Junkala, Dark Rainy Night by kindland (CC0).\nMade with the Godot Engine.", 18)
	_button(box, "Back", open_title if back == "title" else _close_menu)

func show_note(title: String, text: String) -> void:
	var box := _open("note")
	_title(box, title)
	_label(box, text, 24)
	_button(box, "Close", _close_menu)

# ---- Resting at a shrine ----

func open_rest(s: Shrine) -> void:
	_shrine = s
	var box := _open("rest")
	_title(box, s.title, "You rest by the fire. Health and flasks restored. The dead stir.")
	_button(box, "Level Up  (%d embers)" % GameState.embers, open_level)
	_button(box, "Equipment", open_equipment)
	if GameState.shrines_lit.size() > 1:
		_button(box, "Travel to another shrine", open_travel)
	_button(box, "Leave", leave_rest)

func leave_rest() -> void:
	_close_menu()
	world.leave_rest()

func open_level() -> void:
	var box := _open("level")
	_title(box, "Level %d" % GameState.level, "Embers held: %d     Next level: %d" % [GameState.embers, GameState.level_cost()])
	for a in GameState.ATTRS:
		var row := HBoxContainer.new()
		row.add_theme_constant_override("separation", 12)
		box.add_child(row)
		var l := Label.new()
		l.text = "%s  %d" % [GameState.ATTR_NAMES[a], GameState.attr(a)]
		l.custom_minimum_size = Vector2(250, 0)
		l.add_theme_font_size_override("font_size", 24)
		row.add_child(l)
		var help := Label.new()
		help.text = GameState.ATTR_HELP[a]
		help.add_theme_font_size_override("font_size", 16)
		help.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
		help.custom_minimum_size = Vector2(170, 0)
		row.add_child(help)
		var b := Button.new()
		b.text = "+"
		b.custom_minimum_size = Vector2(70, 60)
		b.disabled = not GameState.can_level()
		var attr_name: String = a
		b.pressed.connect(func():
			if GameState.level_up(attr_name):
				Sfx.play_ui("rest", -4.0, 1.2)
				player.equip_all()
				player.refill()
				world.save_soon(0.2)
			open_level())
		row.add_child(b)
	_label(box, "Health %d    Stamina %d" % [int(GameState.max_hp()), int(GameState.max_stamina())], 22, Color(0.96, 0.84, 0.58))
	_button(box, "Back", func(): open_rest(_shrine))

func open_equipment() -> void:
	var box := _open("equip")
	_title(box, "Equipment")
	_label(box, "Weapon", 24, Color(0.96, 0.84, 0.58))
	for wid in GameState.owned_weapons:
		var w: Dictionary = Data.WEAPONS[wid]
		var on: bool = GameState.weapon == wid
		var id: String = wid
		_button(box, ("✓ " if on else "") + str(w["name"]) + ("  (two hands)" if int(w["hands"]) == 2 else ""), func():
			GameState.weapon = id
			Sfx.play_ui("equip", -2.0)
			player.equip_all()
			open_equipment())
	_label(box, "Shield", 24, Color(0.96, 0.84, 0.58))
	for sid in GameState.owned_shields:
		var s: Dictionary = Data.SHIELDS[sid]
		var on2: bool = GameState.shield == sid
		var id2: String = sid
		_button(box, ("✓ " if on2 else "") + str(s["name"]), func():
			GameState.shield = id2
			Sfx.play_ui("equip", -2.0)
			player.equip_all()
			open_equipment())
	if player.two_handed():
		_label(box, "(A two-handed weapon leaves no hand for a shield: it blocks with the blade.)", 17)
	_label(box, "Armour", 24, Color(0.96, 0.84, 0.58))
	for aid in GameState.owned_armor:
		var a: Dictionary = Data.ARMOR[aid]
		var on3: bool = GameState.armor == aid
		var id3: String = aid
		_button(box, ("✓ " if on3 else "") + str(a["name"]), func():
			GameState.armor = id3
			Sfx.play_ui("equip", -2.0)
			player.equip_all()
			open_equipment())
	_label(box, str(Data.WEAPONS[GameState.weapon]["about"]) + "\n" + str(Data.ARMOR[GameState.armor]["about"]), 18)
	_button(box, "Back", func(): open_rest(_shrine))

func open_travel() -> void:
	var box := _open("travel")
	_title(box, "Travel", "To any shrine you've kindled.")
	for id in GameState.shrines_lit:
		if not world.shrines.has(id) or (_shrine and id == _shrine.id):
			continue
		var s: Shrine = world.shrines[id]
		_button(box, s.title, func():
			_close_menu()
			world.travel_to(s))
	_button(box, "Back", func(): open_rest(_shrine))

# ---- Messages passed to the touch layer ----

func banner(title: String, sub := "") -> void:
	touch.banner(title, sub)

func toast(text: String) -> void:
	touch.toast(text)

func boss_bar(b: Enemy) -> void:
	touch.boss_bar(b)

func you_died() -> void:
	touch.you_died()

func woke() -> void:
	touch.woke()

func ember_gain(n: int) -> void:
	touch.ember_gain(n)

func _unhandled_input(event: InputEvent) -> void:
	if event.is_action_pressed("ui_cancel") and _menu and _menu_kind in ["pause", "settings", "help", "note"]:
		_close_menu()

func _process(_delta: float) -> void:
	if Pad.consume("menu"):
		if _menu == null:
			open_pause()
		elif _menu_kind in ["pause", "note", "help"]:
			_close_menu()
