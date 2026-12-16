class_name World
extends Node3D
## The world of Ashenreach: the land and its forest, the abandoned village, the graveyard, the ruined keep and the
## hidden grove; the light (day and night, fog, rain); everything that can be fought, found, read or rested at;
## and the rules that bind them: death and waking, resting, the boss fight.

var terrain: Terrain
var forest: Forest
var fx: Fx
var player: Player
var cam: CameraRig
var hud: Node
var boss: Boss
var gate: FogGate
var stain: EmberStain = null
var sun: DirectionalLight3D
var moon: DirectionalLight3D
var env: Environment
var sky_mat: ProceduralSkyMaterial
var rain_fx: GPUParticles3D
var enemies: Array = []
var interactables: Array = []
var shrines := {}
## Where each enemy stands when the world is fresh: rebuilt from this on resting.
var spawns: Array = []
var time_of_day := 0.30
var day_length := 900.0
var raining := 0.0
var _rain_timer := 240.0
var _rain_want := 0.0
var _active_t := 0.0
var _save_t := -1.0
var _zone := ""
var boss_fight := false
var ready_done := false
## For tests: hold the clock still.
var freeze_time := false

## The level places (x, z, radius, ground, height offset).
const GLADE := Vector2(-118.0, 130.0)
const VILLAGE := Vector2(-18.0, 16.0)
const GRAVEYARD := Vector2(62.0, -30.0)
const KEEP := Vector2(36.0, -142.0)
const KEEP_GATE := Vector2(36.0, -114.0)
const GROVE := Vector2(140.0, 46.0)
const CLEARING := Vector2(-74.0, 96.0)
const HILL := Vector2(104.0, 118.0)
## The village's buildings round its square: [model, angle (degrees, from the square's middle), distance].
## (Gaps are left where the roads come in.)
const VILLAGE_BUILDINGS := [
	["House_2", 180.0, 29.0], ["House_1", -145.0, 29.0], ["Inn", -100.0, 31.0], ["Mill", -60.0, 31.0],
	["House_4", 6.0, 29.0], ["Blacksmith", 82.0, 29.0], ["Bell_Tower", 158.0, 30.0], ["House_3", 108.0, 31.0],
]

## A point [r] metres from the village's middle, at [deg] (0 east, 90 south).
static func village_at(deg: float, r: float) -> Vector2:
	return VILLAGE + Vector2(cos(deg_to_rad(deg)), sin(deg_to_rad(deg))) * r

func _ready() -> void:
	build()

func build() -> void:
	fx = Fx.new()
	fx.name = "Fx"
	add_child(fx)
	_build_light()
	_build_land()
	_build_places()
	forest = Forest.new()
	forest.name = "Forest"
	add_child(forest)
	forest.build(self)
	_build_player()
	_spawn_enemies()
	_build_boss()
	_build_rain()
	apply_graphics()
	GameState.settings_changed.connect(apply_graphics)
	ready_done = true

# ---- Light, sky and fog ----

func _build_light() -> void:
	env = Environment.new()
	env.background_mode = Environment.BG_SKY
	var sky := Sky.new()
	sky_mat = ProceduralSkyMaterial.new()
	sky_mat.sky_top_color = Color(0.2, 0.24, 0.32)
	sky_mat.sky_horizon_color = Color(0.55, 0.52, 0.5)
	sky_mat.ground_horizon_color = Color(0.3, 0.3, 0.3)
	sky_mat.ground_bottom_color = Color(0.1, 0.1, 0.1)
	sky_mat.sun_angle_max = 20.0
	sky.sky_material = sky_mat
	env.sky = sky
	env.ambient_light_source = Environment.AMBIENT_SOURCE_SKY
	env.ambient_light_energy = 0.7
	env.tonemap_mode = Environment.TONE_MAPPER_FILMIC
	env.tonemap_exposure = 1.05
	env.fog_enabled = true
	env.fog_light_color = Color(0.5, 0.53, 0.58)
	env.fog_density = 0.012
	env.fog_sky_affect = 0.6
	env.fog_aerial_perspective = 0.4
	env.glow_enabled = true
	env.glow_intensity = 0.7
	env.glow_bloom = 0.08
	env.glow_hdr_threshold = 1.1
	env.adjustment_enabled = true
	env.adjustment_saturation = 0.85
	env.adjustment_contrast = 1.08
	var we := WorldEnvironment.new()
	we.environment = env
	add_child(we)
	sun = DirectionalLight3D.new()
	sun.name = "Sun"
	sun.shadow_enabled = true
	sun.directional_shadow_mode = DirectionalLight3D.SHADOW_PARALLEL_2_SPLITS
	sun.directional_shadow_max_distance = 45.0
	sun.light_color = Color(1.0, 0.88, 0.72)
	add_child(sun)
	moon = DirectionalLight3D.new()
	moon.name = "Moon"
	moon.light_color = Color(0.55, 0.65, 0.9)
	moon.shadow_enabled = false
	add_child(moon)
	_update_light(0.0)

