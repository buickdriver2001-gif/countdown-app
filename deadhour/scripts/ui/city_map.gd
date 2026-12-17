class_name CityMap
## The map pictures: the city's streets, pavements and buildings from above (and the tower's roof), drawn once per
## night from the city's own layout, plus the markers the minimap and the full map share.

## Pixels per metre in the city picture, and the empty margin round it (metres) so the minimap never runs off it.
const PX := 2.0
const PAD := 70.0
const ROOF_PX := 8.0

const STREET := Color(0.12, 0.125, 0.13)
const WALK := Color(0.25, 0.25, 0.24)
const OUTSIDE := Color(0.05, 0.05, 0.055)
const BUILDING := Color(0.45, 0.36, 0.3)
const BUILDING_EDGE := Color(0.08, 0.075, 0.075)
const TOWER := Color(0.24, 0.45, 0.36)
const BLOCKED := Color(0.85, 0.22, 0.15)
const FUSE := Color(1.0, 0.78, 0.2)
const MED := Color(0.95, 0.25, 0.2)
const ZOMBIE := Color(0.9, 0.2, 0.18)
const YOU := Color(0.95, 0.97, 1.0)
const GOAL := Color(0.35, 0.95, 0.5)

static func city_texture(city: City) -> ImageTexture:
	var side := int(ceil((City.SIZE + PAD * 2.0) * PX))
	var img := Image.create(side, side, false, Image.FORMAT_RGBA8)
	img.fill(OUTSIDE)
	img.fill_rect(_px(Rect2(0, 0, City.SIZE, City.SIZE)), STREET)
	for j in City.BLOCKS:
		for i in City.BLOCKS:
			var o := City.block_origin(Vector2i(i, j))
			img.fill_rect(_px(Rect2(o.x, o.y, City.BLOCK, City.BLOCK)), WALK)
	var tower := Rect2(city.tower_min, Vector2(City.TOWER, City.TOWER))
	for r in city.buildings:
		var inner := BUILDING
		if r.grow(0.5).encloses(tower) or tower.grow(0.5).encloses(r):
			inner = TOWER
		img.fill_rect(_px(r), BUILDING_EDGE)
		img.fill_rect(_px(r.grow(-0.8)), inner)
	for r in city.barricade_rects:
		img.fill_rect(_px(r), BLOCKED)
	return ImageTexture.create_from_image(img)

## The tower's roof: the floor, the parapet, the lift hut, air-conditioning units and the water tower.
static func roof_texture(city: City) -> ImageTexture:
	var side := int(City.TOWER * ROOF_PX)
	var img := Image.create(side, side, false, Image.FORMAT_RGBA8)
	img.fill(Color(0.33, 0.33, 0.35))
	for r in city.roof_rects:
		var local := Rect2((r.position - city.tower_min) * ROOF_PX, r.size * ROOF_PX)
		img.fill_rect(Rect2i(local), Color(0.12, 0.12, 0.13))
	return ImageTexture.create_from_image(img)

## World (x, z) to a pixel in the city picture.
static func to_px(x: float, z: float) -> Vector2:
	return Vector2((x + PAD) * PX, (z + PAD) * PX)

static func _px(r: Rect2) -> Rect2i:
	var a := to_px(r.position.x, r.position.y)
	return Rect2i(Vector2i(a), Vector2i(r.size * PX))

# ---- Markers ----

static func player_arrow(c: CanvasItem, at: Vector2, facing: Vector3, size: float) -> void:
	var f := Vector2(facing.x, facing.z).normalized()
	if f == Vector2.ZERO:
		f = Vector2(0, -1)
	var n := Vector2(-f.y, f.x)
	var pts := PackedVector2Array([at + f * size, at - f * size * 0.7 + n * size * 0.75, at - f * size * 0.35,
		at - f * size * 0.7 - n * size * 0.75])
	var edge := PackedVector2Array([pts[0], pts[1], pts[2], pts[3], pts[0]])
	c.draw_colored_polygon(pts, YOU)
	c.draw_polyline(edge, Color(0, 0, 0, 0.9), 1.5, true)

static func fuse(c: CanvasItem, at: Vector2, size: float, carried: bool) -> void:
	var pts := PackedVector2Array([at + Vector2(0, -size), at + Vector2(size, 0), at + Vector2(0, size), at + Vector2(-size, 0)])
	c.draw_colored_polygon(pts, FUSE)
	c.draw_polyline(PackedVector2Array([pts[0], pts[1], pts[2], pts[3], pts[0]]), Color(0, 0, 0, 0.9), 1.5, true)
	if carried:
		c.draw_arc(at, size * 1.6, 0, TAU, 20, ZOMBIE, 2.0, true)

static func medkit(c: CanvasItem, at: Vector2, size: float) -> void:
	c.draw_rect(Rect2(at - Vector2(size, size), Vector2(size, size) * 2.0), Color(0.95, 0.95, 0.92))
	c.draw_rect(Rect2(at - Vector2(size * 0.25, size * 0.8), Vector2(size * 0.5, size * 1.6)), MED)
	c.draw_rect(Rect2(at - Vector2(size * 0.8, size * 0.25), Vector2(size * 1.6, size * 0.5)), MED)

static func crate(c: CanvasItem, at: Vector2, size: float) -> void:
	c.draw_rect(Rect2(at - Vector2(size, size * 0.7), Vector2(size * 2.0, size * 1.4)), Color(0.3, 0.38, 0.2))
	c.draw_rect(Rect2(at - Vector2(size, size * 0.7), Vector2(size * 2.0, size * 1.4)), Color(0.85, 1.0, 0.4), false, 1.5)
	c.draw_rect(Rect2(at - Vector2(size, size * 0.12), Vector2(size * 2.0, size * 0.24)), Color(0.95, 0.8, 0.2))

static func goal(c: CanvasItem, at: Vector2, size: float, ready: bool) -> void:
	var col := GOAL if ready else Color(0.55, 0.7, 0.75)
	c.draw_circle(at, size, Color(0, 0, 0, 0.7))
	c.draw_arc(at, size, 0, TAU, 24, col, 2.5, true)
	c.draw_rect(Rect2(at + Vector2(-size * 0.5, -size * 0.45), Vector2(size, size * 0.22)), col)
	c.draw_rect(Rect2(at + Vector2(-size * 0.12, -size * 0.45), Vector2(size * 0.24, size * 0.95)), col)
