class_name Forest
extends Node3D
## Puts up everything that stands on the land: the dark pine forest (thick in places, thin in others, dead near the
## graves), rocks, logs, ferns and grass; the abandoned village; the graveyard and its crypt; the ruined keep where
## the Warden waits; the hidden grove behind its stones; and the hanging tree on its hill. Trees and grass are drawn
## in batches (one draw for many), grouped by area so far-off batches can be skipped.

const AREA := 64.0
const NATURE := "res://assets/nature/%s.obj"

var world: World
var terrain: Terrain
var _batches := {}
var _batch_nodes: Array[MultiMeshInstance3D] = []
var _grass_nodes: Array[MultiMeshInstance3D] = []
var _bodies: StaticBody3D
var _graded := {}
var _keep_out: Array = []
var _solids: Array = []
var _rng := RandomNumberGenerator.new()
var tree_count := 0

func build(w: World) -> void:
	world = w
	terrain = w.terrain
	_rng.seed = 90210
	_bodies = StaticBody3D.new()
	_bodies.name = "Solid"
	_bodies.collision_layer = 1
	_bodies.collision_mask = 0
	add_child(_bodies)
	_gather_keep_out()
	_village()
	_graveyard()
	_keep()
	_glade()
	_grove()
	_hill()
	_woods()
	_ground_cover()
	_flush()

# ---- Where nothing grows ----

func _gather_keep_out() -> void:
	for it in world.interactables:
		_keep_out.append([Vector2(it.global_position.x, it.global_position.z), 3.5])
	for sp in world._spawn_list():
		_keep_out.append([Vector2(float(sp[1]), float(sp[2])), 2.5])
	# The secret way to the grove: a narrow gap between rocks
	for p in _gorge_points():
		_keep_out.append([p, 3.2])

func _gorge_points() -> Array:
	var out: Array = []
	var a := World.GRAVEYARD + Vector2(26.0, 6.0)
	var b := Vector2(104.0, 8.0)
	var c := World.GROVE + Vector2(-8.0, -12.0)
	for i in 13:
		out.append(a.lerp(b, i / 12.0))
	for i in 13:
		out.append(b.lerp(c, i / 12.0))
	return out

func _blocked(x: float, z: float, extra := 0.0) -> bool:
	var p := Vector2(x, z)
	for k in _keep_out:
		if p.distance_to(k[0]) < float(k[1]) + extra:
			return true
	return false

func _in_flat(x: float, z: float, scale := 1.0) -> bool:
	for f in terrain.flats:
		if Vector2(x - float(f[0]), z - float(f[1])).length() < float(f[2]) * scale:
			return true
	return false

# ---- Models, toned to the game's dark palette ----

func _mesh(mname: String, dark := 0.82, sat := 0.7) -> Mesh:
	var key := mname
	if _graded.has(key):
		return _graded[key]
	var m: Mesh = load(NATURE % mname) if not mname.begins_with("res://") else load(mname)
	if m == null:
		return null
	for i in m.get_surface_count():
		var mat := m.surface_get_material(i)
		if mat is StandardMaterial3D:
			var sm := mat as StandardMaterial3D
			var c := sm.albedo_color
			var grey := c.r * 0.3 + c.g * 0.59 + c.b * 0.11
			var g := Color(grey, grey, grey).lerp(c, sat) * dark
			# (leaves lean toward a cold, deep green)
			if c.g > c.r and c.g > c.b:
				g = g.lerp(Color(g.r * 0.7, g.g * 0.85, g.b * 0.95), 0.6)
			sm.albedo_color = Color(g.r, g.g, g.b, c.a)
			sm.roughness = 0.9
			sm.metallic = 0.0
			sm.metallic_specular = 0.2
	_graded[key] = m
	return m

func _scene(path: String, dark := 0.85) -> Node3D:
	var scene: PackedScene = load(path)
	var n: Node3D = scene.instantiate()
	if not _graded.has(path):
		_graded[path] = true
		for mi in Rig._meshes(n):
			for i in mi.mesh.get_surface_count():
				var mat := mi.mesh.surface_get_material(i)
				if mat is StandardMaterial3D:
					(mat as StandardMaterial3D).albedo_color = (mat as StandardMaterial3D).albedo_color * dark
	return n