func _update_light(delta: float) -> void:
	if not freeze_time:
		time_of_day = fposmod(time_of_day + delta / day_length, 1.0)
	# 0.25 sunrise, 0.5 noon, 0.75 sunset
	var a := (time_of_day - 0.25) * TAU
	var elev := sin(a)
	sun.rotation = Vector3(-maxf(asin(clampf(elev, -1.0, 1.0)), 0.06), deg_to_rad(-40.0) + a * 0.5, 0.0)
	var day := smoothstep(-0.12, 0.25, elev)
	var dusk := (1.0 - absf(elev) * 3.0) if absf(elev) < 0.33 else 0.0
	sun.light_energy = day * 1.25
	sun.visible = day > 0.01
	sun.light_color = Color(1.0, 0.86, 0.7).lerp(Color(1.0, 0.55, 0.3), clampf(dusk, 0.0, 1.0))
	moon.rotation = Vector3(deg_to_rad(-50.0), deg_to_rad(140.0), 0.0)
	moon.light_energy = (1.0 - day) * 0.62
	moon.visible = day < 0.99
	var night := 1.0 - day
	sky_mat.sky_top_color = Color(0.22, 0.27, 0.36).lerp(Color(0.05, 0.07, 0.14), night)
	var horizon := Color(0.58, 0.55, 0.52).lerp(Color(0.85, 0.48, 0.3), clampf(dusk, 0.0, 1.0) * 0.8)
	sky_mat.sky_horizon_color = horizon.lerp(Color(0.12, 0.14, 0.22), night)
	var fog_col := Color(0.52, 0.55, 0.6).lerp(Color(0.62, 0.45, 0.38), clampf(dusk, 0.0, 1.0) * 0.6).lerp(Color(0.08, 0.1, 0.16), night)
	env.fog_light_color = fog_col.lerp(Color(0.35, 0.38, 0.42), raining * 0.5)
	# (night is dark, but a moonlit dark you can still fight in)
	env.ambient_light_energy = lerpf(0.75, 1.1, night) * (1.0 - raining * 0.2)
	env.fog_density = _fog_base * (1.0 + raining * 0.9 + night * 0.35)

var _fog_base := 0.012

func is_night() -> bool:
	return sin((time_of_day - 0.25) * TAU) < -0.05

# ---- The land and its places ----

func _build_land() -> void:
	terrain = Terrain.new()
	terrain.name = "Terrain"
	terrain.flats = [
		[GLADE.x, GLADE.y, 15.0, "", 0.0],
		[VILLAGE.x, VILLAGE.y, 34.0, "stone", 0.0],
		[GRAVEYARD.x, GRAVEYARD.y, 30.0, "", 0.0],
		[KEEP.x, KEEP.y, 27.0, "stone", 1.0],
		[KEEP_GATE.x, KEEP_GATE.y, 9.0, "stone", 0.0],
		[GROVE.x, GROVE.y, 15.0, "", 0.0],
		[CLEARING.x, CLEARING.y, 10.0, "", 0.0],
		[HILL.x, HILL.y, 9.0, "", 3.0],
	]
	terrain.paths = [
		[[GLADE.x, GLADE.y], [-108.0, 112.0], [-96.0, 101.0], [-84.0, 86.0], [-66.0, 72.0], [-50.0, 58.0], [-38.0, 42.0], [VILLAGE.x - 8.0, VILLAGE.y + 12.0], [VILLAGE.x, VILLAGE.y]],
		[[-84.0, 86.0], [-78.0, 92.0], [CLEARING.x, CLEARING.y]],
		[[VILLAGE.x, VILLAGE.y], [4.0, 4.0], [22.0, -8.0], [40.0, -20.0], [GRAVEYARD.x, GRAVEYARD.y]],
		[[GRAVEYARD.x, GRAVEYARD.y], [58.0, -56.0], [50.0, -78.0], [42.0, -96.0], [KEEP_GATE.x, KEEP_GATE.y], [KEEP.x, KEEP.y]],
		[[VILLAGE.x, VILLAGE.y], [10.0, 40.0], [40.0, 70.0], [70.0, 98.0], [HILL.x, HILL.y]],
	]
	terrain.generate()
	terrain.build(load("res://shaders/ground.gdshader"))
	add_child(terrain)

