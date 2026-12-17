class_name Pickups
extends Node3D
## Things lying about: the fuses (glowing, with a beam of light up into the sky so they can be found), med kits,
## bandages dropped by the dead, and red barrels that go up when shot.

const BARREL_RADIUS := 5.5

var run: Run
var items: Array = []
var barrels: Array = []
var _clock := 0.0
var _beam_mat: ShaderMaterial
var _ring_mat: StandardMaterial3D

func setup(r: Run) -> void:
	run = r
	_beam_mat = ShaderMaterial.new()
	_beam_mat.shader = preload("res://shaders/beam.gdshader")
	_beam_mat.set_shader_parameter("color", Color(1.0, 0.78, 0.25))
	_ring_mat = StandardMaterial3D.new()
	_ring_mat.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	_ring_mat.blend_mode = BaseMaterial3D.BLEND_MODE_ADD
	_ring_mat.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	_ring_mat.albedo_texture = Fx._soft_dot()
	_ring_mat.albedo_color = Color(1.0, 0.75, 0.2, 0.55)

# ---- Fuses ----

## A fuse model (a big industrial cartridge fuse): ceramic body, copper ends, a glowing band.
static func fuse_model() -> Node3D:
	var n := Node3D.new()
	var body := MeshInstance3D.new()
	var c := CylinderMesh.new()
	c.top_radius = 0.15
	c.bottom_radius = 0.15
	c.height = 0.5
	c.radial_segments = 12
	body.mesh = c
	var ceramic := StandardMaterial3D.new()
	ceramic.albedo_color = Color(0.9, 0.86, 0.78)
	ceramic.roughness = 0.4
	body.material_override = ceramic
	n.add_child(body)
	var band := MeshInstance3D.new()
	var bc := CylinderMesh.new()
	bc.top_radius = 0.158
	bc.bottom_radius = 0.158
	bc.height = 0.12
	bc.radial_segments = 12
	band.mesh = bc
	var glow := StandardMaterial3D.new()
	glow.albedo_color = Color(1.0, 0.7, 0.1)
	glow.emission_enabled = true
	glow.emission = Color(1.0, 0.65, 0.1)
	glow.emission_energy_multiplier = 3.0
	band.material_override = glow
	n.add_child(band)
	var copper := StandardMaterial3D.new()
	copper.albedo_color = Color(0.85, 0.5, 0.28)
	copper.metallic = 0.9
	copper.roughness = 0.3
	for s: float in [-1.0, 1.0]:
		var cap := MeshInstance3D.new()
		var cc := CylinderMesh.new()
		cc.top_radius = 0.18
		cc.bottom_radius = 0.18
		cc.height = 0.09
		cc.radial_segments = 12
		cap.mesh = cc
		cap.material_override = copper
		cap.position = Vector3(0, s * 0.29, 0)
		n.add_child(cap)
		var tab := MeshInstance3D.new()
		var tb := BoxMesh.new()
		tb.size = Vector3(0.08, 0.12, 0.2)
		tab.mesh = tb
		tab.material_override = copper
		tab.position = Vector3(0, s * 0.38, 0)
		n.add_child(tab)
	# (lying on its side)
	n.rotation = Vector3(0, 0, PI * 0.5)
	var holder := Node3D.new()
	holder.add_child(n)
	for m in MeshKit.meshes_in(holder):
		m.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	return holder

func add_fuse(pos: Vector3) -> Dictionary:
	var root := Node3D.new()
	add_child(root)
	root.global_position = pos
	var model := fuse_model()
	model.name = "Model"
	root.add_child(model)
	model.position.y = 1.0
	_add_beam(root, Color(1.0, 0.78, 0.25))
	var item := {"kind": "fuse", "node": root, "model": model, "pos": pos, "phase": randf() * TAU, "pulled": false}
	items.append(item)
	return item

func _add_beam(root: Node3D, color: Color) -> void:
	var beam := MeshInstance3D.new()
	var cyl := CylinderMesh.new()
	cyl.top_radius = 0.5
	cyl.bottom_radius = 0.3
	cyl.height = 26.0
	cyl.radial_segments = 10
	cyl.cap_top = false
	cyl.cap_bottom = false
	beam.mesh = cyl
	var mat := _beam_mat.duplicate() as ShaderMaterial
	mat.set_shader_parameter("color", color)
	beam.material_override = mat
	beam.position.y = 13.0
	beam.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	beam.name = "Beam"
	root.add_child(beam)
	var ring := MeshInstance3D.new()
	var pm := PlaneMesh.new()
	pm.size = Vector2(3.2, 3.2)
	ring.mesh = pm
	var rm := _ring_mat.duplicate() as StandardMaterial3D
	rm.albedo_color = Color(color.r, color.g, color.b, 0.55)
	ring.material_override = rm
	ring.position.y = 0.06
	ring.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	root.add_child(ring)

# ---- Med kits and bandages ----

