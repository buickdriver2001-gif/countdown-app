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

## How a gun model is turned and sized: {"xf": Transform3D, "muzzle": Vector3}. The models' files store them
## turned every which way, so the gun's own directions are found from its shape: its length is the direction the
## points spread most; the grip and magazine hang below the barrel line further than the sights rise above it;
## and the muzzle is the thinner end.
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
	if pts.size() < 4:
		_layout[key] = out
		return out
	var mean := Vector3.ZERO
	for p in pts:
		mean += p
	mean /= float(pts.size())
	# Spread of the points (covariance), and its two main directions
	var cxx := 0.0
	var cxy := 0.0
	var cxz := 0.0
	var cyy := 0.0
	var cyz := 0.0
	var czz := 0.0
	for p in pts:
		var d := p - mean
		cxx += d.x * d.x
		cxy += d.x * d.y
		cxz += d.x * d.z
		cyy += d.y * d.y
		cyz += d.y * d.z
		czz += d.z * d.z
	var cov := Basis(Vector3(cxx, cxy, cxz), Vector3(cxy, cyy, cyz), Vector3(cxz, cyz, czz))
	var along := _main_axis(cov, Vector3.ZERO)
	var across := _main_axis(cov, along)
	# Lengthwise extent and each end's height across the gun
	var a_lo := INF
	var a_hi := -INF
	for p in pts:
		var a := (p - mean).dot(along)
		a_lo = minf(a_lo, a)
		a_hi = maxf(a_hi, a)
	var long := a_hi - a_lo
	var slice := long * 0.14
	var h := [[INF, -INF], [INF, -INF]]
	var muzzle_sum := [Vector3.ZERO, Vector3.ZERO]
	var muzzle_n := [0, 0]
	var below := 0.0
	var above := 0.0
	for p in pts:
		var d2 := p - mean
		var a2 := d2.dot(along)
		var c := d2.dot(across)
		below = minf(below, c)
		above = maxf(above, c)
		var e := -1
		if a2 <= a_lo + slice:
			e = 0
		elif a2 >= a_hi - slice:
			e = 1
		if e >= 0:
			h[e][0] = minf(h[e][0], c)
			h[e][1] = maxf(h[e][1], c)
			muzzle_sum[e] += p
			muzzle_n[e] += 1
	var front := 1 if (h[1][1] - h[1][0]) <= (h[0][1] - h[0][0]) else 0
	var forward := along if front == 1 else -along
	# (the grip hangs further below than the sights stand above)
	var up := -across if -below > above else across
	up = (up - forward * up.dot(forward)).normalized()
	var right := up.cross(forward)
	var turn := Basis(right, up, forward).transposed()
	var scale := length / maxf(long, 0.0001)
	var basis := Basis.from_scale(Vector3.ONE * scale) * turn
	var muzzle: Vector3 = muzzle_sum[front] / maxf(1.0, float(muzzle_n[front]))
	muzzle = mean + forward * ((a_hi if front == 1 else -a_lo)) + across * (muzzle - mean).dot(across)
	# Held a third of the way from the back, a little below the middle
	var centre := mean + along * ((a_lo + a_hi) * 0.5)
	var back_end := centre - forward * (long * 0.5) + forward * (long * 0.3)
	var grip := back_end - up * ((above - below) * 0.08)
	var xf := Transform3D(basis, Vector3.ZERO)
	xf.origin = -(basis * grip)
	out = {"xf": xf, "muzzle": xf * muzzle}
	_layout[key] = out
	return out

## The direction a spread (covariance) reaches furthest, skipping [skip] (found by repeated multiplication).
static func _main_axis(cov: Basis, skip: Vector3) -> Vector3:
	var v := Vector3(0.577, 0.577, 0.577) if skip == Vector3.ZERO else skip.cross(Vector3(0.3, 0.9, 0.2)).normalized()
	for i in 40:
		v = cov * v
		if skip != Vector3.ZERO:
			v -= skip * v.dot(skip)
		var l := v.length()
		if l < 1e-9:
			break
		v /= l
	return v
