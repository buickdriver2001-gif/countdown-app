class_name Run
extends Node3D
## One night in the city. Find six fuses before the clock runs out (two are carried by the big ones), power the
## tower's lift, hold the roof until the helicopter comes, and get aboard. Kills give experience; every level offers
## three perk cards. Also drives the menu's backdrop: the same city, with the dead wandering and no one to chase.

signal finished(result: Dictionary)

enum { ATTRACT, INTRO, CITY, POWER, RIDE, ROOF, EXTRACT, OUT, DEAD }

const POWER_SECONDS := 7.0
const PAD_RADIUS := 3.4

var seed_value := 1
var night_no := 1
var nightmare := false
var rng := RandomNumberGenerator.new()

var city: City
var horde: Horde
var survivor: Survivor
var fx: Fx
var pickups: Pickups
var lighting: Lighting
var cam: Cam
var heli: Heli
var ambience: Ambience
var hud: Hud

var phase := ATTRACT
var spawning := false
var time_left := Data.RUN_SECONDS
var roof_left := Data.ROOF_SECONDS
var elapsed := 0.0
var phase_time := 0.0
var fuses := 0
var kills := 0
var level := 1
var xp := 0
var streak := 0
var best_streak := 0
var streak_timer := 0.0
var kills_by_weapon := {}
var rerolls := 1
var pending_levels := 0
var power := 0.0
var time_bonus_seconds := 0.0
var extracted := false
var night := 0.0
var result: Dictionary = {}
## The last shot that landed (for the hit marker): when, where, and whether it killed.
var last_hit_time := -1.0
var last_hit_pos := Vector3.ZERO
var last_hit_killed := false

var _events: Array = []
var _cull_cool := 2.0
var _door_hint_cool := 0.0
var _fuse_lights: Array[StandardMaterial3D] = []
var _attract_clock := 0.0
var _boarding := 0.0
var _aim_line: MeshInstance3D
var _target_ring: MeshInstance3D
var _ray_cool := 0.0
var _aim_len := 10.0

# ---- Building the night ----

## Makes the city and everything in it. Call once the run is in the scene tree.
func build(seed_in: int, night_in: int, nightmare_in: bool) -> void:
	seed_value = seed_in
	night_no = night_in
	nightmare = nightmare_in
	rng.seed = seed_in * 7919 + 13
	city = City.new()
	city.name = "City"
	add_child(city)
	city.build(seed_in)
	lighting = Lighting.new()
	lighting.name = "Lighting"
	add_child(lighting)
	lighting.setup(city)
	fx = Fx.new()
	fx.name = "Fx"
	add_child(fx)
	pickups = Pickups.new()
	pickups.name = "Pickups"
	add_child(pickups)
	pickups.setup(self)
	horde = Horde.new()
	horde.name = "Horde"
	add_child(horde)
	horde.setup(self, seed_in)
	horde.toughness = 1.0 + 0.08 * (night_no - 1) + (0.6 if nightmare else 0.0)
	horde.damage_scale = 1.0 + 0.05 * (night_no - 1) + (0.5 if nightmare else 0.0)
	cam = Cam.new()
	cam.name = "Cam"
	add_child(cam)
	cam.current = true
	heli = Heli.new()
	heli.name = "Heli"
	add_child(heli)
	heli.pad = city.helipad
	for i in mini(16, city.smoke_spots.size()):
		fx.smoke_column(city.smoke_spots[i])
	for p in city.fire_spots:
		fx.add_fire(p, 1.0)
	lighting.fx = fx
	ambience = Ambience.new()
	ambience.name = "Ambience"
	add_child(ambience)
	ambience.setup(self)
	for p in city.street_barrels:
		var q := city.nav.nearest_walkable(p)
		pickups.add_barrel(Vector3(q.x, city.height_at(q.x, q.z), q.z))
	for p in city.roof_barrels:
		pickups.add_barrel(Vector3(p.x, city.roof_y + 0.02, p.z))
	_helipad()
	_fuse_panel()
	_aim_guides()
	_place_fuses()
	_place_kits()
	_place_crates()
	_attract_begin()

func _place_fuses() -> void:
	var spots := city.fuse_spots.duplicate()
	for k in spots.size():
		var r := rng.randi_range(k, spots.size() - 1)
		var t: Vector3 = spots[k]
		spots[k] = spots[r]
		spots[r] = t
	var chosen: Array[Vector3] = []
	for relax: float in [1.0, 0.7, 0.45, 0.0]:
		for p: Vector3 in spots:
			if chosen.size() >= 5:
				break
			if p.distance_to(city.start_pos) < 34.0 * relax or p.distance_to(city.tower_door) < 22.0 * relax:
				continue
			var ok := true
			for c in chosen:
				if c.distance_to(p) < 40.0 * relax:
					ok = false
					break
			if ok and not chosen.has(p):
				chosen.append(p)
	for p in chosen:
		pickups.add_fuse(Vector3(p.x, city.height_at(p.x, p.z), p.z))
	# Two of the big ones carry a fuse each (they come later)
	_events.append({"at": 70.0, "do": "brute_fuse"})
	_events.append({"at": 320.0, "do": "brute_fuse"})
	_events.append({"at": 150.0, "do": "brute"})
	_events.append({"at": 450.0, "do": "brute"})
	_events.append({"at": 600.0, "do": "brute"})
	_events.append({"at": Data.RUN_SECONDS * 0.33, "do": "pack"})
	_events.append({"at": Data.RUN_SECONDS * 0.66, "do": "pack"})