static func _aabb_of(n: Node3D) -> AABB:
	var box := AABB()
	var first := true
	for mi in Rig._meshes(n):
		var b: AABB = mi.mesh.get_aabb()
		var xf := _rel(n, mi)
		b = xf * b
		if first:
			box = b
			first = false
		else:
			box = box.merge(b)
	return box

static func _rel(root: Node3D, child: Node3D) -> Transform3D:
	var xf := Transform3D.IDENTITY
	var n: Node = child
	while n != null and n != root:
		if n is Node3D:
			xf = (n as Node3D).transform * xf
		n = n.get_parent()
	return xf

# ---- Batches of many copies (trees, rocks, grass) ----

func _add(mesh: Mesh, xf: Transform3D, grass := false) -> void:
	if mesh == null:
		return
	var area := Vector2i(int(floor(xf.origin.x / AREA)), int(floor(xf.origin.z / AREA)))
	var key := [mesh.get_instance_id(), area.x, area.y, grass]
	var k := str(key)
	if not _batches.has(k):
		_batches[k] = {"mesh": mesh, "grass": grass, "xfs": [], "centre": Vector3((area.x + 0.5) * AREA, 0.0, (area.y + 0.5) * AREA)}
	_batches[k]["xfs"].append(xf)

func _flush() -> void:
	for k in _batches.keys():
		var b: Dictionary = _batches[k]
		var xfs: Array = b["xfs"]
		var mm := MultiMesh.new()
		mm.transform_format = MultiMesh.TRANSFORM_3D
		mm.mesh = b["mesh"]
		mm.instance_count = xfs.size()
		# (each batch sits at the middle of its area, so how far off it is is measured from there)
		var centre: Vector3 = b["centre"]
		for i in xfs.size():
			var xf: Transform3D = xfs[i]
			xf.origin -= centre
			mm.set_instance_transform(i, xf)
		var mmi := MultiMeshInstance3D.new()
		mmi.multimesh = mm
		mmi.position = centre
		if bool(b["grass"]):
			mmi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
			mmi.visibility_range_end = 46.0
			mmi.visibility_range_end_margin = 8.0
			_grass_nodes.append(mmi)
		else:
			mmi.visibility_range_end = 120.0
			mmi.visibility_range_end_margin = 20.0
			_batch_nodes.append(mmi)
		mmi.visibility_range_fade_mode = GeometryInstance3D.VISIBILITY_RANGE_FADE_DISABLED
		add_child(mmi)
	_batches.clear()

## How far the woods are drawn (from the graphics setting).
func set_view_range(r: float) -> void:
	for n in _batch_nodes:
		# (a batch covers an area AREA wide: its reach counts from its middle)
		n.visibility_range_end = r + AREA * 0.7
	for n in _grass_nodes:
		n.visibility_range_end = clampf(r * 0.4, 30.0, 60.0)

func _ground_xf(x: float, z: float, yaw: float, s: float, sink := 0.15, tilt := true) -> Transform3D:
	var y := terrain.height_at(x, z) - sink * s
	var basis := Basis(Vector3.UP, yaw).scaled(Vector3.ONE * s)
	if tilt:
		var n := terrain.normal_at(x, z)
		var axis := Vector3.UP.cross(n)
		if axis.length() > 0.001:
			basis = Basis(axis.normalized(), Vector3.UP.angle_to(n) * 0.5) * basis
	return Transform3D(basis, Vector3(x, y, z))

func _solid_cylinder(x: float, z: float, r: float, h: float) -> void:
	var shape := CylinderShape3D.new()
	shape.radius = r
	shape.height = h
	var col := CollisionShape3D.new()
	col.shape = shape
	col.position = Vector3(x, terrain.height_at(x, z) + h * 0.5 - 0.3, z)
	_bodies.add_child(col)

