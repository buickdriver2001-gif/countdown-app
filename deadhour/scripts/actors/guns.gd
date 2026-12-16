class_name Guns
## The survivor's guns, built from the free gun models as plain meshes (their rigs are left out), turned so the
## muzzle points along +Z, sized, and held at the grip. Which end is the muzzle is worked out from the shape: the
## barrel end is the thin one, the grip and stock end the tall one.

## Overall length of each gun (metres).
const LENGTH := {"pistol": 0.26, "revolver": 0.32, "smg": 0.52, "shotgun": 0.98, "rifle": 0.9}

static var _layout := {}

## A new copy of the gun [id]: {"node": Node3D, "muzzle": Vector3 (in the node's space)}.
static func build(id: String) -> Dictionary:
	var path := "res://assets/guns/%s.fbx" % String(Data.WEAPONS[id]["model"])
	var lay := layout(path, float(LENGTH.get(id, 0.4)))
	var holder := Node3D.new()
	holder.name = "Gun"
	var xf: Transform3D = lay["xf"]
	for part: Array in MeshKit.parts(path):
		var mi := MeshInstance3D.new()
		mi.mesh = part[0]
		mi.transform = xf * (part[1] as Transform3D)
		mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
		holder.add_child(mi)
	return {"node": holder, "muzzle": lay["muzzle"]}

## How a gun model is turned and sized: {"xf": Transform3D, "muzzle": Vector3}.
static func layout(path: String, length: float) -> Dictionary:
	var key := "%s|%f" % [path, length]
	if _layout.has(key):
		return _layout[key]
	var pts := PackedVector3Array()
	for part: Array in MeshKit.parts(path):
		var mesh: Mesh = part[0]
		var t: Transform3D = part[1]
		for s in mesh.get_surface_count():
			var arrays := mesh.surface_get_arrays(s)
			var verts: PackedVector3Array = arrays[Mesh.ARRAY_VERTEX]
			for v in verts:
				pts.append(t * v)
	var out := {"xf": Transform3D.IDENTITY, "muzzle": Vector3(0, 0, length * 0.5)}
	if pts.is_empty():
		_layout[key] = out
		return out
	var lo := pts[0]
	var hi := pts[0]
	for p in pts:
		lo = lo.min(p)
		hi = hi.max(p)
	var size := hi - lo
	# Long axis: x or z (the guns are modelled lying level)
	var along_x := size.x >= size.z
	var long := size.x if along_x else size.z
	var slice := long * 0.14
	var a_lo := lo.x if along_x else lo.z
	var a_hi := hi.x if along_x else hi.z
	# Height of the gun near each end, and the middle of the barrel end
	var ends := [{"min": INF, "max": -INF, "sum": Vector3.ZERO, "n": 0}, {"min": INF, "max": -INF, "sum": Vector3.ZERO, "n": 0}]
	for p in pts:
		var a := p.x if along_x else p.z
		var e := -1
		if a <= a_lo + slice:
			e = 0
		elif a >= a_hi - slice:
			e = 1
		if e >= 0:
			var d: Dictionary = ends[e]
			d["min"] = minf(d["min"], p.y)
			d["max"] = maxf(d["max"], p.y)
			d["sum"] += p
			d["n"] += 1
	var h0: float = ends[0]["max"] - ends[0]["min"]
	var h1: float = ends[1]["max"] - ends[1]["min"]
	var muzzle_high := h1 <= h0
	var me: Dictionary = ends[1] if muzzle_high else ends[0]
	var muzzle: Vector3 = me["sum"] / maxf(1.0, float(me["n"]))
	if along_x:
		muzzle.x = a_hi if muzzle_high else a_lo
	else:
		muzzle.z = a_hi if muzzle_high else a_lo
	# Turn the muzzle end to +Z
	var yaw := 0.0
	if along_x:
		yaw = -PI * 0.5 if muzzle_high else PI * 0.5
	else:
		yaw = 0.0 if muzzle_high else PI
	var scale := length / maxf(long, 0.0001)
	var basis := Basis(Vector3.UP, yaw) * Basis.from_scale(Vector3.ONE * scale)
	# Held about a third of the way back from the rear, a little below the middle
	var centre := (lo + hi) * 0.5
	var grip := centre
	var back := a_lo if muzzle_high else a_hi
	var toward := 1.0 if muzzle_high else -1.0
	if along_x:
		grip.x = back + toward * long * 0.3
	else:
		grip.z = back + toward * long * 0.3
	grip.y = lo.y + size.y * 0.42
	var xf := Transform3D(basis, Vector3.ZERO)
	xf.origin = -(basis * grip)
	out = {"xf": xf, "muzzle": xf * muzzle}
	_layout[key] = out
	return out