func _place_kits() -> void:
	var placed := 0
	var tries := 0
	while placed < 5 and tries < 200:
		tries += 1
		var p := Vector3(rng.randf_range(10.0, City.SIZE - 10.0), 0, rng.randf_range(10.0, City.SIZE - 10.0))
		if not city.nav.walkable_at(p) or p.distance_to(city.start_pos) < 30.0:
			continue
		p = city.nav.nearest_walkable(p)
		pickups.add_kit(Vector3(p.x, city.height_at(p.x, p.z), p.z), false)
		placed += 1

## Three gun crates around the city, away from the start.
func _place_crates() -> void:
	var guns: Array[String] = ["smg", "shotgun"]
	if Game.is_unlocked("gun_rifle"):
		guns.append("rifle")
	if Game.is_unlocked("gun_revolver"):
		guns.append("revolver")
	var placed := 0
	var tries := 0
	var spots: Array[Vector3] = []
	while placed < 3 and tries < 300:
		tries += 1
		var p := Vector3(rng.randf_range(10.0, City.SIZE - 10.0), 0, rng.randf_range(10.0, City.SIZE - 10.0))
		if not city.nav.walkable_at(p) or p.distance_to(city.start_pos) < 45.0 or p.distance_to(city.tower_door) < 25.0:
			continue
		var clash := false
		for q in spots:
			if q.distance_to(p) < 60.0:
				clash = true
		if clash:
			continue
		p = city.nav.nearest_walkable(p)
		p.y = city.height_at(p.x, p.z)
		spots.append(p)
		pickups.add_crate(p, guns[placed % guns.size()])
		placed += 1

## The landing pad painted on the roof.
func _helipad() -> void:
	var size := 128
	var img := Image.create(size, size, false, Image.FORMAT_RGBA8)
	for y in size:
		for x in size:
			var u := (x + 0.5) / size * 2.0 - 1.0
			var v := (y + 0.5) / size * 2.0 - 1.0
			var r := sqrt(u * u + v * v)
			var col := Color(0, 0, 0, 0)
			if r < 0.98:
				col = Color(0.16, 0.17, 0.18, 0.92)
			if r > 0.84 and r < 0.95:
				col = Color(0.95, 0.78, 0.1, 1)
			var in_h := (absf(u + 0.3) < 0.07 or absf(u - 0.3) < 0.07) and absf(v) < 0.45
			in_h = in_h or (absf(v) < 0.07 and absf(u) < 0.3)
			if in_h:
				col = Color(0.95, 0.95, 0.92, 1)
			img.set_pixel(x, y, col)
	var mat := StandardMaterial3D.new()
	mat.albedo_texture = ImageTexture.create_from_image(img)
	mat.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	mat.roughness = 0.8
	var pad := MeshInstance3D.new()
	var pm := PlaneMesh.new()
	pm.size = Vector2(PAD_RADIUS * 2.4, PAD_RADIUS * 2.4)
	pad.mesh = pm
	pad.material_override = mat
	pad.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(pad)
	pad.global_position = city.helipad + Vector3(0, 0.05, 0)

## The fuse box by the tower's door: six lamps, lit as fuses are found.
func _fuse_panel() -> void:
	var at := Vector3(city.tower_door.x + 4.2, City.CURB, city.tower_min.y + City.TOWER + 0.05)
	var box := MeshInstance3D.new()
	var b := BoxMesh.new()
	b.size = Vector3(1.4, 1.7, 0.25)
	box.mesh = b
	var grey := StandardMaterial3D.new()
	grey.albedo_color = Color(0.32, 0.34, 0.33)
	grey.metallic = 0.6
	grey.roughness = 0.5
	box.material_override = grey
	add_child(box)
	box.global_position = at + Vector3(0, 1.3, 0.12)
	for i in Data.FUSES_NEEDED:
		var lamp := MeshInstance3D.new()
		var lb := BoxMesh.new()
		lb.size = Vector3(0.24, 0.24, 0.06)
		lamp.mesh = lb
		var m := StandardMaterial3D.new()
		m.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
		m.albedo_color = Color(0.6, 0.05, 0.03)
		lamp.material_override = m
		add_child(lamp)
		lamp.global_position = at + Vector3(-0.38 + (i % 3) * 0.38, 1.55 - (i / 3) * 0.42, 0.27)
		_fuse_lights.append(m)

func _update_panel() -> void:
	for i in _fuse_lights.size():
		var on := i < fuses
		var c := Color(0.6, 0.05, 0.03)
		if on:
			c = Color(0.2, 1.0, 0.3) * 2.2
		if phase == POWER and on:
			c = Color(0.2, 1.0, 0.3) * (1.5 + 1.5 * absf(sin(phase_time * 6.0 + i)))
		_fuse_lights[i].albedo_color = c

# ---- Aim guides: a faint line where the gun points, a ring round the one it will hit ----