func ground(x: float, z: float) -> float:
	return terrain.height_at(x, z)

func at(x: float, z: float, lift := 0.0) -> Vector3:
	return Vector3(x, terrain.height_at(x, z) + lift, z)

func surface_at(p: Vector3) -> String:
	return "stone" if terrain.stone_at(p.x, p.z) > 0.4 else "dirt"

## Shrines, pickups, notes, the fog gate (the forest builder puts up the buildings and trees around them).
func _build_places() -> void:
	_shrine("glade", "Ashen Glade", GLADE + Vector2(0.0, -4.0), Vector2(0.0, -1.0))
	_shrine("village", "Village of Wells", VILLAGE + Vector2(-6.0, 8.0), Vector2(0.6, -1.0))
	_shrine("keep", "Warden's Approach", KEEP_GATE + Vector2(5.0, 8.0), Vector2(0.0, -1.0))
	# Things to find
	_pickup("p_spiked", "shield:spiked", CLEARING + Vector2(2.0, -3.0))
	_pickup("p_axe", "weapon:axe", village_at(82.0, 21.0))
	_pickup("p_leathers", "armor:barbarian", Vector2(-50.0, -6.0))
	_pickup("p_heater", "shield:heater", GRAVEYARD + Vector2(10.0, -18.0))
	_pickup("p_flask1", "flask", GRAVEYARD + Vector2(-16.0, 10.0))
	_pickup("p_greatsword", "weapon:greatsword", GROVE + Vector2(0.0, -2.0))
	_pickup("p_hood", "armor:rogue", GROVE + Vector2(-6.0, 5.0))
	_pickup("p_embers1", "embers:400", HILL + Vector2(1.5, 2.0))
	_pickup("p_flask2", "flask", HILL + Vector2(-2.0, -1.0))
	_pickup("p_embers2", "embers:250", Vector2(-96.0, 60.0))
	# Words left behind
	_note("n_glade", "A gravestone", "Here the knights of the Vow laid down their dead, and lit a fire so they would not wake alone.\n\nThe fire still burns. Rest by it.", GLADE + Vector2(6.0, -6.0))
	_note("n_well", "Scratched into the well", "We drew water until the water drew back. Then the bell rang on its own, three nights running, and the dead in the yard sat up.\n\nGo east, to the graves, if you are brave. Go north, to the keep, if you are a fool.", VILLAGE + Vector2(2.0, -3.0))
	_note("n_graves", "A plaque", "THE WARDEN KEEPS THE GATE\nTHE GATE KEEPS THE DEAD\n\nSomeone has scratched beneath: not any more he doesn't.", GRAVEYARD + Vector2(-2.0, -20.0))
	_note("n_gate", "A broken signpost", "Ruined Keep. Turn back.\n\n(Below, in charcoal: the Warden swings wide, then brings it down. Roll toward him, not away.)", KEEP_GATE + Vector2(-5.0, 6.0))
	_note("n_grove", "A soldier's last words", "Found the old knight's greatsword in the grove, where the stones keep the dead from walking. Too heavy for me.\n\nMaybe for you.", GROVE + Vector2(5.0, 3.0))
	_note("n_hill", "Carved into the hanging tree", "From here you can see all of it: the glade, the village, the graves, and the keep, where the fog never lifts.", HILL + Vector2(3.0, -3.0))
	# The fog across the keep's gate
	gate = FogGate.new()
	gate.name = "FogGate"
	add_child(gate)
	gate.setup(self, 7.5)
	gate.global_position = at(KEEP.x, KEEP.y + 24.5)
	gate.rotation.y = 0.0
	interactables.append(gate)
	if GameState.boss_dead:
		gate.open_for_good()

