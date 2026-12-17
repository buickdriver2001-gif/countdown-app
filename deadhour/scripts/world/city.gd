class_name City
extends Node3D
## The city, made fresh every night: a grid of blocks with brick and steel buildings put together from the
## Downtown City kit, streets with lane markings, wrecked and abandoned cars, alleys with dumpsters, a crashed
## plane, the cordoned-off tower with its elevator, and the tower's roof where the last stand happens.
## Every solid thing goes into the walkable grid (Nav) that the zombies find their way around.

const BLOCKS := 6
const BLOCK := 32.0
const STREET := 12.0
const WALK := 3.0
const PITCH := BLOCK + STREET
const SIZE := BLOCKS * BLOCK + (BLOCKS + 1) * STREET
const FLOOR_H := 3.0
const CURB := 0.15
const TOWER_FLOORS := 9
const TOWER := 24.0
const C := "res://assets/city/"
const PR := "res://assets/props/"
const V := "res://assets/vehicles/"

## Building templates inside a block (x, z, width, depth), in the block's inner 26 m square.
const TEMPLATES := [
	[[0, 0, 12, 12], [18, 0, 8, 8], [0, 18, 8, 8], [14, 14, 12, 12]],
	[[0, 1, 12, 24], [18, 1, 8, 24]],
	[[1, 0, 24, 8], [0, 14, 12, 12], [18, 14, 8, 12]],
	[[3, 3, 20, 20]],
	[[0, 0, 8, 12], [12, 0, 12, 8], [0, 18, 12, 8], [16, 12, 8, 12]],
]
const CARS := ["NormalCar1", "NormalCar2", "SUV", "Taxi", "Cop", "SportsCar"]

var rng := RandomNumberGenerator.new()
var nav := Nav.new()
var roof_nav := Nav.new()
var batch: Batcher
var body: StaticBody3D

var lamps: Array[Vector3] = []
var fuse_spots: Array[Vector3] = []
var start_pos := Vector3.ZERO
var tower_block := Vector2i(BLOCKS - 1, 0)
var tower_min := Vector2.ZERO
var tower_door := Vector3.ZERO
var roof_y := 0.0
var roof_center := Vector3.ZERO
var helipad := Vector3.ZERO
var roof_arrival := Vector3.ZERO
## Where zombies climb onto the roof: [position just inside the parapet, outward direction].
var roof_edges: Array = []
var roof_barrels: Array[Vector3] = []
var street_barrels: Array[Vector3] = []
## Smoke from the wrecks (the effects layer adds the smoke).
var smoke_spots: Array[Vector3] = []
## For the map: every building's footprint on the street (x, z), the pile-ups blocking streets, things on the roof.
var buildings: Array[Rect2] = []
var barricade_rects: Array[Rect2] = []
var roof_rects: Array[Rect2] = []
## Burnt-out tops of buildings (where smoke rises and fire glows), burning wrecks.
var ruins: Array[Vector3] = []
var fire_spots: Array[Vector3] = []
## The glowing fire inside ruined buildings (brighter at night).
var glow_mat: ShaderMaterial
var _rubble_brick: Array[Transform3D] = []
var _rubble_stone: Array[Transform3D] = []
var gate_lights: Array[Vector3] = []

var _walls2 := {}
var _walls4 := {}
var _barricade_candidates: Array = []
var _sidewalk_mat: StandardMaterial3D
## The street and pavement surfaces (they turn wet and shiny when the rain comes).
var asphalt_mat: StandardMaterial3D
var sidewalk_mat: StandardMaterial3D

func build(seed_value: int) -> void:
	rng.seed = seed_value
	batch = Batcher.new()
	batch.name = "Batch"
	add_child(batch)
	body = StaticBody3D.new()
	body.name = "Solid"
	body.collision_layer = 1
	body.collision_mask = 0
	add_child(body)
	nav.setup(Vector2.ZERO, Vector2(SIZE, SIZE), 0.0)
	_sort_wall_pieces()
	_ground()
	_bounds()
	var specials := _choose_specials()
	for j in range(-1, BLOCKS + 1):
		for i in range(-1, BLOCKS + 1):
			var b := Vector2i(i, j)
			_slab(b)
			if i < 0 or j < 0 or i >= BLOCKS or j >= BLOCKS:
				_outer_block(b)
			elif b == tower_block:
				_tower_block(b)
			elif specials.get(b, "") == "crash":
				_crash_block(b)
			elif specials.get(b, "") == "plaza":
				_plaza_block(b)
			else:
				_building_block(b)
	_streets()
	start_pos = Vector3(STREET * 0.5, 0.0, BLOCKS * PITCH + STREET * 0.5)
	_barricades()
	_roof()
	batch.build()
	_build_rubble()

# ---- Layout helpers ----

static func block_origin(b: Vector2i) -> Vector2:
	return Vector2(STREET + b.x * PITCH, STREET + b.y * PITCH)

## Ground height: sidewalks and blocks stand a curb above the street.
func height_at(x: float, z: float) -> float:
	var ux := x - STREET
	var uz := z - STREET
	var i := floori(ux / PITCH)
	var j := floori(uz / PITCH)
	var fx := ux - i * PITCH
	var fz := uz - j * PITCH
	return CURB if fx >= 0.0 and fx < BLOCK and fz >= 0.0 and fz < BLOCK else 0.0

func _choose_specials() -> Dictionary:
	var out := {}
	var pool: Array[Vector2i] = []
	for j in BLOCKS:
		for i in BLOCKS:
			var b := Vector2i(i, j)
			# (not the tower, not where the survivor starts)
			if b == tower_block or (i == 0 and j == BLOCKS - 1):
				continue
			pool.append(b)
	for k in pool.size():
		var r := rng.randi_range(k, pool.size() - 1)
		var t := pool[k]
		pool[k] = pool[r]
		pool[r] = t
	out[pool[0]] = "crash"
	out[pool[1]] = "plaza"
	out[pool[2]] = "plaza"
	return out

func _put(path: String, pos: Vector3, yaw := 0.0, shadow := true) -> void:
	batch.add(path, Transform3D(Basis(Vector3.UP, yaw), pos), shadow)

