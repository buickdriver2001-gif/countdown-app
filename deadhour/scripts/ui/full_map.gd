class_name FullMap
extends Control
## The whole city on one screen (the night waits while it is open): where you are, the fuses still out there and
## the big ones carrying them, med kits, the tower, and the streets blocked by pile-ups.

signal closed

var run: Run
var city_tex: ImageTexture
var _map_rect := Rect2()
var _close: Button

func _ready() -> void:
	set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	mouse_filter = Control.MOUSE_FILTER_STOP
	process_mode = Node.PROCESS_MODE_ALWAYS
	_close = Ui.button("CLOSE MAP", 26)
	_close.alignment = HORIZONTAL_ALIGNMENT_CENTER
	_close.custom_minimum_size = Vector2(250, 64)
	_close.set_anchors_and_offsets_preset(Control.PRESET_BOTTOM_RIGHT)
	_close.grow_horizontal = Control.GROW_DIRECTION_BEGIN
	_close.grow_vertical = Control.GROW_DIRECTION_BEGIN
	_close.offset_right = -36
	_close.offset_bottom = -30
	_close.pressed.connect(func() -> void: closed.emit())
	add_child(_close)

func setup(r: Run, tex: ImageTexture) -> void:
	run = r
	city_tex = tex

func _process(_delta: float) -> void:
	if visible:
		queue_redraw()

func _draw() -> void:
	draw_rect(Rect2(Vector2.ZERO, size), Color(0.02, 0.02, 0.03, 0.94))
	if run == null or city_tex == null:
		return
	var side := minf(size.y - 60.0, size.x * 0.62)
	var origin := Vector2(maxf(30.0, size.x * 0.36 - side * 0.5), (size.y - side) * 0.5)
	_map_rect = Rect2(origin, Vector2(side, side))
	var src := Rect2(CityMap.to_px(0, 0), Vector2(City.SIZE, City.SIZE) * CityMap.PX)
	draw_texture_rect_region(city_tex, _map_rect, src)
	draw_rect(_map_rect.grow(2), Color(1, 1, 1, 0.3), false, 2.0)
	var k := side / City.SIZE
	var to := func(p: Vector3) -> Vector2: return origin + Vector2(p.x, p.z) * k
	# Tower and its gate
	var door: Vector2 = to.call(run.city.tower_door)
	CityMap.goal(self, door, 13.0, run.fuses >= Data.FUSES_NEEDED)
	var f := Ui.font(700)
	draw_string(f, door + Vector2(-26, 32), "TOWER", HORIZONTAL_ALIGNMENT_LEFT, -1, 16, CityMap.GOAL)
	for it: Dictionary in run.pickups.items:
		var node := it["node"] as Node3D
		if not is_instance_valid(node):
			continue
		var p: Vector2 = to.call(node.global_position)
		if it["kind"] == "fuse":
			CityMap.fuse(self, p, 9.0, false)
		elif it["kind"] == "medkit":
			CityMap.medkit(self, p, 6.0)
		elif it["kind"] == "crate":
			CityMap.crate(self, p, 7.0)
	for z in run.horde.active:
		if z.alive and z.has_fuse:
			CityMap.fuse(self, to.call(z.global_position), 9.0, true)
	if run.survivor:
		var me: Vector2 = to.call(run.survivor.global_position)
		var pulse := 0.5 + 0.5 * sin(Time.get_ticks_msec() / 180.0)
		draw_arc(me, 16.0 + pulse * 6.0, 0, TAU, 28, Color(1, 1, 1, 0.5 * (1.0 - pulse)), 2.0, true)
		CityMap.player_arrow(self, me, run.survivor.facing, 11.0)
	# Title and key
	var big := Ui.title_font()
	var lx := _map_rect.end.x + 40.0
	draw_string(big, Vector2(lx, 90), "CITY MAP", HORIZONTAL_ALIGNMENT_LEFT, -1, 56, Ui.TEXT)
	var line := "Fuses %d/%d" % [mini(run.fuses, Data.FUSES_NEEDED), Data.FUSES_NEEDED]
	if run.fuses >= Data.FUSES_NEEDED:
		line += "  -  get to the tower"
	draw_string(Ui.font(500), Vector2(lx, 124), line, HORIZONTAL_ALIGNMENT_LEFT, -1, 22, Ui.AMBER)
	var y := 176.0
	var rows := [["YOU", 0], ["FUSE", 1], ["BIG ONE WITH A FUSE", 2], ["MED KIT", 3], ["GUN CRATE", 6], ["TOWER (THE WAY OUT)", 4], ["BLOCKED STREET", 5]]
	for row: Array in rows:
		var at := Vector2(lx + 12, y - 7)
		match int(row[1]):
			0:
				CityMap.player_arrow(self, at, Vector3(0, 0, -1), 10.0)
			1:
				CityMap.fuse(self, at, 8.0, false)
			2:
				CityMap.fuse(self, at, 7.0, true)
			3:
				CityMap.medkit(self, at, 6.0)
			4:
				CityMap.goal(self, at, 10.0, true)
			5:
				draw_rect(Rect2(at - Vector2(10, 4), Vector2(20, 8)), CityMap.BLOCKED)
			6:
				CityMap.crate(self, at, 8.0)
		draw_string(Ui.font(500), Vector2(lx + 36, y), row[0], HORIZONTAL_ALIGNMENT_LEFT, -1, 19, Ui.TEXT)
		y += 40.0