func _aim_guides() -> void:
	_aim_line = MeshInstance3D.new()
	var b := BoxMesh.new()
	b.size = Vector3(0.05, 0.01, 1.0)
	_aim_line.mesh = b
	var m := StandardMaterial3D.new()
	m.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	m.blend_mode = BaseMaterial3D.BLEND_MODE_ADD
	m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	m.albedo_color = Color(1.0, 0.35, 0.2, 0.5)
	_aim_line.material_override = m
	_aim_line.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	_aim_line.visible = false
	add_child(_aim_line)
	_target_ring = MeshInstance3D.new()
	var pm := PlaneMesh.new()
	pm.size = Vector2(1.6, 1.6)
	_target_ring.mesh = pm
	var rm := StandardMaterial3D.new()
	rm.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	rm.blend_mode = BaseMaterial3D.BLEND_MODE_ADD
	rm.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	rm.albedo_texture = ring_texture()
	rm.albedo_color = Color(1.0, 0.3, 0.2, 0.9)
	_target_ring.material_override = rm
	_target_ring.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	_target_ring.visible = false
	add_child(_target_ring)

## A thin bright ring on a clear background (for markers on the ground).
static func ring_texture() -> Texture2D:
	var g := Gradient.new()
	g.offsets = PackedFloat32Array([0.0, 0.62, 0.74, 0.86, 1.0])
	g.colors = PackedColorArray([Color(1, 1, 1, 0), Color(1, 1, 1, 0), Color(1, 1, 1, 1), Color(1, 1, 1, 0), Color(1, 1, 1, 0)])
	var t := GradientTexture2D.new()
	t.gradient = g
	t.fill = GradientTexture2D.FILL_RADIAL
	t.fill_from = Vector2(0.5, 0.5)
	t.fill_to = Vector2(1.0, 0.5)
	t.width = 128
	t.height = 128
	return t

func _update_aim(delta: float) -> void:
	var s := survivor
	var on := s != null and not s.dead and s.controllable and s.aiming and s.reload_left <= 0.0
	_aim_line.visible = on
	if not on:
		_target_ring.visible = false
		return
	var origin := s.muzzle_position()
	var dir := s.facing
	var reach := float(s.weapon["range"])
	var target: Zombie = null
	if bool(Game.settings.get("aim_assist", true)):
		target = horde.assist_target(origin, dir, reach, 9.0)
		if target:
			var to := target.global_position - origin
			to.y = 0
			dir = to.normalized()
	# (how far until a wall: checked a few times a second)
	_ray_cool -= delta
	if _ray_cool <= 0.0:
		_ray_cool = 0.1
		var q := PhysicsRayQueryParameters3D.create(origin, origin + dir * reach, 1)
		var hit := get_world_3d().direct_space_state.intersect_ray(q)
		_aim_len = origin.distance_to(hit["position"]) if not hit.is_empty() else reach
	var length := _aim_len
	if target:
		length = minf(length, Vector2(target.global_position.x - origin.x, target.global_position.z - origin.z).length())
	length = maxf(0.5, length)
	var from := origin - Vector3(0, 0.25, 0)
	_aim_line.global_transform = Transform3D(Basis.looking_at(dir, Vector3.UP) * Basis.from_scale(Vector3(1, 1, length)),
		from + dir * length * 0.5)
	var firing := Pad.firing()
	(_aim_line.material_override as StandardMaterial3D).albedo_color = Color(1.0, 0.35, 0.2, 0.55 if firing else 0.32)
	_target_ring.visible = target != null
	if target:
		var g := target.global_position
		g.y = target.ground_y + 0.06
		_target_ring.global_position = g
		_target_ring.scale = Vector3.ONE * target.size * (1.0 + 0.08 * sin(phase_time * 10.0))

# ---- The menu backdrop ----

func _attract_begin() -> void:
	phase = ATTRACT
	spawning = false
	horde.city_mode = true
	city.nav.update(city.start_pos, true)
	for k in 18:
		var p := city.start_pos + Vector3(rng.randf_range(-30, 50), 0, rng.randf_range(-50, 10))
		if city.nav.walkable_at(p):
			p.y = city.height_at(p.x, p.z)
			horde.spawn("walker" if rng.randf() < 0.8 else "crawler", p, city.nav, Zombie.WANDER)
	lighting.set_night(0.55)
	cam.snap(city.start_pos)

# ---- Starting ----

func _spawn_survivor(at: Vector3) -> void:
	horde.clear_all()
	survivor = Survivor.new()
	survivor.name = "Survivor"
	add_child(survivor)
	survivor.setup(self)
	survivor.global_position = at
	survivor.ground_y = at.y
	survivor.facing = Vector3(0, 0, -1)
	survivor.died.connect(_on_died)
	survivor.controllable = false
	cam.target = survivor
	cam.snap(survivor.global_position)

func start() -> void:
	_spawn_survivor(Vector3(city.start_pos.x, city.height_at(city.start_pos.x, city.start_pos.z), city.start_pos.z))
	phase = INTRO
	phase_time = 0.0
	elapsed = 0.0
	time_left = Data.RUN_SECONDS
	city.nav.update(survivor.global_position, true)
	# The dead already about in the city
	for k in 16:
		var p := horde.find_spot(city.start_pos, 30.0, 70.0)
		if p != Vector3.INF:
			horde.spawn(horde.pick_kind(), p, city.nav, Zombie.WANDER if rng.randf() < 0.6 else Zombie.IDLE)
	Sfx.music("dusk")
	if hud:
		hud.banner("NIGHT %d" % night_no, "Find 6 fuses. Power the tower. Get out." if not nightmare else "NIGHTMARE", 3.0)

# ---- Saving a night in progress ----

