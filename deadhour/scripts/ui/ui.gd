class_name Ui
## The look of every screen: fonts (Bebas Neue for big type, Oswald for the rest), colours, buttons and panels.

const TEXT := Color(0.94, 0.93, 0.89)
const DIM := Color(0.62, 0.62, 0.6)
const AMBER := Color(0.98, 0.72, 0.2)
const RED := Color(0.86, 0.13, 0.1)
const GREEN := Color(0.35, 0.9, 0.45)
const CYAN := Color(0.35, 0.8, 1.0)
const PANEL := Color(0.055, 0.06, 0.065, 0.94)
const EDGE := Color(1, 1, 1, 0.08)

static var _title: Font
static var _ui := {}
static var _theme: Theme

static func title_font() -> Font:
	if _title == null:
		_title = load("res://assets/fonts/BebasNeue.ttf")
	return _title

## Oswald at a weight (200 light .. 700 bold).
static func font(weight := 500) -> Font:
	if not _ui.has(weight):
		var v := FontVariation.new()
		v.base_font = load("res://assets/fonts/Oswald.ttf")
		v.variation_opentype = {TextServerManager.get_primary_interface().name_to_tag("wght"): weight}
		_ui[weight] = v
	return _ui[weight]

static func label(text: String, size: int, color := TEXT, big := false, weight := 500) -> Label:
	var l := Label.new()
	l.text = text
	l.add_theme_font_override("font", title_font() if big else font(weight))
	l.add_theme_font_size_override("font_size", size)
	l.add_theme_color_override("font_color", color)
	return l

static func shadowed(l: Label, strength := 0.6) -> Label:
	l.add_theme_color_override("font_shadow_color", Color(0, 0, 0, strength))
	l.add_theme_constant_override("shadow_offset_x", 0)
	l.add_theme_constant_override("shadow_offset_y", 2)
	l.add_theme_constant_override("shadow_outline_size", 6)
	return l

static func box(bg: Color, border := EDGE, radius := 10, border_w := 1) -> StyleBoxFlat:
	var s := StyleBoxFlat.new()
	s.bg_color = bg
	s.border_color = border
	s.set_border_width_all(border_w)
	s.set_corner_radius_all(radius)
	s.content_margin_left = 18
	s.content_margin_right = 18
	s.content_margin_top = 10
	s.content_margin_bottom = 10
	s.anti_aliasing = true
	return s

## A big, thumb-sized menu button.
static func button(text: String, size := 26, accent := AMBER) -> Button:
	var b := Button.new()
	b.text = text
	b.focus_mode = Control.FOCUS_NONE
	b.custom_minimum_size = Vector2(0, 58)
	b.add_theme_font_override("font", font(600))
	b.add_theme_font_size_override("font_size", size)
	b.add_theme_color_override("font_color", TEXT)
	b.add_theme_color_override("font_hover_color", TEXT)
	b.add_theme_color_override("font_pressed_color", Color(0.08, 0.06, 0.03))
	b.add_theme_color_override("font_disabled_color", Color(0.4, 0.4, 0.4))
	var normal := box(Color(0.1, 0.105, 0.11, 0.92), Color(1, 1, 1, 0.1), 8)
	normal.border_width_left = 4
	normal.border_color = Color(1, 1, 1, 0.1)
	var hover := normal.duplicate() as StyleBoxFlat
	hover.bg_color = Color(0.16, 0.16, 0.17, 0.95)
	hover.border_color = accent
	var pressed := normal.duplicate() as StyleBoxFlat
	pressed.bg_color = accent
	pressed.border_color = accent
	var disabled := normal.duplicate() as StyleBoxFlat
	disabled.bg_color = Color(0.08, 0.08, 0.08, 0.7)
	b.add_theme_stylebox_override("normal", normal)
	b.add_theme_stylebox_override("hover", hover)
	b.add_theme_stylebox_override("pressed", pressed)
	b.add_theme_stylebox_override("hover_pressed", pressed)
	b.add_theme_stylebox_override("disabled", disabled)
	b.add_theme_stylebox_override("focus", StyleBoxEmpty.new())
	b.alignment = HORIZONTAL_ALIGNMENT_LEFT
	b.pressed.connect(func() -> void: Sfx.play_ui("ui_select_005", -6.0))
	return b

static func panel() -> PanelContainer:
	var p := PanelContainer.new()
	var s := box(PANEL, EDGE, 14)
	s.content_margin_left = 30
	s.content_margin_right = 30
	s.content_margin_top = 24
	s.content_margin_bottom = 24
	p.add_theme_stylebox_override("panel", s)
	return p

static func theme() -> Theme:
	if _theme == null:
		_theme = Theme.new()
		_theme.default_font = font(500)
		_theme.default_font_size = 22
	return _theme

static func clock(seconds: float) -> String:
	var s := int(ceil(maxf(0.0, seconds)))
	return "%d:%02d" % [s / 60, s % 60]