func _shrine(id: String, title: String, p: Vector2, facing: Vector2) -> void:
	var s := Shrine.new()
	s.name = "Shrine_" + id
	add_child(s)
	s.global_position = at(p.x, p.y)
	s.rotation.y = atan2(facing.x, facing.y)
	s.setup(self, id, title)
	shrines[id] = s
	interactables.append(s)

func _pickup(id: String, item: String, p: Vector2) -> void:
	if GameState.taken.has(id):
		return
	var k := Pickup.new()
	k.name = "Pickup_" + id
	add_child(k)
	k.global_position = at(p.x, p.y)
	k.setup(self, id, item)
	interactables.append(k)

func _note(id: String, title: String, text: String, p: Vector2) -> void:
	var n := Note.new()
	n.name = "Note_" + id
	add_child(n)
	n.global_position = at(p.x, p.y)
	n.setup(self, id, title, text)
	interactables.append(n)

func find_interactable(p: Player) -> Node:
	var best: Node = null
	var best_d := INF
	for it in interactables:
		if it == null or not is_instance_valid(it) or not it.is_inside_tree():
			continue
		if it.interact_label() == "":
			continue
		var d: float = it.interact_pos().distance_to(p.global_position)
		if d < float(it.interact_range) and d < best_d:
			best_d = d
			best = it
	return best

# ---- The knight ----

func _build_player() -> void:
	player = Player.new()
	player.name = "Player"
	add_child(player)
	player.setup(self)
	cam = CameraRig.new()
	cam.name = "CameraRig"
	add_child(cam)
	player.cam = cam
	var s: Shrine = shrines.get(GameState.shrine, shrines["glade"])
	var w := s.wake_point()
	player.global_position = Vector3(w.x, ground(w.x, w.z) + 0.1, w.z)
	player.face_now(s.global_transform.basis.z)
	cam.setup(player)
	if not GameState.lost.is_empty():
		var lp: Array = GameState.lost.get("pos", [0, 0, 0])
		_place_stain(Vector3(float(lp[0]), float(lp[1]), float(lp[2])), int(GameState.lost.get("amount", 0)))

# ---- Enemies ----

