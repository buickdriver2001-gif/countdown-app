class_name Terrain
extends Node3D
## The land: rolling forest hills rising to mountains at the edge of the map, with level ground for the glade, the
## village, the graveyard, the keep and the hidden grove, and worn paths between them. Built as a grid (2 m apart)
## in chunks that fade out with distance, with a matching collision heightfield.

const SIZE := 384.0
const STEP := 2.0
const N := 193
const CHUNK := 24

## Level places: [centre x, centre z, radius, "stone" for flagstones].
var flats: Array = []
## Paths: lists of points [x, z], and their half-width.
var paths: Array = []
var path_width := 2.6

var heights := PackedFloat32Array()
var path_mask := PackedFloat32Array()
var stone_mask := PackedFloat32Array()
var _noise := FastNoiseLite.new()
var _detail := FastNoiseLite.new()
var _ridge := FastNoiseLite.new()
var material: ShaderMaterial

func _init() -> void:
	_noise.noise_type = FastNoiseLite.TYPE_SIMPLEX_SMOOTH
	_noise.seed = 1729
	_noise.frequency = 0.0065
	_noise.fractal_octaves = 4
	_detail.noise_type = FastNoiseLite.TYPE_SIMPLEX
	_detail.seed = 77
	_detail.frequency = 0.045
	_detail.fractal_octaves = 2
	_ridge.noise_type = FastNoiseLite.TYPE_SIMPLEX
	_ridge.seed = 501
	_ridge.frequency = 0.02
	_ridge.fractal_type = FastNoiseLite.FRACTAL_RIDGED
	_ridge.fractal_octaves = 3

static func idx(i: int, j: int) -> int:
	return j * N + i

## The grid point nearest world (x, z).
static func cell(x: float, z: float) -> Vector2i:
	return Vector2i(clampi(int(round((x + SIZE * 0.5) / STEP)), 0, N - 1), clampi(int(round((z + SIZE * 0.5) / STEP)), 0, N - 1))

func _raw(x: float, z: float) -> float:
	var h := _noise.get_noise_2d(x, z) * 12.0 + _detail.get_noise_2d(x, z) * 1.1
	# Mountains around the edge of the map: no way out
	var e := maxf(absf(x), absf(z))
	var edge := smoothstep(140.0, 190.0, e)
	h += edge * edge * 46.0 + edge * (_ridge.get_noise_2d(x, z) * 0.5 + 0.5) * 18.0
	return h

## Builds the heights (raw land, then level places, then worn paths).
func generate() -> void:
	heights.resize(N * N)
	path_mask.resize(N * N)
	stone_mask.resize(N * N)
	path_mask.fill(0.0)
	stone_mask.fill(0.0)
	for j in N:
		var z := -SIZE * 0.5 + j * STEP
		for i in N:
			var x := -SIZE * 0.5 + i * STEP
			heights[idx(i, j)] = _raw(x, z)
	# Level places, each at the height the land has at its middle
	for f in flats:
		var cx: float = f[0]
		var cz: float = f[1]
		var r: float = f[2]
		var stone: bool = f.size() > 3 and str(f[3]) == "stone"
		var target := _raw(cx, cz)
		if f.size() > 4:
			target += float(f[4])
		var c0 := cell(cx - r * 1.4, cz - r * 1.4)
		var c1 := cell(cx + r * 1.4, cz + r * 1.4)
		for j in range(c0.y, c1.y + 1):
			for i in range(c0.x, c1.x + 1):
				var x := -SIZE * 0.5 + i * STEP
				var z := -SIZE * 0.5 + j * STEP
				var d := Vector2(x - cx, z - cz).length()
				var k := 1.0 - smoothstep(r * 0.8, r * 1.35, d)
				if k <= 0.0:
					continue
				var id := idx(i, j)
				heights[id] = lerpf(heights[id], target, k)
				if stone:
					stone_mask[id] = maxf(stone_mask[id], 1.0 - smoothstep(r * 0.6, r * 0.95, d))
	# Worn paths: marked, and smoothed along their way
	for p in paths:
		var pts: Array = p
		for s in range(pts.size() - 1):
			var a := Vector2(pts[s][0], pts[s][1])
			var b := Vector2(pts[s + 1][0], pts[s + 1][1])
			var lo := Vector2(minf(a.x, b.x), minf(a.y, b.y)) - Vector2.ONE * (path_width + 4.0)
			var hi := Vector2(maxf(a.x, b.x), maxf(a.y, b.y)) + Vector2.ONE * (path_width + 4.0)
			var c0 := cell(lo.x, lo.y)
			var c1 := cell(hi.x, hi.y)
			for j in range(c0.y, c1.y + 1):
				for i in range(c0.x, c1.x + 1):
					var q := Vector2(-SIZE * 0.5 + i * STEP, -SIZE * 0.5 + j * STEP)
					var d := Geometry2D.get_closest_point_to_segment(q, a, b).distance_to(q)
					var k := 1.0 - smoothstep(path_width * 0.55, path_width * 1.25, d)
					var id := idx(i, j)
					path_mask[id] = maxf(path_mask[id], k)
	var smooth := _blurred(heights, 3)
	for id in N * N:
		var k := minf(1.0, path_mask[id] * 1.4)
		if k > 0.0:
			heights[id] = lerpf(heights[id], smooth[id], k * 0.85)

