class_name MeshKit
## Loading the free 3D models and making them fit the world: their meshes (for batching many copies into one
## draw), their size, and placing them standing on the ground at a chosen size.

static var _scenes := {}
static var _parts := {}
static var _aabbs := {}

static func scene(path: String) -> PackedScene:
	if not _scenes.has(path):
		_scenes[path] = load(path) as PackedScene
	return _scenes[path]

static func instance(path: String) -> Node3D:
	var s := scene(path)
	return s.instantiate() as Node3D if s else Node3D.new()

## A model's meshes, each with its transform relative to the model: [[Mesh, Transform3D], ...].
static func parts(path: String) -> Array:
	if _parts.has(path):
		return _parts[path]
	var root := instance(path)
	var out: Array = []
	_collect(root, Transform3D.IDENTITY, out, true)
	root.free()
	_parts[path] = out
	return out

static func _collect(n: Node, xf: Transform3D, out: Array, is_root: bool) -> void:
	var here := xf
	if n is Node3D and not is_root:
		here = xf * (n as Node3D).transform
	if n is MeshInstance3D and (n as MeshInstance3D).mesh != null:
		out.append([(n as MeshInstance3D).mesh, here])
	for c in n.get_children():
		_collect(c, here, out, false)

## The model's bounds (unscaled, in its own space).
static func aabb(path: String) -> AABB:
	if _aabbs.has(path):
		return _aabbs[path]
	var box := AABB()
	var first := true
	for p: Array in parts(path):
		var m: Mesh = p[0]
		var t: Transform3D = p[1]
		var b := t * m.get_aabb()
		box = b if first else box.merge(b)
		first = false
	_aabbs[path] = box
	return box

## The transform that makes the model [size] metres along [axis] ("long": its longest flat side, "x", "z", "y"),
## standing on the ground, centred on its own footprint.
static func fit(path: String, size: float, axis := "long") -> Transform3D:
	var b := aabb(path)
	var along := 1.0
	match axis:
		"x": along = b.size.x
		"y": along = b.size.y
		"z": along = b.size.z
		_: along = maxf(b.size.x, b.size.z)
	var s := size / maxf(along, 0.001)
	var c := b.get_center()
	return Transform3D(Basis.from_scale(Vector3.ONE * s), Vector3(-c.x * s, -b.position.y * s, -c.z * s))

## A placed copy of the model (its own node), [size] metres along [axis].
static func placed(path: String, size: float, axis := "long") -> Node3D:
	var holder := Node3D.new()
	var inner := instance(path)
	inner.transform = fit(path, size, axis)
	holder.add_child(inner)
	return holder

## Every mesh instance under [n] (to tint, hide or set shadows).
static func meshes_in(n: Node) -> Array[MeshInstance3D]:
	var out: Array[MeshInstance3D] = []
	_meshes(n, out)
	return out

static func _meshes(n: Node, out: Array[MeshInstance3D]) -> void:
	if n is MeshInstance3D:
		out.append(n as MeshInstance3D)
	for c in n.get_children():
		_meshes(c, out)

## Turns off shadow casting for everything under [n] (small props: cheaper on phones).
static func no_shadows(n: Node) -> void:
	for m in meshes_in(n):
		m.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