## Where everyone stands (kind, x, z, facing in degrees, round to walk, lying in wait).
func _spawn_list() -> Array:
	var s: Array = []
	# The forest road
	s.append(["thrall", -104.0, 108.0, 30.0, [], true])
	s.append(["thrall", -92.0, 96.0, 200.0, [], false])
	s.append(["archer", -80.0, 70.0, 140.0, [], false])
	s.append(["thrall", -70.0, 79.0, 90.0, [[-70.0, 79.0], [-60.0, 66.0], [-74.0, 64.0]], false])
	s.append(["knight", -52.0, 56.0, 135.0, [], false])
	s.append(["thrall", -44.0, 46.0, 180.0, [], true])
	# The side clearing (spiked shield)
	s.append(["archer", CLEARING.x - 6.0, CLEARING.y - 7.0, 90.0, [], false])
	s.append(["archer", CLEARING.x + 7.0, CLEARING.y - 5.0, 230.0, [], false])
	s.append(["thrall", CLEARING.x, CLEARING.y + 4.0, 160.0, [], true])
	# The village
	s.append(["knight", VILLAGE.x - 10.0, VILLAGE.y + 15.0, 160.0, [[VILLAGE.x - 10.0, VILLAGE.y + 15.0], [VILLAGE.x + 10.0, VILLAGE.y + 16.0], [VILLAGE.x + 8.0, VILLAGE.y - 4.0]], false])
	s.append(["knight", VILLAGE.x + 14.0, VILLAGE.y - 2.0, 270.0, [], false])
	s.append(["thrall", VILLAGE.x - 4.0, VILLAGE.y - 14.0, 0.0, [], false])
	s.append(["thrall", VILLAGE.x + 6.0, VILLAGE.y + 8.0, 45.0, [], true])
	s.append(["thrall", VILLAGE.x - 20.0, VILLAGE.y - 6.0, 300.0, [], false])
	s.append(["archer", VILLAGE.x + 14.0, VILLAGE.y - 14.0, 200.0, [], false])
	s.append(["archer", VILLAGE.x - 19.0, VILLAGE.y + 4.0, 80.0, [], false])
	var bp := village_at(70.0, 19.0)
	s.append(["brute", bp.x, bp.y, 200.0, [], false])
	# The graveyard: the dead lie waiting in the graves
	s.append(["thrall", GRAVEYARD.x - 8.0, GRAVEYARD.y - 6.0, 0.0, [], true])
	s.append(["thrall", GRAVEYARD.x + 6.0, GRAVEYARD.y - 2.0, 90.0, [], true])
	s.append(["thrall", GRAVEYARD.x - 2.0, GRAVEYARD.y + 8.0, 200.0, [], true])
	s.append(["thrall", GRAVEYARD.x + 12.0, GRAVEYARD.y + 10.0, 270.0, [], true])
	s.append(["knight", GRAVEYARD.x - 12.0, GRAVEYARD.y + 14.0, 200.0, [[GRAVEYARD.x - 12.0, GRAVEYARD.y + 14.0], [GRAVEYARD.x + 14.0, GRAVEYARD.y + 16.0]], false])
	s.append(["knight", GRAVEYARD.x + 4.0, GRAVEYARD.y - 16.0, 180.0, [], false])
	s.append(["brute", GRAVEYARD.x + 8.0, GRAVEYARD.y - 22.0, 160.0, [], false])
	s.append(["archer", GRAVEYARD.x + 18.0, GRAVEYARD.y - 8.0, 240.0, [], false])
	# The road to the keep
	s.append(["knight", 52.0, -72.0, 20.0, [], false])
	s.append(["archer", 60.0, -86.0, 330.0, [], false])
	s.append(["knight", KEEP_GATE.x - 4.0, KEEP_GATE.y + 14.0, 0.0, [], false])
	# The hidden grove
	s.append(["brute", GROVE.x + 4.0, GROVE.y - 6.0, 200.0, [], false])
	s.append(["thrall", GROVE.x - 7.0, GROVE.y, 90.0, [], true])
	s.append(["thrall", GROVE.x + 8.0, GROVE.y + 6.0, 270.0, [], true])
	# The hill
	s.append(["archer", HILL.x - 6.0, HILL.y + 6.0, 200.0, [], false])
	s.append(["thrall", HILL.x - 12.0, HILL.y - 4.0, 120.0, [], false])
	return s

func _spawn_enemies() -> void:
	spawns = _spawn_list()
	for e in enemies:
		if is_instance_valid(e) and not (e is Boss):
			e.queue_free()
	enemies = enemies.filter(func(e): return is_instance_valid(e) and e is Boss)
	for i in spawns.size():
		var sp: Array = spawns[i]
		var en := Enemy.new()
		en.name = "Enemy_%d_%s" % [i, sp[0]]
		add_child(en)
		var route: Array = []
		for pt in sp[4]:
			route.append(at(float(pt[0]), float(pt[1]), 0.05))
		var spot := forest.clear_spot(at(float(sp[1]), float(sp[2]), 0.05))
		for r in route.size():
			route[r] = forest.clear_spot(route[r])
		en.setup(self, str(sp[0]), spot, deg_to_rad(float(sp[3])), route, bool(sp[5]))
		en.spawn_id = "s%d" % i
		en.player = player
		enemies.append(en)

## Puts back everyone who fell (on resting at a shrine).
func respawn_enemies() -> void:
	_spawn_enemies()

func _build_boss() -> void:
	if GameState.boss_dead:
		return
	boss = Boss.new()
	boss.name = "Boss"
	add_child(boss)
	var c := at(KEEP.x, KEEP.y)
	boss.setup_boss(self, forest.clear_spot(at(KEEP.x, KEEP.y - 6.0, 0.1), 1.4), 0.0, c, 24.0)
	boss.player = player
	boss.rotation.y = PI
	boss.defeated.connect(_on_boss_defeated)
	boss.phase_changed.connect(func(_p): banner("", "The Warden's axe catches fire."))
	enemies.append(boss)

func enemies_near(p: Vector3, r: float) -> Array:
	var out: Array = []
	for e in enemies:
		if is_instance_valid(e) and not e.dead and e.global_position.distance_to(p) < r + e.radius:
			out.append(e)
	return out