func can_save() -> bool:
	return survivor != null and not survivor.dead and not extracted and phase in [CITY, POWER, ROOF, EXTRACT]

func save_now() -> void:
	if can_save():
		Game.save_run(snapshot())

static func _v(p: Vector3) -> Array:
	return [snappedf(p.x, 0.01), snappedf(p.y, 0.01), snappedf(p.z, 0.01)]

static func _p(a: Variant) -> Vector3:
	if a is Array and (a as Array).size() >= 3:
		return Vector3(float(a[0]), float(a[1]), float(a[2]))
	return Vector3.ZERO

## Everything needed to carry on this night later (the city is rebuilt from its seed).
func snapshot() -> Dictionary:
	var s := survivor
	var fuses_out: Array = []
	for it: Dictionary in pickups.fuses_left():
		fuses_out.append(_v((it["node"] as Node3D).global_position))
	var kits: Array = []
	for it2: Dictionary in pickups.items:
		if it2["kind"] == "medkit":
			kits.append(_v((it2["node"] as Node3D).global_position))
	var barrels: Array = []
	for b: Dictionary in pickups.barrels:
		if b["alive"]:
			barrels.append(_v(b["pos"]))
	var crates: Array = []
	for it3: Dictionary in pickups.items:
		if it3["kind"] == "crate":
			crates.append(_v((it3["node"] as Node3D).global_position))
	var carriers := 0
	for z in horde.active:
		if z.alive and z.has_fuse:
			carriers += 1
	return {"version": Game.RUN_VERSION, "seed": seed_value, "night": night_no, "nightmare": nightmare,
		"roof": phase == ROOF or phase == EXTRACT, "extract": phase == EXTRACT, "elapsed": elapsed,
		"roof_left": roof_left, "light": night, "level": level, "xp": xp, "rerolls": rerolls,
		"pending": pending_levels, "kills": kills, "best_streak": best_streak, "by_weapon": kills_by_weapon,
		"fuses": fuses, "time_bonus": time_bonus_seconds,
		"survivor": {"pos": _v(s.global_position), "hp": s.hp, "stamina": s.stamina, "medkits": s.medkits,
			"weapon": s.weapon_id, "ammo": s.ammo, "perks": s.perks, "facing": _v(s.facing)},
		"fuses_left": fuses_out, "kits_left": kits, "barrels_left": barrels, "events": _events, "carriers": carriers,
		"crates_left": crates}

## Picks a saved night back up (call on a run built from the same seed, instead of [method start]).
func restore(d: Dictionary) -> void:
	var sd: Dictionary = d.get("survivor", {})
	var on_roof := bool(d.get("roof", false))
	var at := _p(sd.get("pos", []))
	if on_roof:
		at.y = city.roof_y + 0.02
		if not city.roof_nav.walkable_at(at):
			at = city.roof_arrival
	else:
		if not city.nav.walkable_at(at):
			at = city.nav.nearest_walkable(at)
		at.y = city.height_at(at.x, at.z)
	_spawn_survivor(at)
	var s := survivor
	s.perks = {}
	var saved_perks: Dictionary = sd.get("perks", {})
	for id: String in saved_perks:
		if Data.PERKS.has(id):
			s.perks[id] = int(saved_perks[id])
	var weapon_id := String(sd.get("weapon", "pistol"))
	s.set_weapon(weapon_id if Data.WEAPONS.has(weapon_id) else "pistol")
	s.ammo = clampi(int(sd.get("ammo", s.mag_size())), 0, s.mag_size())
	s.hp = clampf(float(sd.get("hp", s.max_hp())), 1.0, s.max_hp())
	s.stamina = clampf(float(sd.get("stamina", s.max_stamina())), 0.0, s.max_stamina())
	s.medkits = clampi(int(sd.get("medkits", 1)), 0, s.medkit_cap())
	var f := _p(sd.get("facing", []))
	if f.length() > 0.1:
		s.facing = f.normalized()
	level = maxi(1, int(d.get("level", 1)))
	xp = int(d.get("xp", 0))
	rerolls = int(d.get("rerolls", 1))
	pending_levels = int(d.get("pending", 0))
	kills = int(d.get("kills", 0))
	best_streak = int(d.get("best_streak", 0))
	kills_by_weapon = d.get("by_weapon", {})
	fuses = int(d.get("fuses", 0))
	time_bonus_seconds = float(d.get("time_bonus", 0.0))
	elapsed = float(d.get("elapsed", 0.0))
	time_left = maxf(1.0, Data.RUN_SECONDS - elapsed)
	night = float(d.get("light", 0.0))
	lighting.set_night(night)
	# What is still lying about
	_keep_only(pickups.fuses_left(), d.get("fuses_left", []))
	var kits: Array = []
	for it: Dictionary in pickups.items:
		if it["kind"] == "medkit":
			kits.append(it)
	_keep_only(kits, d.get("kits_left", []))
	if d.has("crates_left"):
		var crates: Array = []
		for it2: Dictionary in pickups.items:
			if it2["kind"] == "crate":
				crates.append(it2)
		_keep_only(crates, d.get("crates_left", []))
	var keep_barrels: Array = d.get("barrels_left", [])
	for b: Dictionary in pickups.barrels:
		var found := false
		for q: Variant in keep_barrels:
			if _p(q).distance_to(b["pos"]) < 0.6:
				found = true
				break
		if not found and b["alive"]:
			b["alive"] = false
			(b["node"] as Node).queue_free()
	_events = []
	for e: Variant in d.get("events", []):
		if e is Dictionary:
			_events.append({"at": float(e.get("at", 0.0)), "do": String(e.get("do", ""))})
	if on_roof:
		cam.roof = true
		cam.snap(s.global_position)
		horde.city_mode = false
		city.roof_nav.update(s.global_position, true)
		roof_left = clampf(float(d.get("roof_left", Data.ROOF_SECONDS)), 0.0, Data.ROOF_SECONDS)
		phase = ROOF
		if bool(d.get("extract", false)) or roof_left <= 0.0:
			roof_left = 0.0
			phase = EXTRACT
			heli.land_now()
		elif roof_left <= 32.0:
			heli.call_in(city.helipad, roof_left)
		Sfx.music("roof")
	else:
		phase = CITY
		city.nav.update(s.global_position, true)
		for k in int(d.get("carriers", 0)):
			_event("brute_fuse")
		Sfx.music("night" if night > 0.55 else "dusk")
	phase_time = 0.0
	s.controllable = true
	spawning = true
	if hud:
		hud.banner("NIGHT %d" % night_no, "Picked up where you left off", 2.4)

