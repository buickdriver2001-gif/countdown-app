class_name Horde
extends Node3D
## All the dead at once: a fixed pool of bodies reused as zombies fall and rise, kept apart from each other, shown
## only near the camera, and fed into the city (or up the tower's walls) by how far into the night it is.

const POOL := 54
const CELL := 1.4

var run: Run
var rng := RandomNumberGenerator.new()
var pool: Array[Zombie] = []
## Zombies in play (alive or lying dead).
var active: Array[Zombie] = []
var spawn_cool := 2.0
## How many may be up and about right now (the run sets this).
var target := 14
## Multiplies zombies' health (later nights, nightmare).
var toughness := 1.0
var damage_scale := 1.0
## The part of the world the camera sees (x, z), grown a little.
var view := Rect2()
var city_mode := true
var weights := {"walker": 1.0}
var _grid := {}

func setup(r: Run, seed_value: int) -> void:
	run = r
	rng.seed = seed_value
	for i in POOL:
		var z := Zombie.new()
		z.name = "Z%d" % i
		add_child(z)
		z.rig.player.active = false
		pool.append(z)

func alive_count() -> int:
	var n := 0
	for z in active:
		if z.alive:
			n += 1
	return n

## A free body from the pool (the longest-dead corpse if none is free).
func _take() -> Zombie:
	for z in pool:
		if not z.in_use:
			return z
	var oldest: Zombie = null
	for z in active:
		if not z.alive and (oldest == null or z.timer > oldest.timer):
			oldest = z
	if oldest:
		oldest.retire()
		active.erase(oldest)
		return oldest
	return null

func spawn(kind: String, pos: Vector3, field: Nav, state: int) -> Zombie:
	var z := _take()
	if z == null:
		return null
	z.spawn(kind, pos, field, state, rng, toughness)
	z.rig.set_shadows(String(Game.settings.get("graphics", "medium")) == "high")
	active.append(z)
	return z

func pick_kind() -> String:
	var total := 0.0
	for k: String in weights:
		total += float(weights[k])
	var r := rng.randf() * total
	for k: String in weights:
		r -= float(weights[k])
		if r <= 0.0:
			return k
	return "walker"

func _process(delta: float) -> void:
	if run == null:
		return
	var player := run.survivor
	var target_pos := player.global_position if player else Vector3.ZERO
	_separate(player)
	var i := 0
	while i < active.size():
		var z := active[i]
		if not z.in_use:
			active.remove_at(i)
			continue
		z.tick(delta, target_pos, self)
		var p := z.global_position
		z.show_in_view(view.has_point(Vector2(p.x, p.z)))
		i += 1
	if run.spawning:
		_spawning(delta, target_pos)

# ---- Keeping them apart ----

func _separate(player: Survivor) -> void:
	_grid.clear()
	for z in active:
		if not z.alive or z.state == Zombie.CLIMB:
			continue
		var k := Vector2i(int(floor(z.global_position.x / CELL)), int(floor(z.global_position.z / CELL)))
		if _grid.has(k):
			(_grid[k] as Array).append(z)
		else:
			_grid[k] = [z]
	var pp := player.global_position if player else Vector3(1e9, 0, 1e9)
	for z in active:
		z.sep = Vector3.ZERO
		if not z.alive or z.state == Zombie.CLIMB:
			continue
		var p := z.global_position
		var k := Vector2i(int(floor(p.x / CELL)), int(floor(p.z / CELL)))
		for dy in range(-1, 2):
			for dx in range(-1, 2):
				var cell: Array = _grid.get(k + Vector2i(dx, dy), [])
				for o: Zombie in cell:
					if o == z:
						continue
					var d := p - o.global_position
					d.y = 0
					var want := z.radius + o.radius
					var l := d.length()
					if l < want and l > 0.0001:
						z.sep += d / l * (want - l) * 6.0
					elif l <= 0.0001:
						z.sep += Vector3(rng.randf_range(-1, 1), 0, rng.randf_range(-1, 1))
		# The survivor and the dead shove each other; the dead give way more
		if player and not player.dead:
			var d2 := p - pp
			d2.y = 0
			var want2 := z.radius + Survivor.RADIUS
			var l2 := d2.length()
			if l2 < want2 and l2 > 0.0001 and absf(p.y - pp.y) < 1.5:
				var n := d2 / l2 * (want2 - l2)
				z.sep += n * 7.0
				player.push -= n * 0.35 * (z.size * z.size)