func nearest_enemy(p: Vector3, r: float, _from: Node = null) -> Actor:
	var best: Actor = null
	var bd := r
	for e in enemies:
		if is_instance_valid(e) and not e.dead:
			var d: float = e.global_position.distance_to(p)
			if d < bd:
				bd = d
				best = e
	return best

func has_line_of_sight(a: Vector3, b: Vector3) -> bool:
	var q := PhysicsRayQueryParameters3D.create(a, b, 1)
	return get_world_3d().direct_space_state.intersect_ray(q).is_empty()

## Steers [who] heading along [dir] round trees and walls, and apart from its fellows.
func steer(who: Actor, dir: Vector3) -> Vector3:
	var space := get_world_3d().direct_space_state
	var from := who.global_position + Vector3.UP * 0.8
	var out := dir
	var q := PhysicsRayQueryParameters3D.create(from, from + dir * 2.2, 1 | 16)
	if not space.intersect_ray(q).is_empty():
		for ang in [0.7, -0.7, 1.3, -1.3]:
			var d2 := dir.rotated(Vector3.UP, ang)
			q = PhysicsRayQueryParameters3D.create(from, from + d2 * 2.2, 1 | 16)
			if space.intersect_ray(q).is_empty():
				out = d2
				break
	var push := Vector3.ZERO
	for e in enemies:
		if e == who or not is_instance_valid(e) or e.dead:
			continue
		var off: Vector3 = who.global_position - e.global_position
		off.y = 0.0
		var d := off.length()
		var keep: float = who.radius + e.radius + 0.6
		if d < keep and d > 0.01:
			push += off / d * (keep - d) / keep
	return (out + push * 1.5).normalized()

# ---- Things happening ----

func on_player_attack(p: Player, kind: String) -> void:
	for e in enemies_near(p.global_position, 5.0):
		if e.has_method("see_attack"):
			e.see_attack(p, kind == "heavy")

func on_enemy_died(e: Enemy) -> void:
	var n := int(e.cfg["embers"])
	GameState.add_embers(n)
	GameState.kills += 1
	Sfx.play("ember", e.chest(), -4.0)
	if hud:
		hud.ember_gain(n)
	if player and player.lock_target == e:
		player.lock_target = null
		# (onto the next foe, as these games do)
		player.toggle_lock()

func _on_boss_defeated() -> void:
	GameState.boss_dead = true
	boss_fight = false
	gate.open_for_good()
	Sfx.music("ruins")
	banner("ENEMY FELLED", "The Hollow Warden")
	if hud:
		hud.boss_bar(null)
	save_soon(3.0)

func on_player_died(p: Player) -> void:
	GameState.deaths += 1
	# The embers you carried stay where you fell (any left from before are lost)
	if stain and is_instance_valid(stain):
		stain.queue_free()
		stain = null
	GameState.lost = {}
	if GameState.embers > 0:
		var pos := p.global_position + Vector3.UP * 0.1
		GameState.lost = {"pos": [pos.x, pos.y, pos.z], "amount": GameState.embers}
		GameState.embers = 0
	GameState.changed.emit()
	if hud:
		hud.you_died()
	get_tree().create_timer(3.6).timeout.connect(_wake_after_death)

func _wake_after_death() -> void:
	if boss_fight:
		_end_boss_fight_lost()
	var s: Shrine = shrines.get(GameState.shrine, shrines["glade"])
	var w := s.wake_point()
	player.revive(Vector3(w.x, ground(w.x, w.z) + 0.1, w.z), s.global_transform.basis.z)
	cam.snap_behind()
	respawn_enemies()
	if not GameState.lost.is_empty():
		var lp: Array = GameState.lost["pos"]
		_place_stain(Vector3(float(lp[0]), float(lp[1]), float(lp[2])), int(GameState.lost["amount"]))
	if hud:
		hud.woke()
	save_soon(0.5)

func _place_stain(pos: Vector3, amount: int) -> void:
	if amount <= 0:
		return
	stain = EmberStain.new()
	stain.name = "EmberStain"
	add_child(stain)
	stain.global_position = pos
	stain.setup(self, amount)
	interactables.append(stain)

## Resting at [s]: healed, flasks refilled, the dead back at their posts, and the shrine menu.
func rest_at(s: Shrine, p: Player) -> void:
	GameState.shrine = s.id
	p.sit_down()
	p.refill()
	respawn_enemies()
	Sfx.play("rest", s.global_position, -2.0)
	if hud:
		hud.open_rest(s)
	save_soon(0.2)