## A model at [size] metres along [axis], standing at [pos] turned by [yaw].
func _prop(path: String, pos: Vector3, yaw: float, size: float, axis := "long", shadow := true) -> void:
	batch.add(path, Transform3D(Basis(Vector3.UP, yaw), pos) * MeshKit.fit(path, size, axis), shadow)

## Something solid: a box collider and blocked cells on the walkable grid.
func _solid(center: Vector3, half: Vector3, yaw := 0.0, on_nav := true) -> void:
	var shape := BoxShape3D.new()
	shape.size = half * 2.0
	var col := CollisionShape3D.new()
	col.shape = shape
	col.transform = Transform3D(Basis(Vector3.UP, yaw), center + Vector3(0, half.y, 0))
	body.add_child(col)
	if on_nav:
		nav.block_box(center, Vector2(half.x, half.z), yaw)

func _sort_wall_pieces() -> void:
	for piece: String in ["Brick_Plain_3", "Brick_Window_Square_Single", "Brick_RedWhite_DoubleWindow", "Brick_Inset_Window",
			"Brick_Inset_Window_Curved", "Brick_Window_CurvedDouble", "Brick_BottomTrim", "Metal_Plain_3", "Metal_Window",
			"Metal_FullWindow", "Metal_FirstFloor_Wall", "Metal_FirstFloor_Window", "Trim_FirstFloor_Window_001",
			"Trim_FirstFloor_Wall", "Trim_Plain_3", "Trim_Window"]:
		var path := C + piece + ".gltf"
		var wdt := roundi(MeshKit.aabb(path).size.x)
		if wdt == 2:
			_walls2[piece] = path
		elif wdt == 4:
			_walls4[piece] = path

# ---- Ground ----

func _ground() -> void:
	var asphalt := StandardMaterial3D.new()
	asphalt.albedo_texture = load(C + "T_Concrete_Asphalt_BaseColor.png")
	asphalt.albedo_color = Color(0.62, 0.62, 0.64)
	asphalt.roughness = 0.95
	asphalt.uv1_scale = Vector3((SIZE + 160.0) / 6.0, (SIZE + 160.0) / 6.0, 1.0)
	var plane := PlaneMesh.new()
	plane.size = Vector2(SIZE + 160.0, SIZE + 160.0)
	var mi := MeshInstance3D.new()
	mi.mesh = plane
	mi.material_override = asphalt
	asphalt_mat = asphalt
	mi.position = Vector3(SIZE * 0.5, 0.0, SIZE * 0.5)
	mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(mi)
	_sidewalk_mat = StandardMaterial3D.new()
	_sidewalk_mat.albedo_texture = load(C + "T_Concrete_BaseColor.png")
	_sidewalk_mat.albedo_color = Color(0.78, 0.77, 0.75)
	_sidewalk_mat.roughness = 0.95
	_sidewalk_mat.uv1_triplanar = true
	_sidewalk_mat.uv1_scale = Vector3(0.33, 0.33, 0.33)
	sidewalk_mat = _sidewalk_mat

func _slab(b: Vector2i) -> void:
	var o := block_origin(b)
	var box := BoxMesh.new()
	box.size = Vector3(BLOCK, CURB, BLOCK)
	var mi := MeshInstance3D.new()
	mi.mesh = box
	mi.material_override = _sidewalk_mat
	mi.position = Vector3(o.x + BLOCK * 0.5, CURB * 0.5, o.y + BLOCK * 0.5)
	mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(mi)

func _bounds() -> void:
	var t := 1.0
	var h := 4.0
	_solid(Vector3(SIZE * 0.5, 0, -t), Vector3(SIZE * 0.5 + 2, h, t), 0.0, false)
	_solid(Vector3(SIZE * 0.5, 0, SIZE + t), Vector3(SIZE * 0.5 + 2, h, t), 0.0, false)
	_solid(Vector3(-t, 0, SIZE * 0.5), Vector3(t, h, SIZE * 0.5 + 2), 0.0, false)
	_solid(Vector3(SIZE + t, 0, SIZE * 0.5), Vector3(t, h, SIZE * 0.5 + 2), 0.0, false)

# ---- Buildings ----