## Removes the pickups in [items] that aren't at one of the saved [spots].
func _keep_only(items: Array, spots: Array) -> void:
	for it: Dictionary in items:
		var at := (it["node"] as Node3D).global_position
		var found := false
		for q: Variant in spots:
			if _p(q).distance_to(at) < 1.0:
				found = true
				break
		if not found:
			(it["node"] as Node).queue_free()
			pickups.items.erase(it)

# ---- Every frame ----

func _process(delta: float) -> void:
	phase_time += delta
	if phase == ATTRACT:
		_attract(delta)
		return
	if survivor == null:
		return
	_door_hint_cool = maxf(0.0, _door_hint_cool - delta)
	var sp := survivor.global_position
	match phase:
		INTRO:
			if phase_time > 2.2:
				phase = CITY
				phase_time = 0.0
				survivor.controllable = true
				spawning = true
		CITY, POWER:
			_autosave(delta)
			elapsed += delta
			time_left = maxf(0.0, Data.RUN_SECONDS - elapsed)
			_city_tuning()
			_run_events()
			survivor.ground_y = city.height_at(sp.x, sp.z)
			city.nav.update(sp)
			_tower_door(delta)
			if time_left <= 0.0 and not survivor.dead:
				_finish(false, "The city was overrun.")
				return
		RIDE:
			pass
		ROOF, EXTRACT:
			_autosave(delta)
			if phase == ROOF:
				roof_left = maxf(0.0, roof_left - delta)
			city.roof_nav.update(sp)
			survivor.ground_y = city.roof_y + 0.02
			_roof_tuning()
			_extraction(delta)
	# Night falls as the clock runs
	var target_night := clampf(elapsed / (Data.RUN_SECONDS * 0.6), 0.0, 1.0)
	if phase >= RIDE:
		target_night = 1.0
	night = move_toward(night, target_night, delta * 0.08)
	lighting.set_night(night)
	survivor.set_night(night)
	if phase == CITY or phase == POWER:
		Sfx.music("night" if night > 0.55 else "dusk")
	# Kill streaks
	if streak > 0:
		streak_timer -= delta
		if streak_timer <= 0.0:
			streak = 0
	survivor.rush = minf(0.3, streak * 0.02) if survivor.stacks("adrenaline") > 0 else 0.0
	# Camera, what the horde shows, where the lights go
	cam.look_ahead = cam.look_ahead.lerp(survivor.facing * (3.5 if survivor.aiming else 1.5), minf(1.0, delta * 3.0))
	horde.view = cam.ground_view(sp.y)
	lighting.focus = cam.focus()
	_fire_cool -= delta
	if _fire_cool <= 0.0:
		_fire_cool = 0.5
		fx.update_fires(cam.focus())
	heli.focus = cam.focus()
	Pad.player_screen = cam.unproject_position(sp + Vector3(0, 1.2, 0))
	_cull_cool -= delta
	if _cull_cool <= 0.0:
		_cull_cool = 2.0
		if phase == CITY or phase == POWER:
			horde.cull_far(sp, 60.0)
	_update_panel()
	_update_aim(delta)
	if pending_levels > 0 and hud and not hud.cards_open() and phase != DEAD and phase != OUT and not survivor.dead:
		_offer_cards()

func _attract(delta: float) -> void:
	_attract_clock += delta
	var c := city.start_pos + Vector3(18.0 + sin(_attract_clock * 0.05) * 16.0, 0, -22.0 + cos(_attract_clock * 0.04) * 12.0)
	cam.snap(c)
	horde.view = cam.ground_view(0.0)
	lighting.focus = c
	_fire_cool -= delta
	if _fire_cool <= 0.0:
		_fire_cool = 0.5
		fx.update_fires(c)

var _save_cool := 20.0
var _fire_cool := 0.0

func _autosave(delta: float) -> void:
	_save_cool -= delta
	if _save_cool <= 0.0:
		_save_cool = 20.0
		save_now()