## From one kindled shrine to another (from the rest menu).
func travel_to(s: Shrine) -> void:
	GameState.shrine = s.id
	var w := s.wake_point()
	player.global_position = Vector3(w.x, ground(w.x, w.z) + 0.1, w.z)
	player.face_now(s.global_transform.basis.z)
	player.velocity = Vector3.ZERO
	player.stand_up()
	cam.snap_behind()
	respawn_enemies()
	save_soon(0.5)

func leave_rest() -> void:
	player.equip_all()
	player.refill()
	player.stand_up()

# ---- The boss ----

func enter_boss_arena() -> void:
	if boss == null or boss.dead:
		return
	boss_fight = true
	boss.begin_fight()
	Sfx.music("boss")
	if hud:
		hud.boss_bar(boss)

func _end_boss_fight_lost() -> void:
	boss_fight = false
	gate.sealed = false
	if hud:
		hud.boss_bar(null)
	# The Warden returns to its throne, whole
	if boss and is_instance_valid(boss):
		boss.queue_free()
		enemies.erase(boss)
	boss = null
	_build_boss()

## The dead rise around [around] (the Warden's call).
func summon_thralls(around: Actor, n: int) -> void:
	for i in n:
		var a := around.rotation.y + PI * 0.5 + i * PI
		var p := around.global_position + Vector3(sin(a), 0.0, cos(a)) * 4.0
		var en := Enemy.new()
		en.name = "Summoned_%d" % i
		add_child(en)
		en.setup(self, "thrall", at(p.x, p.z, 0.05), a, [], false)
		en.player = player
		en.alert()
		en.state = "waking"
		en.state_t = 0.0
		en.rig.play("Spawn_Ground_Skeletons", 0.0, 1.4, true)
		enemies.append(en)
		fx.dust(en.global_position, 2.0)

func fire_bolt(shooter: Actor, from: Vector3, target: Actor, dmg: float) -> void:
	var b := Bolt.new()
	b.name = "Bolt"
	add_child(b)
	b.launch(self, from, target, dmg, shooter)
	Sfx.play("swing", from, -6.0, 1.6)

## The ground struck at [pos]: everyone (but [source]) within [radius] is hit (rolling saves you).
func shockwave(source: Actor, pos: Vector3, radius: float, dmg: float, push_only := false) -> void:
	fx.ring(pos, radius, Color(1.0, 0.55, 0.25) if not push_only else Color(0.9, 0.9, 1.0))
	Sfx.play("swing_heavy", pos, 2.0, 0.6)
	if cam and player.global_position.distance_to(pos) < radius * 2.5:
		cam.shake(0.45)
	if player and not player.dead and player != source:
		var d := Vector2(player.global_position.x - pos.x, player.global_position.z - pos.z).length()
		if d < radius and absf(player.global_position.y - pos.y) < 2.0:
			player.take_hit({"damage": dmg, "poise": 45.0, "from": source, "pos": pos, "kind": "shock", "parryable": false})

# ---- Effects (called by actors) ----

func fx_sparks(pos: Vector3, color: Color, n: int) -> void:
	fx.sparks(pos, color, n)

func fx_bone(pos: Vector3, from: Vector3) -> void:
	fx.bone(pos, from)

func fx_blood(pos: Vector3, from: Vector3) -> void:
	fx.blood(pos, from)

func fx_heal(p: Actor) -> void:
	fx.heal(p.chest())

func banner(title: String, sub: String) -> void:
	if hud:
		hud.banner(title, sub)

func say_near(text: String) -> void:
	if hud:
		hud.toast(text)

func show_note(title: String, text: String) -> void:
	if hud:
		hud.show_note(title, text)

func save_soon(after := 1.0) -> void:
	_save_t = after

# ---- Rain ----