func _solid_box(xf: Transform3D, box: AABB) -> void:
	# (thin pieces such as fences still get a solid of some thickness)
	var size := Vector3(maxf(box.size.x, 0.12), maxf(box.size.y, 0.12), maxf(box.size.z, 0.12))
	var shape := BoxShape3D.new()
	shape.size = size
	var col := CollisionShape3D.new()
	col.shape = shape
	col.transform = xf * Transform3D(Basis.IDENTITY, box.get_center())
	_bodies.add_child(col)
	_solids.append([xf, AABB(box.get_center() - size * 0.5, size)])

## Moves [p] (on the ground) out of any solid built here, so nothing stands inside a wall or on a roof.
func clear_spot(p: Vector3, clearance := 0.9) -> Vector3:
	var q := p
	for _pass in 4:
		var moved := false
		for s in _solids:
			var xf: Transform3D = s[0]
			var box: AABB = s[1]
			var inv := xf.affine_inverse()
			var lp := inv * q
			# (only solids that reach the ground here count)
			if lp.y < box.position.y - 0.5 or lp.y > box.end.y + 0.5:
				continue
			var sc := xf.basis.get_scale()
			var mx := clearance / maxf(sc.x, 0.01)
			var mz := clearance / maxf(sc.z, 0.01)
			if lp.x < box.position.x - mx or lp.x > box.end.x + mx or lp.z < box.position.z - mz or lp.z > box.end.z + mz:
				continue
			# Out by the shortest way
			var outs := [
				[lp.x - (box.position.x - mx), Vector3(box.position.x - mx - 0.01, lp.y, lp.z)],
				[(box.end.x + mx) - lp.x, Vector3(box.end.x + mx + 0.01, lp.y, lp.z)],
				[lp.z - (box.position.z - mz), Vector3(lp.x, lp.y, box.position.z - mz - 0.01)],
				[(box.end.z + mz) - lp.z, Vector3(lp.x, lp.y, box.end.z + mz + 0.01)],
			]
			var best: Array = outs[0]
			for o: Array in outs:
				if float(o[0]) < float(best[0]):
					best = o
			var out_local: Vector3 = best[1]
			var w: Vector3 = xf * out_local
			q = Vector3(w.x, terrain.height_at(w.x, w.z) + (p.y - terrain.height_at(p.x, p.z)), w.z)
			moved = true
		if not moved:
			break
	return q

## Puts a model (OBJ mesh or a scene) at x, z, solid if [solid], returns its node.
func _place(path: String, x: float, z: float, yaw: float, s: float, solid := true, sink := 0.05, dark := 0.85) -> Node3D:
	var node: Node3D
	if path.ends_with(".obj"):
		var mi := MeshInstance3D.new()
		mi.mesh = _mesh(path, dark, 0.75)
		node = mi
	else:
		node = _scene(path, dark)
	add_child(node)
	var y := terrain.height_at(x, z)
	node.transform = Transform3D(Basis(Vector3.UP, yaw).scaled(Vector3.ONE * s), Vector3(x, y - sink, z))
	if solid:
		var box := _aabb_of(node) if not path.ends_with(".obj") else (node as MeshInstance3D).mesh.get_aabb()
		box = box.grow(-0.05)
		_solid_box(node.transform, box)
	_keep_out.append([Vector2(x, z), _footprint(node, path) * s])
	return node

func _footprint(node: Node3D, path: String) -> float:
	var box := _aabb_of(node) if not path.ends_with(".obj") else (node as MeshInstance3D).mesh.get_aabb()
	return maxf(box.size.x, box.size.z) * 0.55

func _lamp(pos: Vector3, energy := 1.6, r := 8.0) -> void:
	var l := OmniLight3D.new()
	l.light_color = Color(1.0, 0.66, 0.35)
	l.omni_range = r
	l.light_energy = energy
	l.shadow_enabled = false
	add_child(l)
	l.global_position = pos

# ---- The abandoned village ----