func spawn_interval() -> float:
	if phase == ROOF or phase == EXTRACT:
		return lerpf(1.3, 0.42, 1.0 - roof_left / Data.ROOF_SECONDS)
	if phase == POWER:
		return 0.35
	return lerpf(1.6, 0.55, clampf(elapsed / Data.RUN_SECONDS, 0.0, 1.0))

func _crowd_scale() -> float:
	var s := (1.0 + 0.06 * (night_no - 1)) * (1.3 if nightmare else 1.0)
	if String(Game.settings.get("graphics", "medium")) == "low":
		s *= 0.75
	return s

func _city_tuning() -> void:
	var p := clampf(elapsed / Data.RUN_SECONDS, 0.0, 1.0)
	horde.city_mode = true
	horde.target = mini(46, int((14.0 + 30.0 * p) * _crowd_scale()) + (10 if phase == POWER else 0))
	horde.weights = {"walker": 1.0, "runner": 0.05 + 0.4 * p, "crawler": 0.15, "bloater": 0.0 if p < 0.15 else 0.08 + 0.06 * p}

func _roof_tuning() -> void:
	var p := 1.0 - roof_left / Data.ROOF_SECONDS
	horde.city_mode = false
	horde.target = mini(34, int((9.0 + 20.0 * p) * _crowd_scale()))
	horde.weights = {"walker": 1.0, "runner": 0.3 + 0.4 * p, "crawler": 0.1, "bloater": 0.12}

func _run_events() -> void:
	var i := 0
	while i < _events.size():
		var e: Dictionary = _events[i]
		if elapsed >= float(e["at"]):
			_events.remove_at(i)
			_event(String(e["do"]))
			continue
		i += 1

func _event(what: String) -> void:
	var sp := survivor.global_position
	match what:
		"brute_fuse", "brute":
			var p := horde.find_spot(sp, 28.0, 40.0)
			if p == Vector3.INF:
				_events.append({"at": elapsed + 5.0, "do": what})
				return
			var z := horde.spawn("brute", p, city.nav, Zombie.CHASE)
			if z and what == "brute_fuse":
				z.has_fuse = true
				var marker := Node3D.new()
				var model := Pickups.fuse_model()
				model.position.y = 0.0
				marker.add_child(model)
				z.add_child(marker)
				marker.position = Vector3(0, 2.25, 0)
				z.fuse_marker = marker
				if hud:
					hud.toast("A BIG ONE HAS A FUSE")
		"pack":
			if hud:
				hud.banner("HORDE", "They're coming", 2.0)
			Sfx.play_ui("vo_war_look_out", -2.0)
			for k in int(9 * _crowd_scale()):
				var p2 := horde.find_spot(sp, 26.0, 36.0)
				if p2 != Vector3.INF:
					horde.spawn("runner" if k % 2 == 0 else "walker", p2, city.nav, Zombie.CHASE)

# ---- Shooting ----

func fire(s: Survivor) -> void:
	var w := s.weapon
	var origin := s.muzzle_position()
	var dir := s.facing
	var reach := float(w["range"])
	if bool(Game.settings.get("aim_assist", true)):
		dir = horde.assist(origin, dir, reach, 9.0)
	var dmg := s.damage()
	var knock := float(w["knock"])
	var space := get_world_3d().direct_space_state
	var landed := 0
	for k in int(w["pellets"]):
		var spread := deg_to_rad(float(w["spread"])) * (rng.randf() - 0.5)
		var d := dir.rotated(Vector3.UP, spread)
		var q := PhysicsRayQueryParameters3D.create(origin, origin + d * reach, 1)
		var wall := space.intersect_ray(q)
		var limit := reach
		if not wall.is_empty():
			limit = origin.distance_to(wall["position"])
		var barrel := pickups.barrel_along(origin, d, limit)
		var stop := limit
		if not barrel.is_empty():
			stop = float(barrel[0])
		var pierce := int(w["pierce"]) + s.stacks("piercing")
		for h: Array in horde.along(origin, d, stop):
			var z: Zombie = h[1]
			var killed := z.hit(dmg, d, knock, s.weapon_id)
			last_hit_time = Time.get_ticks_msec() / 1000.0
			last_hit_pos = z.global_position + Vector3(0, 1.1 * z.size if z.kind != "crawler" else 0.35, 0)
			last_hit_killed = killed
			fx.blood(z.global_position + Vector3(0, 1.2 * z.size if z.kind != "crawler" else 0.35, 0), d, 1.0 if not killed else 1.8)
			landed += 1
			if killed:
				horde.killed(z, d)
			if pierce <= 0:
				stop = float(h[0])
				barrel = []
				break
			pierce -= 1
		if not barrel.is_empty() and float(barrel[0]) <= stop + 0.01:
			pickups.explode(barrel[1])
		fx.tracer(origin, origin + d * stop)
		if not wall.is_empty() and stop >= limit - 0.01:
			fx.sparks(wall["position"], wall["normal"])
	s.landed_hits(landed)
	fx.muzzle(origin, dir, 1.0 if int(w["pellets"]) == 1 else 1.6)
	Sfx.play_ui(String(w["sound"]), -3.0, randf_range(0.95, 1.05))
	cam.shake(float(w["shake"]))
	horde.alert(origin, 30.0)

# ---- Kills, experience and cards ----