# ---- Spawning ----

func _spawning(delta: float, target_pos: Vector3) -> void:
	spawn_cool -= delta
	if spawn_cool > 0.0:
		return
	spawn_cool = run.spawn_interval()
	if alive_count() >= target:
		return
	if city_mode:
		var p := find_spot(target_pos, 20.0, 36.0)
		if p != Vector3.INF:
			spawn(pick_kind(), p, run.city.nav, Zombie.CHASE)
	else:
		climb_one(target_pos)

## A walkable spot out of the camera's view, [near]..[far] metres from [from], that leads to the survivor.
func find_spot(from: Vector3, near: float, far: float) -> Vector3:
	var nav := run.city.nav
	for t in 14:
		var a := rng.randf() * TAU
		var d := rng.randf_range(near, far)
		var p := from + Vector3(cos(a), 0, sin(a)) * d
		if view.grow(3.0).has_point(Vector2(p.x, p.z)):
			continue
		var c := nav.cell_of(p)
		if not nav.walkable(c):
			continue
		if nav.dist[c.y * nav.w + c.x] == -1 and d < 60.0:
			# (outside the flow field only counts if it's far off; nearby it means walled off)
			continue
		p = nav.center_of(c)
		p.y = run.city.height_at(p.x, p.z)
		return p
	return Vector3.INF

## One zombie climbs onto the roof at an edge away from the survivor.
func climb_one(target_pos: Vector3) -> void:
	var edges: Array = run.city.roof_edges
	if edges.is_empty():
		return
	for t in 8:
		var e: Array = edges[rng.randi_range(0, edges.size() - 1)]
		var inside: Vector3 = e[0]
		var out: Vector3 = e[1]
		if Vector2(inside.x - target_pos.x, inside.z - target_pos.z).length() < 5.0:
			continue
		var start := inside + out * 1.6 + Vector3(0, -1.9, 0)
		var z := spawn(pick_kind() if rng.randf() < 0.9 else "brute", start, run.city.roof_nav, Zombie.CLIMB)
		if z:
			z.ground_y = inside.y
			z.start_climb(start, inside)
		return

## Wakes up the dead within [radius] (gunshots carry).
func alert(pos: Vector3, radius: float) -> void:
	for z in active:
		if z.alive and (z.state == Zombie.IDLE or z.state == Zombie.WANDER):
			if z.global_position.distance_to(pos) < radius:
				z.set_state(Zombie.CHASE)

## A few of the dead burst out of the ground around [pos] (when a fuse is taken).
func ambush(pos: Vector3, count: int) -> void:
	var nav := run.city.nav
	for k in count:
		for t in 8:
			var a := rng.randf() * TAU
			var p := pos + Vector3(cos(a), 0, sin(a)) * rng.randf_range(5.0, 9.0)
			if nav.walkable_at(p):
				p.y = run.city.height_at(p.x, p.z)
				spawn("walker" if rng.randf() < 0.7 else "runner", p, nav, Zombie.RISE)
				break

## Sends back bodies far from the survivor (they rise again somewhere nearer).
func cull_far(from: Vector3, beyond: float) -> void:
	for z in active:
		if z.has_fuse:
			continue
		var d := z.global_position - from
		d.y = 0
		if d.length() > beyond and not view.has_point(Vector2(z.global_position.x, z.global_position.z)):
			z.retire()

func clear_all() -> void:
	for z in active:
		z.retire()
	active.clear()

# ---- Being hit ----

## Every zombie a shot from [origin] along [dir] passes through, nearest first, up to [reach]: [[t, zombie], ...].
func along(origin: Vector3, dir: Vector3, reach: float) -> Array:
	var hits: Array = []
	var flat := Vector3(dir.x, 0, dir.z).normalized()
	for z in active:
		if not z.alive:
			continue
		var v := z.global_position - origin
		var height := v.y
		v.y = 0
		var t := v.dot(flat)
		if t < 0.0 or t > reach:
			continue
		# (shots fired on the street don't hit what is on the roof, and the other way round)
		if absf(height + 1.2) > 3.0:
			continue
		var off := (v - flat * t).length()
		if off < z.radius + 0.12:
			hits.append([t, z])
	hits.sort_custom(func(a: Array, b: Array) -> bool: return float(a[0]) < float(b[0]))
	return hits