func _village() -> void:
	var v := World.VILLAGE
	for b in World.VILLAGE_BUILDINGS:
		var p := World.village_at(float(b[1]), float(b[2]))
		# (each faces the square)
		var to := v - p
		var yaw := atan2(to.x, to.y)
		_place("res://assets/village/%s.obj" % b[0], p.x, p.y, yaw, 1.35 if b[0] != "Bell_Tower" else 1.6, true, 0.1, 0.72)
	# The well in the square
	_place("res://assets/village/Well.obj", v.x + 3.0, v.y - 6.0, 0.3, 1.3, true, 0.05, 0.75)
	# Carts, barrels, crates and hay, left where they stood
	var clutter := [["Cart", -12.0, -4.0, 0.7], ["Cart", 10.0, 12.0, 2.2], ["Barrel", 6.0, -14.0, 0.0], ["Barrel", 7.2, -13.2, 0.4],
		["Crate", -9.0, 13.0, 0.2], ["Crate", -8.0, 14.4, 0.9], ["Hay", 15.0, 4.0, 0.0], ["Bench_1", -3.0, -10.0, 1.4],
		["Barrel", -16.0, 9.0, 1.0], ["Crate", 18.0, -8.0, 0.3], ["Hay", -14.0, -14.0, 2.0]]
	for c in clutter:
		_place("res://assets/village/%s.obj" % c[0], v.x + float(c[1]), v.y + float(c[2]), float(c[3]), 1.25, true, 0.05, 0.75)
	# Broken fences round the gardens
	for i in 7:
		var a := deg_to_rad(-20.0 + i * 9.0)
		var p := v + Vector2(cos(a), sin(a)) * 36.0
		if i != 3:
			_place("res://assets/village/Fence.obj", p.x, p.y, -a, 1.3, true, 0.05, 0.7)
	# Lanterns, a few still lit
	for a: float in [30.0, 140.0, -120.0, -10.0]:
		var p := World.village_at(a, 17.0)
		var post := _place("res://assets/graveyard/post_lantern.gltf", p.x, p.y, 0.0, 1.5, true, 0.05, 0.8)
		_lamp(post.global_position + Vector3.UP * 2.6, 1.3, 9.0)

# ---- The graveyard ----

func _graveyard() -> void:
	var g := World.GRAVEYARD
	# The crypt at the far end
	_place("res://assets/graveyard/crypt.gltf", g.x, g.y - 22.0, 0.0, 2.2, true, 0.05, 0.8)
	_place("res://assets/graveyard/shrine.gltf", g.x - 2.0, g.y - 20.0, 0.0, 1.4, true, 0.05, 0.85)
	# Rows of graves (the dead in some of them are only sleeping)
	var kinds := ["grave_A", "grave_B", "gravestone", "gravemarker_A", "gravemarker_B", "grave_A_destroyed"]
	for row in 5:
		for col in 6:
			var x := g.x - 15.0 + col * 6.0 + _rng.randf_range(-0.6, 0.6)
			var z := g.y - 10.0 + row * 5.5 + _rng.randf_range(-0.5, 0.5)
			if _blocked(x, z, -0.5):
				continue
			var k: String = kinds[_rng.randi() % kinds.size()]
			if not ResourceLoader.exists("res://assets/graveyard/%s.gltf" % k):
				k = "gravestone"
			_place("res://assets/graveyard/%s.gltf" % k, x, z, _rng.randf_range(-0.2, 0.2), 1.5, k.begins_with("grave_") or k == "gravestone", 0.05, 0.8)
	# The fence round it, broken in places, open where the roads come in
	var gaps := [155.0, -99.0, 10.0]
	for i in 40:
		var deg := -180.0 + i * 9.0
		var skip := false
		for gp in gaps:
			if absf(wrapf(deg - float(gp), -180.0, 180.0)) < 14.0:
				skip = true
		if skip:
			continue
		var a := deg_to_rad(deg)
		var p := g + Vector2(cos(a), sin(a)) * 27.0
		var piece := "fence" if _rng.randf() < 0.7 else "fence_broken"
		_place("res://assets/graveyard/%s.gltf" % piece, p.x, p.y, -a + PI * 0.5, 1.6, true, 0.05, 0.75)
	# Bones, a coffin, lanterns
	for i in 10:
		var a := _rng.randf() * TAU
		var r := _rng.randf_range(4.0, 22.0)
		var x := g.x + cos(a) * r
		var z := g.y + sin(a) * r
		if _blocked(x, z):
			continue
		var bone: String = ["skull", "ribcage", "bone_A"][i % 3]
		_place("res://assets/graveyard/%s.gltf" % bone, x, z, _rng.randf() * TAU, 1.3, false, 0.02, 0.85)
	_place("res://assets/graveyard/coffin.gltf", g.x + 14.0, g.y - 14.0, 0.6, 1.5, true, 0.05, 0.8)
	for a: float in [200.0, -40.0, 60.0]:
		var p := g + Vector2(cos(deg_to_rad(a)), sin(deg_to_rad(a))) * 20.0
		var post := _place("res://assets/graveyard/lantern_standing.gltf", p.x, p.y, 0.0, 1.5, true, 0.05, 0.85)
		_lamp(post.global_position + Vector3.UP * 1.6, 1.1, 8.0)
	# Dead trees among the graves
	for i in 6:
		var a := _rng.randf() * TAU
		var r := _rng.randf_range(12.0, 25.0)
		var x := g.x + cos(a) * r
		var z := g.y + sin(a) * r
		if _blocked(x, z, 1.0):
			continue
		_place("res://assets/graveyard/tree_dead_medium.gltf", x, z, _rng.randf() * TAU, 2.2, false, 0.1, 0.7)
		_solid_cylinder(x, z, 0.4, 5.0)