func on_kill(z: Zombie, _dir: Vector3) -> void:
	if survivor == null:
		return
	kills += 1
	streak += 1
	streak_timer = 2.6
	best_streak = maxi(best_streak, streak)
	var by := z.killed_by if z.killed_by != "" else "other"
	kills_by_weapon[by] = int(kills_by_weapon.get(by, 0)) + 1
	var gain := int(z.info["xp"])
	var bonus := 1.0 + 0.3 * survivor.stacks("blood_money")
	add_xp(int(ceil(gain * bonus)))
	var ground := z.global_position
	ground.y = z.ground_y
	fx.blood_pool(ground, z.size)
	Sfx.play("thud", z.global_position, -8.0, randf_range(0.8, 1.0), 0.05)
	if z.has_fuse:
		z.has_fuse = false
		if z.fuse_marker:
			z.fuse_marker.queue_free()
			z.fuse_marker = null
		pickups.add_fuse(ground)
	elif phase != DEAD and phase != OUT:
		var r := rng.randf()
		if r < 0.008:
			pickups.add_kit(ground, false)
		elif r < 0.05 and survivor.stacks("vampire") == 0:
			pickups.add_kit(ground, true)
	# Firebug: the kill can set the ones close by alight
	var firebug := survivor.stacks("firebug")
	if firebug > 0 and rng.randf() < 0.22 * firebug:
		for o in horde.active:
			if o.alive and o.global_position.distance_to(z.global_position) < 3.2:
				o.ignite(3.0)
	if streak > 0 and streak % 10 == 0 and hud:
		hud.toast("%d KILL STREAK" % streak)

func add_xp(amount: int) -> void:
	xp += amount
	while xp >= Data.xp_for(level):
		xp -= Data.xp_for(level)
		level += 1
		pending_levels += 1
		rerolls += 1 + survivor.stacks("lucky")
		Sfx.play_ui("vo_level_up", -2.0)

func _offer_cards() -> void:
	get_tree().paused = true
	hud.show_cards(card_choices(), rerolls)

## Three different cards the survivor can take now.
func card_choices() -> Array[String]:
	var pool: Array[String] = []
	var weights: Array[float] = []
	for id: String in Data.PERKS:
		var info: Dictionary = Data.PERKS[id]
		if not Game.is_unlocked(id):
			continue
		var w := 1.0
		match String(info["kind"]):
			"weapon":
				if String(info["weapon"]) == survivor.weapon_id:
					continue
				w = 0.55
			"now":
				if id == "gear" and (fuses >= Data.FUSES_NEEDED or phase >= RIDE):
					continue
				w = 0.35
			_:
				if survivor.stacks(id) >= int(info["max"]):
					continue
		pool.append(id)
		weights.append(w)
	var out: Array[String] = []
	while out.size() < 3 and not pool.is_empty():
		var total := 0.0
		for w2 in weights:
			total += w2
		var r := rng.randf() * total
		var pick := 0
		for i in weights.size():
			r -= weights[i]
			if r <= 0.0:
				pick = i
				break
		out.append(pool[pick])
		pool.remove_at(pick)
		weights.remove_at(pick)
	return out

## The player picked a card.
func take_card(id: String) -> void:
	if Data.PERKS[id]["kind"] == "now" and id == "gear":
		on_fuse(survivor.global_position, true)
	else:
		survivor.add_perk(id)
	pending_levels = maxi(0, pending_levels - 1)
	Sfx.play_ui("ui_confirmation_001", -3.0)
	if pending_levels > 0:
		hud.show_cards(card_choices(), rerolls)
	else:
		get_tree().paused = false

func reroll() -> Array[String]:
	if rerolls <= 0:
		return []
	rerolls -= 1
	Sfx.play_ui("ui_switch_002", -4.0)
	return card_choices()

# ---- Fuses and the tower ----

func on_fuse(where: Vector3, from_card := false) -> void:
	fuses += 1
	Sfx.play_ui("fx_coin01", -2.0)
	Sfx.play_ui("jingle_steel06", -6.0)
	if hud:
		if fuses >= Data.FUSES_NEEDED:
			hud.banner("ALL FUSES", "Get to the tower", 2.6)
			Sfx.play_ui("vo_objective_achieved", -2.0)
		else:
			hud.toast("FUSE %d/%d" % [fuses, Data.FUSES_NEEDED])
	if not from_card and phase == CITY:
		horde.ambush(where, 3 + mini(3, night_no / 2))

## Where the arrow on screen points: the nearest fuse (or big one carrying one), the tower, the pad.
func objective() -> Dictionary:
	if survivor == null:
		return {}
	var sp := survivor.global_position
	match phase:
		CITY, INTRO:
			if fuses >= Data.FUSES_NEEDED:
				return {"pos": city.tower_door, "label": "TOWER"}
			var best := Vector3.INF
			var best_d := INF
			for it: Dictionary in pickups.fuses_left():
				var p: Vector3 = (it["node"] as Node3D).global_position
				var d := p.distance_to(sp)
				if d < best_d:
					best_d = d
					best = p
			for z in horde.active:
				if z.has_fuse and z.alive:
					var d2 := z.global_position.distance_to(sp)
					if d2 < best_d:
						best_d = d2
						best = z.global_position
			if best != Vector3.INF:
				return {"pos": best, "label": "FUSE"}
			return {"pos": city.tower_door, "label": "TOWER"}
		POWER:
			return {"pos": city.tower_door, "label": "LIFT"}
		EXTRACT:
			return {"pos": city.helipad, "label": "CHOPPER"}
	return {}