## A building from the kit's pieces: brick or steel walls with windows (shop fronts on the ground floor), corner
## columns, a cornice and a flat roof with air-conditioning units. [door_side] puts a door on that side (0 south,
## 1 north, 2 east, 3 west; -1 none). Returns the roof height.
func building(x0: float, z0: float, w: float, d: float, floors: int, metal: bool, door_side := -1, roof_props := true,
		base := CURB, solid := true, ruin_ok := false) -> float:
	var top := base + floors * FLOOR_H
	# Some buildings are burnt out: part of the top floor and roof fallen in, rubble spilled on the pavement
	var ruin_side := -1
	var ruin_from := 0.0
	var ruin_len := 0.0
	if ruin_ok and floors >= 2 and w >= 8.0 and d >= 8.0 and rng.randf() < 0.26:
		var street_sides: Array[int] = []
		for sd in 4:
			if _faces_street(x0, z0, w, d, sd):
				street_sides.append(sd)
		ruin_side = street_sides[rng.randi_range(0, street_sides.size() - 1)] if not street_sides.is_empty() else rng.randi_range(0, 3)
		var side_len := w if ruin_side < 2 else d
		ruin_len = 4.0 if side_len < 12.0 or rng.randf() < 0.5 else 8.0
		ruin_from = floorf(rng.randf_range(0.0, side_len - ruin_len) / 4.0) * 4.0
	var upper2: Array = (["Metal_Plain_3", "Metal_FullWindow"] if metal else ["Brick_Plain_3", "Brick_Window_Square_Single", "Brick_Window_Square_Single"])
	var upper4: Array = (["Metal_Window"] if metal else ["Brick_RedWhite_DoubleWindow", "Brick_Inset_Window", "Brick_Inset_Window_Curved", "Brick_Window_CurvedDouble"])
	var ground2: Array = (["Metal_FirstFloor_Window", "Metal_FirstFloor_Wall", "Metal_FirstFloor_Window"] if metal else ["Trim_FirstFloor_Window_001", "Trim_FirstFloor_Window_001", "Trim_FirstFloor_Wall"])
	var look := rng.randi_range(0, 1000)
	for side in 4:
		var length := w if side < 2 else d
		for f in floors:
			var y := base + f * FLOOR_H
			var a := 0.0
			var n := 0
			while a < length - 0.01:
				var left := length - a
				var path := ""
				var pw := 2.0
				if f == 0:
					if door_side == side and absf(a + 1.0 - length * 0.5) < 1.01:
						path = C + "DoorFrame_Metal_Single.gltf"
					else:
						path = _pick2(ground2, look + n)
				elif left >= 4.0 and (n + look) % 3 != 1:
					path = _pick4(upper4, look + f)
					pw = 4.0
				else:
					path = _pick2(upper2, look + n + f)
				if path == "":
					break
				if side == ruin_side and f == floors - 1 and a < ruin_from + ruin_len - 0.01 and a + pw > ruin_from + 0.01:
					# (blown out)
					a += pw
					n += 1
					continue
				_wall(path, x0, z0, w, d, side, a + pw * 0.5, y)
				if path.ends_with("DoorFrame_Metal_Single.gltf"):
					# (the door's hinge is its origin: shift it into the middle of the frame, just behind the face)
					_wall(C + "Door_1.gltf", x0, z0, w, d, side, a + pw * 0.5, y, Vector3(0.5, 0.0, -0.1))
				a += pw
				n += 1
		# cornice along the top
		var a2 := 0.0
		while a2 < length - 0.01:
			if not (side == ruin_side and a2 < ruin_from + ruin_len - 0.01 and a2 + 2.0 > ruin_from + 0.01):
				_wall(C + ("Cornice_Metal_Center.gltf" if metal else "Cornice_Brick_Center.gltf"), x0, z0, w, d, side, a2 + 1.0, top)
			a2 += 2.0
	# corner columns
	var corners := [[x0 + w, z0 + d, 0.0], [x0 + w, z0, PI * 0.5], [x0, z0, PI], [x0, z0 + d, -PI * 0.5]]
	for c: Array in corners:
		for f in floors:
			var piece := "Brick_CornerColumn_Center.gltf"
			if f == 0:
				piece = "Brick_CornerColumn_Bottom.gltf"
			elif f == floors - 1:
				piece = "Brick_CornerColumn_Top.gltf"
			_put(C + piece, Vector3(c[0], base + f * FLOOR_H, c[1]), c[2])
	# roof
	var rb := MeshKit.aabb(C + "Roof_4x4.gltf")
	var tiles_x := int(w / 4.0)
	var tiles_z := int(d / 4.0)
	var hole := Rect2()
	if ruin_side >= 0:
		hole = _side_rect(x0, z0, w, d, ruin_side, ruin_from, ruin_len, minf(8.0, (d if ruin_side < 2 else w) - 4.0))
		_ruin(x0, z0, w, d, ruin_side, ruin_from, ruin_len, hole, base, floors)
	for tz in tiles_z:
		for tx in tiles_x:
			if hole.has_area() and hole.has_point(Vector2(x0 + tx * 4.0 + 2.0, z0 + tz * 4.0 + 2.0)):
				continue
			_put(C + "Roof_4x4.gltf", Vector3(x0 + tx * 4.0 + 2.0 - rb.get_center().x, top + 0.02 - rb.position.y, z0 + tz * 4.0 + 2.0 - rb.get_center().z), 0.0, false)
	if roof_props and ruin_side < 0:
		var units := rng.randi_range(1, 3)
		for u in units:
			var p := Vector3(x0 + rng.randf_range(2.0, w - 2.0), top, z0 + rng.randf_range(2.0, d - 2.0))
			_prop(C + "Prop_ACUnit.gltf", p, rng.randf() * TAU, 2.0, "long", false)
		if w * d >= 144.0 and rng.randf() < 0.45:
			_prop(PR + "watertower.gltf", Vector3(x0 + w * 0.7, top, z0 + d * 0.3), 0.0, 3.2, "long", true)
	if solid and base == CURB:
		buildings.append(Rect2(x0, z0, w, d))
	if solid:
		# (exactly as tall as the roof, so the tower's roof can be walked on)
		_solid(Vector3(x0 + w * 0.5, 0.0, z0 + d * 0.5), Vector3(w * 0.5 + 0.2, top * 0.5, d * 0.5 + 0.2))
	return top

## True if [side] of this building looks onto a street (its face near the edge of its block).
func _faces_street(x0: float, z0: float, w: float, d: float, side: int) -> bool:
	var cx := x0 + w * 0.5
	var cz := z0 + d * 0.5
	var b := Vector2i(floori((cx - STREET) / PITCH), floori((cz - STREET) / PITCH))
	var o := block_origin(b)
	match side:
		0: return z0 + d > o.y + BLOCK - WALK - 1.6
		1: return z0 < o.y + WALK + 1.6
		2: return x0 + w > o.x + BLOCK - WALK - 1.6
		_: return x0 < o.x + WALK + 1.6

## The strip of a building [depth] deep behind [side], from [a_from] for [a_len] metres along it.
func _side_rect(x0: float, z0: float, w: float, d: float, side: int, a_from: float, a_len: float, depth: float) -> Rect2:
	match side:
		0: return Rect2(x0 + a_from, z0 + d - depth, a_len, depth)
		1: return Rect2(x0 + w - a_from - a_len, z0, a_len, depth)
		2: return Rect2(x0 + w - depth, z0 + d - a_from - a_len, depth, a_len)
		_: return Rect2(x0, z0 + a_from, depth, a_len)