static func kit_model(small: bool) -> Node3D:
	var n := Node3D.new()
	var box := MeshInstance3D.new()
	var b := BoxMesh.new()
	b.size = Vector3(0.3, 0.16, 0.22) if small else Vector3(0.55, 0.3, 0.4)
	box.mesh = b
	var m := StandardMaterial3D.new()
	m.albedo_color = Color(0.92, 0.92, 0.9) if small else Color(0.75, 0.08, 0.06)
	m.roughness = 0.5
	box.material_override = m
	n.add_child(box)
	var cross_mat := StandardMaterial3D.new()
	cross_mat.albedo_color = Color(0.8, 0.05, 0.05) if small else Color(0.95, 0.95, 0.95)
	cross_mat.emission_enabled = true
	cross_mat.emission = cross_mat.albedo_color
	cross_mat.emission_energy_multiplier = 0.6
	var s := 0.55 if small else 1.0
	for k in 2:
		var bar := MeshInstance3D.new()
		var bb := BoxMesh.new()
		bb.size = Vector3(0.22 * s, 0.02, 0.07 * s) if k == 0 else Vector3(0.07 * s, 0.02, 0.22 * s)
		bar.mesh = bb
		bar.material_override = cross_mat
		bar.position.y = b.size.y * 0.5 + 0.005
		n.add_child(bar)
	return n

func add_kit(pos: Vector3, small: bool) -> Dictionary:
	var root := Node3D.new()
	add_child(root)
	root.global_position = pos
	var model := kit_model(small)
	model.name = "Model"
	model.position.y = 0.55
	root.add_child(model)
	if not small:
		_add_beam(root, Color(1.0, 0.25, 0.2))
		(root.get_node("Beam") as MeshInstance3D).scale = Vector3(0.6, 0.35, 0.6)
		(root.get_node("Beam") as MeshInstance3D).position.y = 4.5
	var item := {"kind": "bandage" if small else "medkit", "node": root, "model": model, "pos": pos,
		"phase": randf() * TAU, "pulled": false, "life": 25.0 if small else -1.0}
	items.append(item)
	return item

# ---- Gun crates ----

## A military crate with a gun on top: walk over it to swap to that gun.
func add_crate(pos: Vector3, weapon_id: String) -> Dictionary:
	var root := Node3D.new()
	add_child(root)
	root.global_position = pos
	var box := MeshInstance3D.new()
	var b := BoxMesh.new()
	b.size = Vector3(1.0, 0.5, 0.62)
	box.mesh = b
	var olive := StandardMaterial3D.new()
	olive.albedo_color = Color(0.28, 0.33, 0.2)
	olive.roughness = 0.7
	box.material_override = olive
	box.position.y = 0.25
	root.add_child(box)
	var band := MeshInstance3D.new()
	var bb := BoxMesh.new()
	bb.size = Vector3(1.02, 0.08, 0.64)
	band.mesh = bb
	var yellow := StandardMaterial3D.new()
	yellow.albedo_color = Color(0.95, 0.78, 0.15)
	yellow.emission_enabled = true
	yellow.emission = Color(0.95, 0.78, 0.15)
	yellow.emission_energy_multiplier = 0.5
	band.material_override = yellow
	band.position.y = 0.32
	root.add_child(band)
	var gun_holder := Node3D.new()
	gun_holder.name = "Model"
	gun_holder.position.y = 0.95
	var gun: Node3D = Guns.build(weapon_id)["node"]
	gun.scale = Vector3.ONE * 1.5
	gun.rotation = Vector3(0, PI * 0.5, 0)
	gun_holder.add_child(gun)
	root.add_child(gun_holder)
	_add_beam(root, Color(0.6, 1.0, 0.3))
	(root.get_node("Beam") as MeshInstance3D).scale = Vector3(0.7, 0.4, 0.7)
	(root.get_node("Beam") as MeshInstance3D).position.y = 5.2
	var item := {"kind": "crate", "weapon": weapon_id, "node": root, "model": gun_holder, "pos": pos, "phase": randf() * TAU,
		"pulled": false}
	items.append(item)
	return item

# ---- Barrels ----

func add_barrel(pos: Vector3) -> void:
	var root := StaticBody3D.new()
	root.collision_layer = 1
	root.collision_mask = 0
	add_child(root)
	root.global_position = pos
	var body := MeshInstance3D.new()
	var c := CylinderMesh.new()
	c.top_radius = 0.36
	c.bottom_radius = 0.36
	c.height = 1.05
	c.radial_segments = 14
	body.mesh = c
	var red := StandardMaterial3D.new()
	red.albedo_color = Color(0.72, 0.08, 0.05)
	red.metallic = 0.5
	red.roughness = 0.45
	body.material_override = red
	body.position.y = 0.525
	root.add_child(body)
	for y: float in [0.2, 0.85]:
		var band := MeshInstance3D.new()
		var bc := CylinderMesh.new()
		bc.top_radius = 0.375
		bc.bottom_radius = 0.375
		bc.height = 0.07
		bc.radial_segments = 14
		band.mesh = bc
		var dark := StandardMaterial3D.new()
		dark.albedo_color = Color(0.1, 0.1, 0.1)
		band.material_override = dark
		band.position.y = y
		root.add_child(band)
	var plate := MeshInstance3D.new()
	var sb := BoxMesh.new()
	sb.size = Vector3(0.3, 0.3, 0.02)
	plate.mesh = sb
	var yellow := StandardMaterial3D.new()
	yellow.albedo_color = Color(0.95, 0.75, 0.05)
	plate.material_override = yellow
	plate.position = Vector3(0, 0.55, 0.37)
	plate.rotation = Vector3(0, 0, PI * 0.25)
	root.add_child(plate)
	var shape := CylinderShape3D.new()
	shape.radius = 0.38
	shape.height = 1.1
	var col := CollisionShape3D.new()
	col.shape = shape
	col.position.y = 0.55
	root.add_child(col)
	barrels.append({"node": root, "pos": pos, "alive": true})