# ---- The ruined keep (the Warden's arena) ----

func _keep() -> void:
	var c := World.KEEP
	var r := 24.5
	var walls := ["wall.gltf.glb", "wall_broken.gltf.glb", "wall_cracked.gltf.glb", "wall_arched.gltf.glb", "wall_archedwindow_open.gltf.glb", "wall_half.gltf.glb"]
	var n := 22
	for i in n:
		var deg := -90.0 + i * (360.0 / n)
		# (the gate, to the south)
		if absf(wrapf(deg - 90.0, -180.0, 180.0)) < 10.0:
			continue
		var a := deg_to_rad(deg)
		var p := c + Vector2(cos(a), sin(a)) * r
		var piece: String = walls[_rng.randi() % walls.size()]
		if i % 5 == 2:
			piece = "rubble_large.gltf.glb"
		var node := _place("res://assets/ruins/" + piece, p.x, p.y, -a + PI * 0.5, 1.75, true, 0.1, 0.7)
		if i % 4 == 0:
			var torch_p := c + Vector2(cos(a), sin(a)) * (r - 1.2)
			_lamp(Vector3(torch_p.x, terrain.height_at(torch_p.x, torch_p.y) + 3.0, torch_p.y), 1.4, 10.0)
	# Pillars inside, some fallen
	for i in 6:
		var a := deg_to_rad(i * 60.0 + 30.0)
		var p := c + Vector2(cos(a), sin(a)) * 15.0
		_place("res://assets/ruins/pillar.gltf.glb" if i % 2 == 0 else "res://assets/ruins/pillar_decorated.gltf.glb", p.x, p.y, a, 1.9, true, 0.1, 0.72)
	# The gate: an arch over the fog
	var gp := c + Vector2(0.0, r)
	_place("res://assets/graveyard/arch_gate.gltf", gp.x, gp.y + 0.4, 0.0, 3.2, false, 0.05, 0.75)
	for side: float in [-1.0, 1.0]:
		_place("res://assets/ruins/wall.gltf.glb", gp.x + side * 7.4, gp.y + 0.3, 0.0, 1.75, true, 0.1, 0.7)
	# A tower on the far side, seen from across the forest
	for k in 3:
		_place("res://assets/ruins/wall_pillar.gltf.glb" if ResourceLoader.exists("res://assets/ruins/wall_pillar.gltf.glb") else "res://assets/ruins/pillar.gltf.glb",
			c.x + (k - 1) * 3.0, c.y - r - 4.0, 0.0, 3.2 + k * 0.4, true, 0.1, 0.65)