## The zombie the aim help would pick (or null).
func assist_target(origin: Vector3, dir: Vector3, reach: float, cone_deg: float) -> Zombie:
	var flat := Vector3(dir.x, 0, dir.z).normalized()
	var best: Zombie = null
	var best_score := INF
	var cone := deg_to_rad(cone_deg)
	for z in active:
		if not z.alive or not z.shown:
			continue
		var v := z.global_position - origin
		if absf(v.y + 1.2) > 3.0:
			continue
		v.y = 0
		var d := v.length()
		if d > reach or d < 0.3:
			continue
		var ang := flat.angle_to(v / d)
		if ang > cone:
			continue
		var score := ang * 3.0 + d / reach
		if score < best_score:
			best_score = score
			best = z
	return best

## Bends a shot toward the zombie nearest its line (gentle aim help for thumbs).
func assist(origin: Vector3, dir: Vector3, reach: float, cone_deg: float) -> Vector3:
	var flat := Vector3(dir.x, 0, dir.z).normalized()
	var best: Zombie = null
	var best_score := INF
	var cone := deg_to_rad(cone_deg)
	for z in active:
		if not z.alive or not z.shown:
			continue
		var v := z.global_position - origin
		if absf(v.y + 1.2) > 3.0:
			continue
		v.y = 0
		var d := v.length()
		if d > reach or d < 0.3:
			continue
		var ang := flat.angle_to(v / d)
		if ang > cone:
			continue
		var score := ang * 3.0 + d / reach
		if score < best_score:
			best_score = score
			best = z
	if best == null:
		return flat
	var to := best.global_position - origin
	to.y = 0
	return to.normalized()

## Called when a zombie's attack lands.
func bite(z: Zombie) -> void:
	if run and run.survivor:
		run.survivor.take_hit(z.dmg * damage_scale, z.global_position)

## Called when a zombie dies (from any cause).
func killed(z: Zombie, dir: Vector3) -> void:
	if run:
		run.on_kill(z, dir)
	if z.kind == "bloater":
		burst(z)

## A bloater bursting: a cloud of green muck that hurts everything close, the dead included.
func burst(z: Zombie) -> void:
	var pos := z.global_position
	z.rig.set_param("swell", 0.0)
	if run == null:
		return
	run.fx.toxic_burst(pos)
	Sfx.play("explosion", pos, -2.0, 1.5)
	Sfx.play("snarl", pos, 0.0, 0.6)
	run.cam.shake(0.45)
	# (a moment later, so chains of bursts ripple out rather than all at once)
	get_tree().create_timer(0.08, false).timeout.connect(func() -> void:
		blast(pos, 4.2, 160.0, "bloater")
		var s := run.survivor
		if s and not s.dead:
			var d := Vector2(s.global_position.x - pos.x, s.global_position.z - pos.z).length()
			if d < 3.6 and absf(s.global_position.y - pos.y) < 3.0:
				s.take_hit(32.0 * (1.0 - d / 3.6) + 6.0, pos)
		for b: Dictionary in run.pickups.barrels:
			if b["alive"] and (b["pos"] as Vector3).distance_to(pos) < 3.0:
				run.pickups.explode(b))

## Damage to everything within [radius] of [pos] (explosions): falls off with distance.
func blast(pos: Vector3, radius: float, amount: float, source: String) -> void:
	for z: Zombie in active.duplicate():
		if not z.alive:
			continue
		var d := z.global_position - pos
		var l := Vector2(d.x, d.z).length()
		if l > radius or absf(d.y) > 3.0:
			continue
		var f := 1.0 - l / radius * 0.6
		var dir := Vector3(d.x, 0, d.z).normalized() if l > 0.01 else Vector3.FORWARD
		if z.hit(amount * f, dir, 4.0, source):
			killed(z, dir)