func _blurred(src: PackedFloat32Array, r: int) -> PackedFloat32Array:
	var tmp := PackedFloat32Array()
	tmp.resize(N * N)
	var out := PackedFloat32Array()
	out.resize(N * N)
	for j in N:
		for i in N:
			var s := 0.0
			var c := 0
			for k in range(-r, r + 1):
				var ii := clampi(i + k, 0, N - 1)
				s += src[idx(ii, j)]
				c += 1
			tmp[idx(i, j)] = s / c
	for j in N:
		for i in N:
			var s := 0.0
			var c := 0
			for k in range(-r, r + 1):
				var jj := clampi(j + k, 0, N - 1)
				s += tmp[idx(i, jj)]
				c += 1
			out[idx(i, j)] = s / c
	return out

## The ground's height at world (x, z), matching the mesh between grid points.
func height_at(x: float, z: float) -> float:
	var fx := clampf((x + SIZE * 0.5) / STEP, 0.0, N - 1.001)
	var fz := clampf((z + SIZE * 0.5) / STEP, 0.0, N - 1.001)
	var i := int(fx)
	var j := int(fz)
	var tx := fx - i
	var tz := fz - j
	var h00 := heights[idx(i, j)]
	var h10 := heights[idx(i + 1, j)]
	var h01 := heights[idx(i, j + 1)]
	var h11 := heights[idx(i + 1, j + 1)]
	# (the same two triangles each square is drawn with)
	if tx + tz <= 1.0:
		return h00 + (h10 - h00) * tx + (h01 - h00) * tz
	return h11 + (h01 - h11) * (1.0 - tx) + (h10 - h11) * (1.0 - tz)

func normal_at(x: float, z: float) -> Vector3:
	var hl := height_at(x - 1.0, z)
	var hr := height_at(x + 1.0, z)
	var hd := height_at(x, z - 1.0)
	var hu := height_at(x, z + 1.0)
	return Vector3(hl - hr, 2.0, hd - hu).normalized()

func path_at(x: float, z: float) -> float:
	var c := cell(x, z)
	return path_mask[idx(c.x, c.y)]

func stone_at(x: float, z: float) -> float:
	var c := cell(x, z)
	return stone_mask[idx(c.x, c.y)]

## Makes the drawn land (chunks with a ground shader) and its collision.
func build(ground_shader: Shader) -> void:
	material = ShaderMaterial.new()
	material.shader = ground_shader
	var noise_tex := NoiseTexture2D.new()
	noise_tex.width = 256
	noise_tex.height = 256
	noise_tex.seamless = true
	var n := FastNoiseLite.new()
	n.frequency = 0.02
	n.fractal_octaves = 4
	noise_tex.noise = n
	material.set_shader_parameter("noise_tex", noise_tex)
	var chunks := (N - 1) / CHUNK
	for cj in chunks:
		for ci in chunks:
			var mi := MeshInstance3D.new()
			mi.mesh = _chunk_mesh(ci * CHUNK, cj * CHUNK)
			mi.material_override = material
			mi.name = "Ground_%d_%d" % [ci, cj]
			mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
			add_child(mi)
	# Collision: a heightfield with the same grid (2 m: the shape is scaled up from its 1 m grid)
	var body := StaticBody3D.new()
	body.name = "GroundBody"
	body.collision_layer = 1
	body.collision_mask = 0
	var shape := HeightMapShape3D.new()
	shape.map_width = N
	shape.map_depth = N
	var data := PackedFloat32Array()
	data.resize(N * N)
	for id in N * N:
		data[id] = heights[id] / STEP
	shape.map_data = data
	var col := CollisionShape3D.new()
	col.shape = shape
	col.scale = Vector3(STEP, STEP, STEP)
	body.add_child(col)
	add_child(body)

func _chunk_mesh(i0: int, j0: int) -> ArrayMesh:
	var verts := PackedVector3Array()
	var normals := PackedVector3Array()
	var colors := PackedColorArray()
	var indices := PackedInt32Array()
	var w := CHUNK + 1
	for j in range(j0, j0 + w):
		for i in range(i0, i0 + w):
			var x := -SIZE * 0.5 + i * STEP
			var z := -SIZE * 0.5 + j * STEP
			var id := idx(i, j)
			verts.append(Vector3(x, heights[id], z))
			var hl := heights[idx(maxi(i - 1, 0), j)]
			var hr := heights[idx(mini(i + 1, N - 1), j)]
			var hd := heights[idx(i, maxi(j - 1, 0))]
			var hu := heights[idx(i, mini(j + 1, N - 1))]
			normals.append(Vector3(hl - hr, 2.0 * STEP, hd - hu).normalized())
			colors.append(Color(path_mask[id], stone_mask[id], 0.0, 1.0))
	for j in CHUNK:
		for i in CHUNK:
			var a := j * w + i
			var b := a + 1
			var c := a + w
			var d := c + 1
			# (two triangles: a-b-c and d-c-b, as height_at assumes)
			indices.append_array([a, b, c, d, c, b])
	var arr := []
	arr.resize(Mesh.ARRAY_MAX)
	arr[Mesh.ARRAY_VERTEX] = verts
	arr[Mesh.ARRAY_NORMAL] = normals
	arr[Mesh.ARRAY_COLOR] = colors
	arr[Mesh.ARRAY_INDEX] = indices
	var m := ArrayMesh.new()
	m.add_surface_from_arrays(Mesh.PRIMITIVE_TRIANGLES, arr)
	return m
