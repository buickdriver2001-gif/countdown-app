class_name MiniMap
extends Control
## The small map under the health bars: the streets round the survivor (north up, like the camera), the dead
## nearby, fuses, med kits and the tower, with arrows at its edge for what is further off. Tap it for the full map.

## How many metres across it shows (in the city; the roof fits whole).
const VIEW := 110.0
const ROOF_VIEW := 30.0

var run: Run
var city_tex: ImageTexture
var roof_tex: ImageTexture

func _init() -> void:
	mouse_filter = Control.MOUSE_FILTER_IGNORE
	custom_minimum_size = Vector2(196, 196)
	size = custom_minimum_size

func setup(r: Run) -> void:
	run = r
	city_tex = CityMap.city_texture(r.city)
	roof_tex = CityMap.roof_texture(r.city)
	queue_redraw()

func on_roof() -> bool:
	return run != null and run.survivor != null and run.survivor.global_position.y > run.city.roof_y - 2.0

func _process(_delta: float) -> void:
	if visible:
		queue_redraw()

func _draw() -> void:
	if run == null or run.survivor == null or city_tex == null:
		return
	var box := Rect2(Vector2.ZERO, size)
	draw_rect(box.grow(3), Color(0, 0, 0, 0.75))
	var s := run.survivor
	var me := Vector2(s.global_position.x, s.global_position.z)
	var roof := on_roof()
	var view := ROOF_VIEW if roof else VIEW
	var k := size.x / view
	var centre := size * 0.5
	if roof:
		var tm := run.city.tower_min
		var origin := centre + (tm - me) * k
		draw_rect(box, Color(0.05, 0.05, 0.06))
		draw_texture_rect(roof_tex, Rect2(origin, Vector2(City.TOWER, City.TOWER) * k), false)
	else:
		var src_c := CityMap.to_px(me.x, me.y)
		var half := Vector2(view, view) * 0.5 * CityMap.PX
		draw_texture_rect_region(city_tex, box, Rect2(src_c - half, half * 2.0))
	# The tower's door (or the pad on the roof)
	if roof:
		var pad := Vector2(run.city.helipad.x, run.city.helipad.z)
		var pp := centre + (pad - me) * k
		draw_arc(pp, 3.4 * k, 0, TAU, 28, CityMap.FUSE, 2.0, true)
		draw_string(Ui.font(700), pp + Vector2(-5, 6), "H", HORIZONTAL_ALIGNMENT_LEFT, -1, 16, CityMap.FUSE)
	else:
		var door := Vector2(run.city.tower_door.x, run.city.tower_door.z)
		var all_in := run.fuses >= Data.FUSES_NEEDED
		_edge_marker(door, me, k, centre, func(at: Vector2) -> void: CityMap.goal(self, at, 8.0, all_in), CityMap.GOAL)
	# The dead nearby
	for z in run.horde.active:
		if not z.alive:
			continue
		var zp := centre + (Vector2(z.global_position.x, z.global_position.z) - me) * k
		if box.grow(-2).has_point(zp) and absf(z.global_position.y - s.global_position.y) < 4.0:
			draw_circle(zp, 2.6 if z.kind != "brute" else 4.0, CityMap.ZOMBIE)
	if not roof:
		# Med kits and fuses (fuses also at the edge when further off)
		for it: Dictionary in run.pickups.items:
			var node := it["node"] as Node3D
			if not is_instance_valid(node):
				continue
			var p := Vector2(node.global_position.x, node.global_position.z)
			if it["kind"] == "medkit" or it["kind"] == "crate":
				var mp := centre + (p - me) * k
				if box.grow(-4).has_point(mp):
					if it["kind"] == "crate":
						CityMap.crate(self, mp, 5.0)
					else:
						CityMap.medkit(self, mp, 4.0)
			elif it["kind"] == "fuse":
				_edge_marker(p, me, k, centre, func(at: Vector2) -> void: CityMap.fuse(self, at, 6.0, false), CityMap.FUSE)
		for z in run.horde.active:
			if z.alive and z.has_fuse:
				var zp2 := Vector2(z.global_position.x, z.global_position.z)
				_edge_marker(zp2, me, k, centre, func(at: Vector2) -> void: CityMap.fuse(self, at, 6.0, true), CityMap.FUSE)
	CityMap.player_arrow(self, centre, s.facing, 8.0)
	draw_rect(box, Color(1, 1, 1, 0.25), false, 1.5)
	var hint := "TAP FOR MAP"
	var f := Ui.font(600)
	var w := f.get_string_size(hint, HORIZONTAL_ALIGNMENT_LEFT, -1, 13).x
	draw_string(f, Vector2(size.x * 0.5 - w * 0.5, size.y + 18), hint, HORIZONTAL_ALIGNMENT_LEFT, -1, 13, Color(1, 1, 1, 0.55))

## Draws a marker where [p] is on the map, or pinned to the edge with a pointer when it is off the map.
func _edge_marker(p: Vector2, me: Vector2, k: float, centre: Vector2, draw_it: Callable, col: Color) -> void:
	var at := centre + (p - me) * k
	var inner := Rect2(Vector2.ZERO, size).grow(-9)
	if inner.has_point(at):
		draw_it.call(at)
		return
	var d := at - centre
	if d.length() < 0.01:
		return
	var t := minf((inner.size.x * 0.5) / maxf(0.001, absf(d.x)), (inner.size.y * 0.5) / maxf(0.001, absf(d.y)))
	var edge := centre + d * t
	draw_it.call(edge)
	var dir := d.normalized()
	var n := Vector2(-dir.y, dir.x)
	var tip := edge + dir * 10.0
	draw_colored_polygon(PackedVector2Array([tip, edge + dir * 4.0 + n * 4.0, edge + dir * 4.0 - n * 4.0]), col)