func _tower_door(delta: float) -> void:
	var sp := survivor.global_position
	var d := Vector2(sp.x - city.tower_door.x, sp.z - city.tower_door.z).length()
	if phase == CITY:
		if d < 4.0:
			if fuses >= Data.FUSES_NEEDED:
				phase = POWER
				phase_time = 0.0
				power = 0.0
				time_bonus_seconds = time_left
				Sfx.play_ui("vo_hurry_up", -2.0)
				Sfx.play("metal", city.tower_door, 0.0, 0.7)
				if hud:
					hud.banner("RESTORING POWER", "Hold them off", 2.2)
			elif _door_hint_cool <= 0.0 and hud:
				_door_hint_cool = 6.0
				hud.toast("THE LIFT NEEDS %d FUSES (%d/%d)" % [Data.FUSES_NEEDED, fuses, Data.FUSES_NEEDED])
				Sfx.play_ui("ui_error_004", -6.0)
	elif phase == POWER:
		if d < 7.0:
			power = minf(1.0, power + delta / POWER_SECONDS)
		if power >= 1.0 and not survivor.dead:
			_ride_up()

func _ride_up() -> void:
	phase = RIDE
	phase_time = 0.0
	spawning = false
	survivor.controllable = false
	survivor.sprinting = false
	Sfx.play("elevator_ding", city.tower_door, 2.0)
	if hud:
		hud.fade(true, 0.7)
	await get_tree().create_timer(0.9, false).timeout
	if survivor.dead:
		return
	horde.clear_all()
	horde.city_mode = false
	survivor.global_position = city.roof_arrival
	survivor.ground_y = city.roof_y + 0.02
	survivor.velocity = Vector3.ZERO
	survivor.facing = Vector3(0, 0, 1)
	cam.roof = true
	cam.snap(survivor.global_position)
	city.roof_nav.update(survivor.global_position, true)
	roof_left = Data.ROOF_SECONDS
	Sfx.music("roof")
	Sfx.play("elevator_ding", city.roof_arrival, 2.0)
	if hud:
		hud.fade(false, 0.7)
		hud.banner("THE ROOF", "Hold out until the helicopter comes", 3.0)
	await get_tree().create_timer(1.0, false).timeout
	if survivor.dead:
		return
	phase = ROOF
	phase_time = 0.0
	survivor.controllable = true
	spawning = true

func _extraction(delta: float) -> void:
	if phase == ROOF:
		if roof_left <= 32.0 and heli.state == Heli.AWAY:
			heli.call_in(city.helipad, roof_left)
			if hud:
				hud.banner("EXTRACTION INBOUND", "", 2.4)
			Sfx.play_ui("vo_final_round", -2.0)
		if roof_left <= 0.0:
			phase = EXTRACT
			phase_time = 0.0
			if heli.state == Heli.AWAY:
				heli.land_now()
			if hud:
				hud.banner("GET TO THE CHOPPER", "", 2.4)
			Sfx.play_ui("vo_go", 0.0)
	elif phase == EXTRACT:
		var sp := survivor.global_position
		var d := Vector2(sp.x - city.helipad.x, sp.z - city.helipad.z).length()
		if _boarding > 0.0:
			_boarding += delta
			if _boarding > 1.0 and heli.state == Heli.WAITING:
				heli.lift_off()
			if _boarding > 4.5:
				_finish(true, "")
			return
		if heli.landed() and d < PAD_RADIUS and not survivor.dead:
			_boarding = 0.01
			extracted = true
			spawning = false
			survivor.controllable = false
			survivor.visible = false
			survivor.collision_layer = 0
			Sfx.play_ui("vo_mission_completed", 0.0)
			# (the dead on the roof fall away as it lifts)
			for z in horde.active:
				if z.alive:
					z.hit(9999.0, Vector3.ZERO, 0.0, "other")

func _on_died() -> void:
	if phase == OUT or phase == DEAD:
		return
	phase = DEAD
	phase_time = 0.0
	spawning = false
	Sfx.play_ui("vo_mission_failed", 0.0)
	await get_tree().create_timer(2.6, false).timeout
	_finish(false, "You were killed.")

func _finish(got_out: bool, reason: String) -> void:
	if phase == OUT:
		return
	var was := phase
	phase = OUT
	spawning = false
	Game.clear_run()
	if survivor:
		survivor.controllable = false
	var seconds_left := time_bonus_seconds if got_out else 0.0
	var score := Data.score(kills, level, fuses, got_out, seconds_left, best_streak)
	var total := int(score["total"])
	if nightmare:
		total = int(total * 1.5)
	var best_weapon := "pistol"
	var best_count := -1
	for w: String in kills_by_weapon:
		if Data.WEAPONS.has(w) and int(kills_by_weapon[w]) > best_count:
			best_count = int(kills_by_weapon[w])
			best_weapon = w
	var night_was := night_no
	var unlocks := Game.record_run(total, level, kills, got_out)
	result = {"extracted": got_out, "reason": reason, "night": night_was, "level": level, "time": elapsed,
		"fuses": fuses, "kills": kills, "streak": best_streak, "weapon": Data.WEAPONS[best_weapon]["name"],
		"base": int(score["base"]), "extraction": int(score["extraction"]), "time_bonus": int(score["time"]),
		"total": total, "nightmare": nightmare, "unlocks": unlocks, "phase": was}
	finished.emit(result)