## The inside of a burnt-out top floor: a charred floor heaped with rubble, fire glowing, and rubble spilled on
## the pavement below the gap.
func _ruin(x0: float, z0: float, w: float, d: float, side: int, a_from: float, a_len: float, hole: Rect2, base: float,
		floors: int) -> void:
	var floor_y := base + (floors - 1) * FLOOR_H + 0.05
	var charred := MeshInstance3D.new()
	var pm := PlaneMesh.new()
	pm.size = hole.size
	charred.mesh = pm
	var m := StandardMaterial3D.new()
	m.albedo_color = Color(0.09, 0.08, 0.075)
	m.roughness = 0.95
	charred.material_override = m
	charred.position = Vector3(hole.get_center().x, floor_y, hole.get_center().y)
	charred.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(charred)
	if glow_mat == null:
		glow_mat = ShaderMaterial.new()
		glow_mat.shader = preload("res://shaders/glow.gdshader")
	var glow := MeshInstance3D.new()
	var gm := PlaneMesh.new()
	gm.size = hole.size * 0.9
	glow.mesh = gm
	glow.material_override = glow_mat
	glow.position = charred.position + Vector3(0, 0.12, 0)
	glow.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(glow)
	_heap(Vector3(hole.get_center().x, floor_y, hole.get_center().y), hole.size * 0.42, 26, 1.2)
	var top_centre := Vector3(hole.get_center().x, floor_y + 0.5, hole.get_center().y)
	ruins.append(top_centre)
	smoke_spots.append(top_centre + Vector3(0, 2.5, 0))
	if rng.randf() < 0.45:
		fire_spots.append(top_centre)
	# Rubble on the pavement under the gap (only where it falls on a street side, never closing an alley)
	if _faces_street(x0, z0, w, d, side):
		var out := Vector3.ZERO
		var along := Vector3.ZERO
		var face := _side_rect(x0, z0, w, d, side, a_from, a_len, 0.0).get_center()
		match side:
			0: out = Vector3(0, 0, 1); along = Vector3(1, 0, 0)
			1: out = Vector3(0, 0, -1); along = Vector3(1, 0, 0)
			2: out = Vector3(1, 0, 0); along = Vector3(0, 0, 1)
			_: out = Vector3(-1, 0, 0); along = Vector3(0, 0, 1)
		var c := Vector3(face.x, CURB, face.y) + out * 1.1
		_heap(c, Vector2(a_len * 0.5, 1.1) if along.x != 0.0 else Vector2(1.1, a_len * 0.5), 34, 0.9)
		_solid(c, Vector3(absf(along.x) * a_len * 0.45 + absf(out.x) * 0.9, 0.45, absf(along.z) * a_len * 0.45 + absf(out.z) * 0.9))

## A heap of broken brick and concrete round [c], spread over [half] (x, z).
func _heap(c: Vector3, half: Vector2, count: int, scale_k: float) -> void:
	for k in count:
		var u := Vector2(rng.randf_range(-1, 1), rng.randf_range(-1, 1))
		var fall := 1.0 - u.length() * 0.6
		var p := c + Vector3(u.x * half.x, 0, u.y * half.y)
		var s := Vector3(rng.randf_range(0.25, 0.75), rng.randf_range(0.15, 0.4), rng.randf_range(0.2, 0.6)) * scale_k * (0.6 + 0.6 * fall)
		var basis := Basis.from_euler(Vector3(rng.randf_range(-0.5, 0.5), rng.randf() * TAU, rng.randf_range(-0.5, 0.5))) * Basis.from_scale(s)
		var xf := Transform3D(basis, p + Vector3(0, s.y * 0.35 + rng.randf() * 0.25 * fall, 0))
		if rng.randf() < 0.55:
			_rubble_brick.append(xf)
		else:
			_rubble_stone.append(xf)

func _build_rubble() -> void:
	for set_i in 2:
		var list := _rubble_brick if set_i == 0 else _rubble_stone
		if list.is_empty():
			continue
		var mm := MultiMesh.new()
		mm.transform_format = MultiMesh.TRANSFORM_3D
		mm.mesh = BoxMesh.new()
		mm.instance_count = list.size()
		for i in list.size():
			mm.set_instance_transform(i, list[i])
		var mi := MultiMeshInstance3D.new()
		mi.multimesh = mm
		var mat := StandardMaterial3D.new()
		mat.albedo_texture = load(C + ("T_RedBrick_BaseColor.png" if set_i == 0 else "T_Concrete_BaseColor.png"))
		mat.uv1_triplanar = true
		mat.uv1_scale = Vector3(0.7, 0.7, 0.7)
		mat.albedo_color = Color(0.7, 0.62, 0.58) if set_i == 0 else Color(0.62, 0.62, 0.6)
		mat.roughness = 0.95
		mi.material_override = mat
		add_child(mi)

func _pick2(list: Array, k: int) -> String:
	for t in list.size():
		var piece: String = list[(k + t) % list.size()]
		if _walls2.has(piece):
			return _walls2[piece]
	return ""

func _pick4(list: Array, k: int) -> String:
	for t in list.size():
		var piece: String = list[(k + t) % list.size()]
		if _walls4.has(piece):
			return _walls4[piece]
	return _pick2(["Brick_Plain_3"], 0)

## A wall piece on [side] of the building, [a] metres along it (its middle), at height [y], facing out. The kit's
## wall pieces are centred on x with their face at z = 0 and their thickness behind it. [local] nudges the piece in
## its own space.
func _wall(path: String, x0: float, z0: float, w: float, d: float, side: int, a: float, y: float, local := Vector3.ZERO) -> void:
	var pos := Vector3.ZERO
	var yaw := 0.0
	match side:
		0:
			pos = Vector3(x0 + a, y, z0 + d)
		1:
			pos = Vector3(x0 + w - a, y, z0)
			yaw = PI
		2:
			pos = Vector3(x0 + w, y, z0 + d - a)
			yaw = PI * 0.5
		_:
			pos = Vector3(x0, y, z0 + a)
			yaw = -PI * 0.5
	_put(path, pos + Basis(Vector3.UP, yaw) * local, yaw)