# ---- The glade where you wake ----

func _glade() -> void:
	var g := World.GLADE
	for i in 7:
		var a := deg_to_rad(i * 51.0 + 10.0)
		var p := g + Vector2(cos(a), sin(a)) * 10.0
		if _blocked(p.x, p.y, -1.0):
			continue
		_place("res://assets/graveyard/gravestone.gltf" if i % 2 == 0 else "res://assets/graveyard/gravemarker_A.gltf", p.x, p.y, -a + PI * 0.5, 1.5, true, 0.05, 0.8)
	_place("res://assets/graveyard/tree_dead_large.gltf", g.x - 9.0, g.y + 6.0, 1.2, 2.4, false, 0.1, 0.7)
	_solid_cylinder(g.x - 9.0, g.y + 6.0, 0.7, 7.0)

# ---- The hidden grove: through a gap in the rocks east of the graveyard ----

func _grove() -> void:
	var g := World.GROVE
	# Standing stones round the grove (they keep the dead from walking, the soldier wrote)
	for i in 9:
		var a := deg_to_rad(i * 40.0)
		var p := g + Vector2(cos(a), sin(a)) * 12.0
		if _blocked(p.x, p.y, -1.5):
			continue
		_place(NATURE % "Rock_Moss_%d" % (1 + i % 4), p.x, p.y, a, 3.0, true, 0.3, 0.8)
	# The gorge: big rocks either side of the hidden way
	var pts := _gorge_points()
	for i in range(0, pts.size(), 2):
		var p: Vector2 = pts[i]
		var nxt: Vector2 = pts[mini(i + 1, pts.size() - 1)]
		var along := (nxt - p).normalized() if nxt != p else Vector2(1, 0)
		var side := Vector2(-along.y, along.x)
		for s: float in [-1.0, 1.0]:
			var q := p + side * s * _rng.randf_range(5.0, 6.5)
			var mesh := _mesh("Rock_%d" % (1 + _rng.randi() % 7), 0.7, 0.6)
			var k := _rng.randf_range(3.5, 5.5)
			_add(mesh, _ground_xf(q.x, q.y, _rng.randf() * TAU, k, 0.3, false))
			_solid_cylinder(q.x, q.y, k * 0.55, k * 2.0)
			_keep_out.append([q, k * 0.9])
	# A dead knight's camp
	_place("res://assets/village/Bonfire.obj", g.x + 3.0, g.y + 6.0, 0.0, 1.2, false, 0.05, 0.7)

# ---- The hill and its hanging tree (seen from all over) ----

func _hill() -> void:
	var h := World.HILL
	_place("res://assets/graveyard/tree_dead_large_decorated.gltf" if ResourceLoader.exists("res://assets/graveyard/tree_dead_large_decorated.gltf") else "res://assets/graveyard/tree_dead_large.gltf", h.x, h.y, 0.4, 7.5, false, 0.2, 0.6)
	_solid_cylinder(h.x, h.y, 2.4, 20.0)
	_lamp(Vector3(h.x, terrain.height_at(h.x, h.y) + 4.0, h.y), 0.8, 12.0)

# ---- The woods ----