## The nearest barrel a shot from [origin] along [dir] would hit within [reach]: [t, barrel] or [].
func barrel_along(origin: Vector3, dir: Vector3, reach: float) -> Array:
	var flat := Vector3(dir.x, 0, dir.z).normalized()
	var best: Array = []
	for b: Dictionary in barrels:
		if not b["alive"]:
			continue
		var v: Vector3 = b["pos"] - origin
		if absf(v.y + 1.2) > 3.0:
			continue
		v.y = 0
		var t := v.dot(flat)
		if t < 0.0 or t > reach:
			continue
		if (v - flat * t).length() < 0.45 and (best.is_empty() or t < float(best[0])):
			best = [t, b]
	return best

func explode(b: Dictionary) -> void:
	if not b["alive"]:
		return
	b["alive"] = false
	var pos: Vector3 = b["pos"]
	(b["node"] as Node).queue_free()
	run.fx.explosion(pos)
	Sfx.play("explosion", pos, 4.0, randf_range(0.9, 1.05))
	run.cam.shake(0.9)
	run.horde.blast(pos, BARREL_RADIUS, 220.0, "barrel")
	var s := run.survivor
	if s and not s.dead:
		var d := Vector2(s.global_position.x - pos.x, s.global_position.z - pos.z).length()
		if d < 4.5 and absf(s.global_position.y - pos.y) < 3.0:
			s.take_hit(40.0 * (1.0 - d / 4.5) + 5.0, pos)
	# Barrels nearby go up a moment later
	for o: Dictionary in barrels:
		if o["alive"] and (o["pos"] as Vector3).distance_to(pos) < 4.5:
			get_tree().create_timer(0.18).timeout.connect(explode.bind(o))

# ---- Every frame ----

func _process(delta: float) -> void:
	_clock += delta
	var s: Survivor = run.survivor if run else null
	var i := 0
	while i < items.size():
		var it: Dictionary = items[i]
		var node: Node3D = it["node"]
		var model: Node3D = it["model"]
		if it.has("life") and float(it["life"]) > 0.0:
			it["life"] = float(it["life"]) - delta
			if float(it["life"]) <= 0.0:
				node.queue_free()
				items.remove_at(i)
				continue
		model.rotation.y += delta * 1.6
		var base_y := 1.0 if it["kind"] == "fuse" else (0.95 if it["kind"] == "crate" else 0.55)
		model.position.y = base_y + sin(_clock * 2.4 + float(it["phase"])) * 0.12
		if s and not s.dead and _wants(it, s):
			var to := s.global_position - node.global_position
			var d := Vector2(to.x, to.z).length()
			if absf(to.y) < 2.0:
				if d < s.pickup_radius() or it["pulled"]:
					it["pulled"] = true
					node.global_position += to.normalized() * minf(d, delta * (6.0 + 14.0 * (1.0 - d / maxf(1.0, s.pickup_radius()))))
				if d < 0.9:
					_collect(it)
					node.queue_free()
					items.remove_at(i)
					continue
		i += 1

func _wants(it: Dictionary, s: Survivor) -> bool:
	match String(it["kind"]):
		"medkit":
			return s.medkits < s.medkit_cap()
		"bandage":
			return s.hp < s.max_hp() - 1.0
		"crate":
			return String(it["weapon"]) != s.weapon_id
	return true

func _collect(it: Dictionary) -> void:
	match String(it["kind"]):
		"fuse":
			run.on_fuse(it["node"].global_position)
		"medkit":
			run.survivor.medkits += 1
			Sfx.play_ui("ui_confirmation_002", -4.0)
			run.hud.toast("MED KIT")
		"bandage":
			run.survivor.heal(18.0)
			Sfx.play_ui("ui_select_002", -6.0)
		"crate":
			run.survivor.set_weapon(String(it["weapon"]))
			Sfx.play("clang", run.survivor.global_position, -2.0, 0.9)
			Sfx.play_ui("vo_war_reloading", -6.0)
			run.hud.toast("%s!" % String(Data.WEAPONS[String(it["weapon"])]["name"]).to_upper())

func fuses_left() -> Array:
	var out: Array = []
	for it: Dictionary in items:
		if it["kind"] == "fuse":
			out.append(it)
	return out

func clear_all() -> void:
	for it: Dictionary in items:
		(it["node"] as Node).queue_free()
	items.clear()
	for b: Dictionary in barrels:
		if b["alive"]:
			(b["node"] as Node).queue_free()
	barrels.clear()