func _building_block(b: Vector2i) -> void:
	var o := block_origin(b) + Vector2(WALK, WALK)
	var template: Array = TEMPLATES[rng.randi_range(0, TEMPLATES.size() - 1)]
	var flip_x := rng.randf() < 0.5
	var flip_z := rng.randf() < 0.5
	var rects: Array = []
	for r: Array in template:
		var x: float = r[0]
		var z: float = r[1]
		var rw: float = r[2]
		var rd: float = r[3]
		if flip_x:
			x = 26.0 - x - rw
		if flip_z:
			z = 26.0 - z - rd
		rects.append(Rect2(o.x + x, o.y + z, rw, rd))
	var metal_bias := rng.randf()
	for r: Rect2 in rects:
		var floors := rng.randi_range(2, 4)
		var metal := rng.randf() < metal_bias * 0.6
		# (a door on the side facing the nearest street)
		var door := 0 if r.end.y > o.y + 20.0 else (1 if r.position.y < o.y + 6.0 else -1)
		building(r.position.x, r.position.y, r.size.x, r.size.y, floors, metal, door, true, CURB, true, true)
	_alley_props(b, rects)

## Dumpsters, bins and crates in the alleys; sometimes a pile that hides a fuse.
func _alley_props(b: Vector2i, rects: Array) -> void:
	var o := block_origin(b)
	var tries := 0
	var placed := 0
	var pile_done := false
	while placed < 5 and tries < 40:
		tries += 1
		var p := Vector3(o.x + rng.randf_range(WALK + 1.0, BLOCK - WALK - 1.0), CURB, o.y + rng.randf_range(WALK + 1.0, BLOCK - WALK - 1.0))
		var ok := true
		for r: Rect2 in rects:
			if r.grow(1.6).has_point(Vector2(p.x, p.z)):
				ok = false
				break
		if not ok:
			continue
		# (against the nearest wall, so the alley stays open)
		var yaw := rng.randf_range(-0.3, 0.3) + (PI * 0.5 if rng.randf() < 0.5 else 0.0)
		match placed % 3:
			0:
				_prop(PR + "dumpster.gltf", p, yaw, 2.2)
				_solid(p, Vector3(1.15, 0.7, 0.75), yaw)
				if not pile_done and rng.randf() < 0.55:
					pile_done = true
					_debris_pile(p + Basis(Vector3.UP, yaw) * Vector3(0, 0, 1.9))
			1:
				_prop(PR + "trash_A.gltf", p, yaw, 0.8, "long", false)
				_prop(PR + "trash_B.gltf", p + Vector3(0.7, 0, 0.3), yaw + 1.0, 0.8, "long", false)
			_:
				_prop(PR + "box_A.gltf", p, yaw, 0.9)
				_prop(PR + "box_B.gltf", p + Vector3(0.0, 0.0, 1.0), yaw + 0.4, 0.8)
				_solid(p + Vector3(0, 0, 0.5), Vector3(0.5, 0.5, 1.0), 0.0)
		placed += 1

## A heap of crates and bags around a spot where a fuse may lie.
func _debris_pile(p: Vector3) -> void:
	for k in 4:
		var q := p + Vector3(rng.randf_range(-1.3, 1.3), 0, rng.randf_range(-1.3, 1.3))
		var pick := rng.randi_range(0, 2)
		var path: String = [PR + "box_A.gltf", PR + "box_B.gltf", PR + "trash_A.gltf"][pick]
		_prop(path, Vector3(q.x, p.y, q.z), rng.randf() * TAU, rng.randf_range(0.6, 1.0), "long", false)
	fuse_spots.append(Vector3(p.x, p.y, p.z))

func _outer_block(b: Vector2i) -> void:
	var o := block_origin(b) + Vector2(WALK, WALK)
	building(o.x + 1.0, o.y + 1.0, 24.0, 24.0, rng.randi_range(3, 5), rng.randf() < 0.4, -1, rng.randf() < 0.6, CURB, true, true)

func _crash_block(b: Vector2i) -> void:
	var o := block_origin(b)
	var c := Vector3(o.x + BLOCK * 0.5, CURB, o.y + BLOCK * 0.5)
	var yaw := rng.randf() * TAU
	var plane := V + "SmallPlane.fbx"
	var fit := MeshKit.fit(plane, 13.0)
	# (nose down and tilted: it came down hard)
	var tilt := Basis(Vector3.UP, yaw) * Basis(Vector3.RIGHT, 0.16) * Basis(Vector3.FORWARD, 0.22)
	batch.add(plane, Transform3D(tilt, c + Vector3(0, -0.4, 0)) * fit)
	_solid(c, Vector3(5.0, 1.6, 2.2), yaw)
	_solid(c, Vector3(1.4, 1.6, 6.0), yaw)
	smoke_spots.append(c + Vector3(0, 1.5, 0))
	for k in 6:
		var q := c + Basis(Vector3.UP, rng.randf() * TAU) * Vector3(rng.randf_range(6.0, 9.0), 0, 0)
		_prop(PR + "box_B.gltf", q, rng.randf() * TAU, rng.randf_range(0.6, 1.0), "long", false)
	fuse_spots.append(c + Basis(Vector3.UP, yaw) * Vector3(0, 0, 3.8))
	fuse_spots.append(c + Basis(Vector3.UP, yaw + 2.0) * Vector3(0, 0, 8.0))
	for k in 3:
		_alley_lamp(c + Basis(Vector3.UP, k * 2.1) * Vector3(12.0, 0, 0))