func _build_rain() -> void:
	rain_fx = GPUParticles3D.new()
	rain_fx.amount = 900
	rain_fx.lifetime = 1.0
	rain_fx.visibility_aabb = AABB(Vector3(-20, -20, -20), Vector3(40, 40, 40))
	var pm := ParticleProcessMaterial.new()
	pm.emission_shape = ParticleProcessMaterial.EMISSION_SHAPE_BOX
	pm.emission_box_extents = Vector3(16.0, 0.5, 16.0)
	pm.direction = Vector3(0.1, -1.0, 0.05)
	pm.spread = 3.0
	pm.initial_velocity_min = 16.0
	pm.initial_velocity_max = 20.0
	pm.gravity = Vector3(0, -9.8, 0)
	rain_fx.process_material = pm
	var streak := QuadMesh.new()
	streak.size = Vector2(0.02, 0.45)
	var m := StandardMaterial3D.new()
	m.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	m.albedo_color = Color(0.7, 0.75, 0.85, 0.35)
	m.billboard_mode = BaseMaterial3D.BILLBOARD_FIXED_Y
	streak.material = m
	rain_fx.draw_pass_1 = streak
	rain_fx.emitting = false
	add_child(rain_fx)

func set_rain(amount: float) -> void:
	_rain_want = amount

# ---- Each frame ----

func _process(delta: float) -> void:
	if not ready_done:
		return
	_update_light(delta)
	# Rain comes and goes
	if not freeze_time:
		_rain_timer -= delta
		if _rain_timer <= 0.0:
			_rain_timer = randf_range(150.0, 360.0)
			_rain_want = 0.0 if raining > 0.5 else (1.0 if randf() < 0.45 else 0.0)
	raining = move_toward(raining, _rain_want, delta * 0.08)
	rain_fx.emitting = raining > 0.05
	rain_fx.amount_ratio = clampf(raining, 0.05, 1.0)
	if player:
		rain_fx.global_position = player.global_position + Vector3.UP * 12.0
	Sfx.rain(raining)
	terrain.material.set_shader_parameter("wet", raining)
	# Only those near the knight think and are drawn
	_active_t -= delta
	if _active_t <= 0.0 and player:
		_active_t = 0.4
		for e in enemies:
			if not is_instance_valid(e):
				continue
			var near: bool = e.global_position.distance_to(player.global_position) < 75.0 or e.alerted
			e.set_physics_process(near)
			e.visible = near or e.global_position.distance_to(player.global_position) < 110.0
		enemies = enemies.filter(func(e): return is_instance_valid(e))
		_music_zone()
	if _save_t > 0.0:
		_save_t -= delta
		if _save_t <= 0.0 and player and not player.dead:
			GameState.save_game()

func _music_zone() -> void:
	if boss_fight:
		return
	var p := Vector2(player.global_position.x, player.global_position.z)
	var z := "forest"
	if p.distance_to(VILLAGE) < 45.0 or p.distance_to(GRAVEYARD) < 40.0 or p.distance_to(KEEP) < 50.0:
		z = "ruins"
	if z != _zone:
		_zone = z
		Sfx.music(z)

# ---- Graphics ----

func apply_graphics() -> void:
	var g := str(GameState.settings.get("graphics", "medium"))
	var vp := get_viewport()
	match g:
		"low":
			vp.scaling_3d_scale = 0.7
			vp.msaa_3d = Viewport.MSAA_DISABLED
			sun.shadow_enabled = false
			env.glow_enabled = false
			_fog_base = 0.016
			_set_view_range(70.0)
		"medium":
			vp.scaling_3d_scale = 0.85
			vp.msaa_3d = Viewport.MSAA_DISABLED
			sun.shadow_enabled = true
			sun.directional_shadow_max_distance = 32.0
			RenderingServer.directional_shadow_atlas_set_size(2048, true)
			env.glow_enabled = true
			_fog_base = 0.012
			_set_view_range(110.0)
		_:
			vp.scaling_3d_scale = 1.0
			vp.msaa_3d = Viewport.MSAA_2X
			sun.shadow_enabled = true
			sun.directional_shadow_max_distance = 50.0
			RenderingServer.directional_shadow_atlas_set_size(4096, true)
			env.glow_enabled = true
			_fog_base = 0.0095
			_set_view_range(160.0)
	vp.scaling_3d_mode = Viewport.SCALING_3D_MODE_BILINEAR
	Engine.max_fps = 60
	if cam and cam.cam:
		cam.cam.far = _view_range + 40.0

var _view_range := 110.0

func _set_view_range(r: float) -> void:
	_view_range = r
	var f := get_node_or_null("Forest")
	if f and f.has_method("set_view_range"):
		f.set_view_range(r)