func _woods() -> void:
	var pines := ["PineTree_1", "PineTree_2", "PineTree_3", "PineTree_4", "PineTree_5"]
	var dead := ["CommonTree_Dead_1", "CommonTree_Dead_2", "CommonTree_Dead_3", "CommonTree_Dead_4", "Willow_Dead_1", "Willow_Dead_2", "BirchTree_Dead_1", "BirchTree_Dead_2"]
	var leafy := ["CommonTree_1", "CommonTree_2", "CommonTree_3"]
	var dens := FastNoiseLite.new()
	dens.seed = 4242
	dens.frequency = 0.018
	var step := 6.0
	var half := Terrain.SIZE * 0.5 - 6.0
	var x := -half
	while x < half:
		var z := -half
		while z < half:
			var px := x + _rng.randf_range(-step * 0.45, step * 0.45)
			var pz := z + _rng.randf_range(-step * 0.45, step * 0.45)
			z += step
			var d := dens.get_noise_2d(px, pz) * 0.5 + 0.5
			if _rng.randf() > d * 1.25:
				continue
			if terrain.path_at(px, pz) > 0.05 or _in_flat(px, pz, 1.05) or _blocked(px, pz, 1.2):
				continue
			var n := terrain.normal_at(px, pz)
			var edge := maxf(absf(px), absf(pz))
			if n.y < 0.72:
				# Too steep for trees: rocks
				if _rng.randf() < 0.25:
					var rk := _rng.randf_range(2.0, 4.5)
					_add(_mesh("Rock_%d" % (1 + _rng.randi() % 7), 0.72, 0.6), _ground_xf(px, pz, _rng.randf() * TAU, rk, 0.35, false))
				continue
			var near_graves := Vector2(px, pz).distance_to(World.GRAVEYARD) < 60.0 or Vector2(px, pz).distance_to(World.KEEP) < 55.0
			var tname: String
			var roll := _rng.randf()
			if near_graves:
				tname = dead[_rng.randi() % dead.size()] if roll < 0.65 else pines[_rng.randi() % pines.size()]
			elif edge > 150.0:
				tname = pines[_rng.randi() % pines.size()]
			else:
				tname = pines[_rng.randi() % pines.size()] if roll < 0.72 else (dead[_rng.randi() % dead.size()] if roll < 0.88 else leafy[_rng.randi() % leafy.size()])
			var s := _rng.randf_range(1.6, 2.6)
			_add(_mesh(tname), _ground_xf(px, pz, _rng.randf() * TAU, s, 0.25, false))
			_solid_cylinder(px, pz, 0.32 * s * 0.5 + 0.15, 7.0)
			tree_count += 1
		x += step
	# Rocks, logs and stumps on the forest floor
	for i in 520:
		var px := _rng.randf_range(-half, half)
		var pz := _rng.randf_range(-half, half)
		if terrain.path_at(px, pz) > 0.1 or _in_flat(px, pz, 0.95) or _blocked(px, pz, 1.0):
			continue
		var pick := _rng.randf()
		var mesh: Mesh
		var s := 1.0
		if pick < 0.45:
			mesh = _mesh(("Rock_Moss_%d" % (1 + _rng.randi() % 4)) if _rng.randf() < 0.5 else ("Rock_%d" % (1 + _rng.randi() % 7)), 0.75, 0.6)
			s = _rng.randf_range(0.6, 2.2)
			if s > 1.4:
				_solid_cylinder(px, pz, s * 0.45, s * 1.2)
		elif pick < 0.7:
			mesh = _mesh(["WoodLog", "WoodLog_Moss"][_rng.randi() % 2])
			s = _rng.randf_range(1.0, 1.6)
		else:
			mesh = _mesh(["TreeStump", "TreeStump_Moss"][_rng.randi() % 2])
			s = _rng.randf_range(1.0, 1.7)
		_add(mesh, _ground_xf(px, pz, _rng.randf() * TAU, s, 0.2, true))

func _ground_cover() -> void:
	var cover := ["Grass", "Grass_2", "Grass_Short", "Plant_1", "Plant_2", "Plant_3", "Bush_1", "Bush_2"]
	var meshes: Array[Mesh] = []
	for c in cover:
		meshes.append(_mesh(c, 0.7, 0.55))
	var half := Terrain.SIZE * 0.5 - 8.0
	for i in 9000:
		var px := _rng.randf_range(-half, half)
		var pz := _rng.randf_range(-half, half)
		if terrain.path_at(px, pz) > 0.3 or terrain.stone_at(px, pz) > 0.3:
			continue
		if terrain.normal_at(px, pz).y < 0.75:
			continue
		var k := _rng.randi() % meshes.size()
		var s := _rng.randf_range(0.8, 1.6) if k < 6 else _rng.randf_range(0.7, 1.2)
		_add(meshes[k], _ground_xf(px, pz, _rng.randf() * TAU, s, 0.05, true), true)