func _plaza_block(b: Vector2i) -> void:
	var o := block_origin(b)
	var c := Vector3(o.x + BLOCK * 0.5, CURB, o.y + BLOCK * 0.5)
	# A small building on one corner, the rest an open lot of wrecks
	building(o.x + WALK, o.y + WALK, 8.0, 8.0, rng.randi_range(1, 2), true, 0)
	for k in 5:
		var p := c + Vector3(rng.randf_range(-9.0, 10.0), 0, rng.randf_range(-9.0, 10.0))
		if p.x < o.x + WALK + 10.0 and p.z < o.y + WALK + 10.0:
			continue
		_car(p, rng.randf() * TAU, true)
	var bus_yaw := rng.randf() * TAU
	var bus_p := c + Vector3(rng.randf_range(2.0, 6.0), 0, rng.randf_range(2.0, 6.0))
	var bus := V + ("Bus.fbx" if rng.randf() < 0.5 else "Ambulance.fbx")
	var bus_len := 11.0 if bus.ends_with("Bus.fbx") else 6.0
	_prop(bus, bus_p, bus_yaw - _long_axis_yaw(bus), bus_len)
	_solid(bus_p, Vector3(bus_len * 0.5, 1.6, 1.4), bus_yaw)
	fuse_spots.append(bus_p + Basis(Vector3.UP, bus_yaw) * Vector3(0, 0, 2.6))
	_debris_pile(c + Vector3(-6.0, 0, 8.0))
	street_barrels.append(c + Vector3(4.0, 0, -6.0))
	street_barrels.append(c + Vector3(-3.0, 0, 3.0))

## The yaw that lines a model's long side up with local X (models are not all made facing the same way).
func _long_axis_yaw(path: String) -> float:
	var b := MeshKit.aabb(path)
	return 0.0 if b.size.x >= b.size.z else PI * 0.5

## A car (or a wreck, turned at an angle), solid.
func _car(p: Vector3, yaw: float, wreck := false) -> void:
	var path: String = V + CARS[rng.randi_range(0, CARS.size() - 1)] + ".fbx"
	_prop(path, p, yaw - _long_axis_yaw(path), 4.6)
	_solid(p, Vector3(2.3, 0.8, 1.0), yaw)
	if wreck:
		var r := rng.randf()
		if r < 0.38:
			fire_spots.append(p + Vector3(0, 0.4, 0))
			smoke_spots.append(p + Vector3(0, 1.6, 0))
		elif r < 0.6:
			smoke_spots.append(p + Vector3(0, 1.0, 0))

func _alley_lamp(p: Vector3) -> void:
	var a := rng.randf() * TAU
	_lamp(p, Vector3(cos(a), 0.0, sin(a)))

## A street light at [p] with its arm reaching out along [dir] (the model's arm points along its -x).
func _lamp(p: Vector3, dir: Vector3) -> void:
	_prop(PR + "streetlight.gltf", p, atan2(dir.z, -dir.x), 6.0, "y")
	lamps.append(p + dir * 1.3 + Vector3(0, 5.6, 0))

# ---- The tower ----

func _tower_block(b: Vector2i) -> void:
	var o := block_origin(b)
	tower_min = Vector2(o.x + WALK + 1.0, o.y + WALK + 1.0)
	roof_y = building(tower_min.x, tower_min.y, TOWER, TOWER, TOWER_FLOORS, false, 0, false)
	tower_door = Vector3(tower_min.x + TOWER * 0.5, CURB, tower_min.y + TOWER + 1.6)
	roof_center = Vector3(tower_min.x + TOWER * 0.5, roof_y, tower_min.y + TOWER * 0.5)
	# The police cordon around the block, open at the gate in front of the door
	var gate_half := 4.0
	var x0 := o.x + 0.8
	var x1 := o.x + BLOCK - 0.8
	var z0 := o.y + 0.8
	var z1 := o.y + BLOCK - 0.8
	var gx := tower_door.x
	_cordon(Vector3(x0, CURB, z0), Vector3(x1, CURB, z0))
	_cordon(Vector3(x0, CURB, z0), Vector3(x0, CURB, z1))
	_cordon(Vector3(x1, CURB, z0), Vector3(x1, CURB, z1))
	_cordon(Vector3(x0, CURB, z1), Vector3(gx - gate_half, CURB, z1))
	_cordon(Vector3(gx + gate_half, CURB, z1), Vector3(x1, CURB, z1))
	# Police cars at the gate, lights flashing
	for s: float in [-1.0, 1.0]:
		var p := Vector3(gx + s * (gate_half + 3.0), 0.0, z1 + 3.2)
		var cop := V + "Cop.fbx"
		var cy := PI * 0.5 + s * 0.35
		_prop(cop, p, cy - _long_axis_yaw(cop), 4.6)
		_solid(p, Vector3(2.3, 0.8, 1.0), cy)
		gate_lights.append(p + Vector3(0, 1.8, 0))
	_alley_lamp(Vector3(gx - 7.0, CURB, z1 - 2.0))
	_alley_lamp(Vector3(gx + 7.0, CURB, z1 - 2.0))

## A line of cones and bollards (solid) from [a] to [b].
func _cordon(a: Vector3, b: Vector3) -> void:
	var length := a.distance_to(b)
	if length < 0.5:
		return
	var dir := (b - a) / length
	var yaw := atan2(-dir.z, dir.x)
	var n := int(length / 1.5)
	for k in n + 1:
		var p := a + dir * (k * length / maxf(1.0, n))
		if k % 2 == 0:
			_prop(V + "TrafficCone.fbx", p, rng.randf() * TAU, 0.75, "y", false)
		else:
			_prop(C + "Prop_Bollard.gltf", p, 0.0, 1.0, "y", false)
	_solid((a + b) * 0.5, Vector3(length * 0.5, 0.6, 0.3), yaw)

# ---- Streets ----

func _streets() -> void:
	var line := C + "Decal_DoubleYellow_Straight.gltf"
	var dash := C + "Decal_BrokenLine_Straight.gltf"
	var cross := C + "Decal_Crosswalk_Wide.gltf"
	var ly := 0.02 - MeshKit.aabb(line).position.y
	var dy := 0.02 - MeshKit.aabb(dash).position.y
	var cy := 0.015 - MeshKit.aabb(cross).position.y
	var cross_scale := STREET / maxf(0.1, MeshKit.aabb(cross).size.z)
	for r in BLOCKS + 1:
		for c in BLOCKS:
			# horizontal street r, between intersections c and c+1
			var z := r * PITCH + STREET * 0.5
			var x_a := c * PITCH + STREET
			_street_segment(Vector3(x_a, 0, z), Vector3(x_a + BLOCK, 0, z), line, dash, ly, dy)
			_barricade_candidates.append([Vector3(x_a + BLOCK * 0.5, 0, z), 0.0])
			# vertical street r (as a column), between intersections c and c+1
			var x := r * PITCH + STREET * 0.5
			var z_a := c * PITCH + STREET
			_street_segment(Vector3(x, 0, z_a), Vector3(x, 0, z_a + BLOCK), line, dash, ly, dy)
			_barricade_candidates.append([Vector3(x, 0, z_a + BLOCK * 0.5), PI * 0.5])
	# crosswalks where streets meet blocks
	for r in BLOCKS + 1:
		for c in BLOCKS + 1:
			var ix := c * PITCH + STREET * 0.5
			var iz := r * PITCH + STREET * 0.5
			var sc := Basis.from_scale(Vector3(1.0, 1.0, cross_scale))
			if c < BLOCKS:
				batch.add(cross, Transform3D(Basis(), Vector3(ix + STREET * 0.5 + 2.6, cy, iz)) * Transform3D(sc, Vector3.ZERO), false)
			if r < BLOCKS:
				batch.add(cross, Transform3D(Basis(Vector3.UP, PI * 0.5), Vector3(ix, cy, iz + STREET * 0.5 + 2.6)) * Transform3D(sc, Vector3.ZERO), false)
			if rng.randf() < 0.3:
				_prop(PR + "trafficlight_A.gltf", Vector3(ix - STREET * 0.5 - 1.0, CURB, iz - STREET * 0.5 - 1.0), PI * 0.25, 5.0, "y")
	# lamps, hydrants and bins along the blocks
	for j in BLOCKS:
		for i in BLOCKS:
			var o := block_origin(Vector2i(i, j))
			for side in 4:
				# (the tower's block has the police cordon round it instead)
				if Vector2i(i, j) == tower_block:
					break
				for k in 2:
					var a := 8.0 + k * 16.0
					match side:
						0: _lamp(Vector3(o.x + a, CURB, o.y + 0.9), Vector3(0, 0, -1))
						1: _lamp(Vector3(o.x + a, CURB, o.y + BLOCK - 0.9), Vector3(0, 0, 1))
						2: _lamp(Vector3(o.x + 0.9, CURB, o.y + a), Vector3(-1, 0, 0))
						_: _lamp(Vector3(o.x + BLOCK - 0.9, CURB, o.y + a), Vector3(1, 0, 0))
				if rng.randf() < 0.5:
					var q := Vector3(o.x + rng.randf_range(4.0, 28.0), CURB, o.y + 1.2) if side == 0 else Vector3(o.x + 1.2, CURB, o.y + rng.randf_range(4.0, 28.0))
					_prop(PR + "firehydrant.gltf" if rng.randf() < 0.5 else PR + "trash_B.gltf", q, rng.randf() * TAU, 0.8, "y", false)

## Lane markings and the odd abandoned car along one street segment.
func _street_segment(a: Vector3, b: Vector3, line: String, dash: String, ly: float, dy: float) -> void:
	var dir := (b - a).normalized()
	var yaw := atan2(-dir.z, dir.x)
	var side := Vector3(-dir.z, 0, dir.x)
	# (clear of the crosswalks at each end)
	var n := int((a.distance_to(b) - 10.0) / 6.0)
	var start := (a.distance_to(b) - n * 6.0) * 0.5
	for k in n:
		var p := a + dir * (start + 3.0 + k * 6.0)
		_put(line, Vector3(p.x, ly, p.z), yaw, false)
		_put(dash, Vector3(p.x, dy, p.z) + side * 3.0, yaw, false)
		_put(dash, Vector3(p.x, dy, p.z) - side * 3.0, yaw, false)
	if rng.randf() < 0.55:
		var t := rng.randf_range(0.2, 0.8)
		var lane := (4.4 if rng.randf() < 0.5 else -4.4)
		var p2 := a.lerp(b, t) + side * lane
		var wreck := rng.randf() < 0.4
		_car(Vector3(p2.x, 0, p2.z), yaw + (rng.randf_range(-0.6, 0.6) if wreck else rng.randf_range(-0.06, 0.06)), wreck)
		if wreck and rng.randf() < 0.5:
			fuse_spots.append(Vector3(p2.x, 0, p2.z) + side * (-2.4 * signf(lane)))
	if rng.randf() < 0.25:
		var m := a.lerp(b, rng.randf_range(0.2, 0.8)) + side * rng.randf_range(-2.0, 2.0)
		_prop(C + "Prop_ManholeCover.gltf", Vector3(m.x, 0.01, m.z), 0.0, 0.9, "long", false)

## Some streets are blocked by pile-ups. Each is only kept if every fuse spot and the tower can still be reached.
func _barricades() -> void:
	# First, fuse spots that ended up inside something solid move to the nearest open ground, and any that can't
	# be walked to at all (a yard closed in by buildings) are dropped
	for i in fuse_spots.size():
		var f := fuse_spots[i]
		if not nav.walkable_at(f):
			var q := nav.nearest_walkable(f)
			fuse_spots[i] = Vector3(q.x, height_at(q.x, q.z), q.z)
	var base := nav.reachable_from(start_pos)
	var kept: Array[Vector3] = []
	for f in fuse_spots:
		if nav.reaches(base, f):
			kept.append(f)
	fuse_spots = kept
	var order := range(_barricade_candidates.size())
	for k in order.size():
		var r := rng.randi_range(k, order.size() - 1)
		var t: int = order[k]
		order[k] = order[r]
		order[r] = t
	var made := 0
	for idx: int in order:
		if made >= 7:
			break
		var cand: Array = _barricade_candidates[idx]
		var p: Vector3 = cand[0]
		var yaw: float = cand[1]
		if p.distance_to(start_pos) < 30.0 or p.distance_to(tower_door) < 30.0:
			continue
		var before := nav.blocked.duplicate()
		nav.block_box(p, Vector2(1.6, STREET * 0.5 + 0.5), yaw)
		var reach := nav.reachable_from(start_pos)
		var ok := nav.reaches(reach, tower_door)
		for f in fuse_spots:
			if ok and not nav.reaches(reach, f):
				ok = false
		if not ok:
			nav.blocked = before
			continue
		made += 1
		# A pile-up across the street, with cones
		var across := yaw + PI * 0.5
		var side := Vector3(cos(across), 0, -sin(across))
		for s: float in [-3.6, 0.0, 3.6]:
			var q2 := p + side * s + Vector3(rng.randf_range(-0.4, 0.4), 0, rng.randf_range(-0.4, 0.4))
			var path: String = V + CARS[rng.randi_range(0, CARS.size() - 1)] + ".fbx"
			_prop(path, q2, across + rng.randf_range(-0.5, 0.5) - _long_axis_yaw(path), 4.6)
		for s: float in [-5.4, 5.4]:
			_prop(V + "TrafficCone.fbx", p + side * s + Vector3(0, 0, 1.6), 0.0, 0.75, "y", false)
		_solid(p, Vector3(1.6, 1.0, STREET * 0.5 + 0.5), yaw, false)
		if absf(yaw) < 0.1:
			barricade_rects.append(Rect2(p.x - 1.6, p.z - STREET * 0.5, 3.2, STREET))
		else:
			barricade_rects.append(Rect2(p.x - STREET * 0.5, p.z - 1.6, STREET, 3.2))
		smoke_spots.append(p + Vector3(0, 1.0, 0))
		if rng.randf() < 0.5:
			fire_spots.append(p + Vector3(0, 0.5, 0))
		street_barrels.append(p + Basis(Vector3.UP, yaw) * Vector3(3.0, 0, 3.5))
	# A pile-up may have landed on a fuse spot: move such spots to the nearest open ground, and drop any that
	# can no longer be reached
	var reach_now := nav.reachable_from(start_pos)
	var final_spots: Array[Vector3] = []
	for f in fuse_spots:
		var q := f
		if not nav.walkable_at(q):
			q = nav.nearest_walkable(q)
			q.y = height_at(q.x, q.z)
		if nav.walkable_at(q) and nav.reaches(reach_now, q):
			final_spots.append(q)
	fuse_spots = final_spots

# ---- The roof ----

func _roof() -> void:
	roof_nav.setup(tower_min, Vector2(TOWER, TOWER), roof_y)
	# The parapet round the edge (cornice pieces are already on top of the walls): solid, and not walkable
	var x0 := tower_min.x
	var z0 := tower_min.y
	var t := 0.35
	for side in 4:
		var center: Vector3
		var half: Vector3
		match side:
			0: center = Vector3(x0 + TOWER * 0.5, roof_y, z0 + t); half = Vector3(TOWER * 0.5, 0.9, t)
			1: center = Vector3(x0 + TOWER * 0.5, roof_y, z0 + TOWER - t); half = Vector3(TOWER * 0.5, 0.9, t)
			2: center = Vector3(x0 + t, roof_y, z0 + TOWER * 0.5); half = Vector3(t, 0.9, TOWER * 0.5)
			_: center = Vector3(x0 + TOWER - t, roof_y, z0 + TOWER * 0.5); half = Vector3(t, 0.9, TOWER * 0.5)
		_roof_solid(center, half)
	# The stair-and-lift hut the survivor comes out of
	var hut := Vector2(x0 + TOWER * 0.5 - 2.0, z0 + 3.0)
	building(hut.x, hut.y, 4.0, 4.0, 1, true, 0, false, roof_y, false)
	roof_arrival = Vector3(hut.x + 2.0, roof_y, hut.y + 6.0)
	_roof_solid(Vector3(hut.x + 2.0, roof_y, hut.y + 2.0), Vector3(2.2, 1.6, 2.2))
	helipad = Vector3(x0 + TOWER * 0.5, roof_y, z0 + TOWER * 0.5 + 5.0)
	# Air-conditioning units and a water tower (cover), red barrels (they explode)
	for p: Vector3 in [Vector3(x0 + 4.0, roof_y, z0 + 5.0), Vector3(x0 + TOWER - 4.0, roof_y, z0 + 6.0),
			Vector3(x0 + 4.5, roof_y, z0 + TOWER - 6.0)]:
		_prop(C + "Prop_ACUnit.gltf", p, PI * 0.5 * rng.randi_range(0, 3), 2.4)
		_roof_solid(p, Vector3(1.2, 0.8, 0.6))
	var wt := Vector3(x0 + TOWER - 4.5, roof_y, z0 + TOWER - 4.5)
	_prop(PR + "watertower.gltf", wt, 0.0, 4.0)
	_roof_solid(wt, Vector3(1.8, 2.0, 1.8))
	roof_barrels = [Vector3(x0 + 7.5, roof_y, z0 + 12.0), Vector3(x0 + TOWER - 7.5, roof_y, z0 + 12.0),
		Vector3(x0 + 9.0, roof_y, z0 + TOWER - 3.0), Vector3(x0 + TOWER - 9.0, roof_y, z0 + 4.0)]
	# Where zombies climb over the parapet
	for k in range(2, 12):
		var a := k * 2.0
		roof_edges.append([Vector3(x0 + a, roof_y, z0 + TOWER - 1.2), Vector3(0, 0, 1)])
		roof_edges.append([Vector3(x0 + 1.2, roof_y, z0 + a), Vector3(-1, 0, 0)])
		roof_edges.append([Vector3(x0 + TOWER - 1.2, roof_y, z0 + a), Vector3(1, 0, 0)])
		if a < TOWER * 0.5 - 4.0 or a > TOWER * 0.5 + 4.0:
			roof_edges.append([Vector3(x0 + a, roof_y, z0 + 1.2), Vector3(0, 0, -1)])

func _roof_solid(center: Vector3, half: Vector3) -> void:
	roof_rects.append(Rect2(center.x - half.x, center.z - half.z, half.x * 2.0, half.z * 2.0))
	var shape := BoxShape3D.new()
	shape.size = half * 2.0
	var col := CollisionShape3D.new()
	col.shape = shape
	col.position = center + Vector3(0, half.y, 0)
	body.add_child(col)
	roof_nav.block_box(center, Vector2(half.x, half.z), 0.0, 0.3)
