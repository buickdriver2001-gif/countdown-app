class_name Nav
## A walkable grid over the play area, and a flow field toward the survivor that every zombie follows around
## buildings and wrecks (one search for the whole horde, instead of a path each).

const CELL := 2.0
## How far from the survivor the field is worked out (cells); zombies further off walk straight at them.
const RADIUS := 34

var origin := Vector2.ZERO
var w := 0
var h := 0
var floor_y := 0.0
var blocked := PackedByteArray()
var dist := PackedInt32Array()
var target_cell := Vector2i(-9999, -9999)

func setup(min_xz: Vector2, size_xz: Vector2, y := 0.0) -> void:
	origin = min_xz
	floor_y = y
	w = int(ceil(size_xz.x / CELL))
	h = int(ceil(size_xz.y / CELL))
	blocked.resize(w * h)
	blocked.fill(0)
	dist.resize(w * h)
	dist.fill(-1)

func cell_of(p: Vector3) -> Vector2i:
	return Vector2i(int(floor((p.x - origin.x) / CELL)), int(floor((p.z - origin.y) / CELL)))

func center_of(c: Vector2i) -> Vector3:
	return Vector3(origin.x + (c.x + 0.5) * CELL, floor_y, origin.y + (c.y + 0.5) * CELL)

func inside(c: Vector2i) -> bool:
	return c.x >= 0 and c.y >= 0 and c.x < w and c.y < h

func walkable(c: Vector2i) -> bool:
	return inside(c) and blocked[c.y * w + c.x] == 0

func walkable_at(p: Vector3) -> bool:
	return walkable(cell_of(p))

## Marks a rectangle (centre, half sizes, turned by [yaw]) as solid, grown by [pad] metres.
func block_box(center: Vector3, half: Vector2, yaw := 0.0, pad := 0.4) -> void:
	var hx := half.x + pad
	var hz := half.y + pad
	var r := sqrt(hx * hx + hz * hz)
	var c0 := cell_of(center - Vector3(r, 0, r))
	var c1 := cell_of(center + Vector3(r, 0, r))
	var cs := cos(yaw)
	var sn := sin(yaw)
	for y in range(maxi(0, c0.y), mini(h - 1, c1.y) + 1):
		for x in range(maxi(0, c0.x), mini(w - 1, c1.x) + 1):
			var p := center_of(Vector2i(x, y)) - center
			# into the box's own frame (rotation about Y by -yaw)
			var lx := p.x * cs - p.z * sn
			var lz := p.x * sn + p.z * cs
			if absf(lx) <= hx and absf(lz) <= hz:
				blocked[y * w + x] = 1

func unblock_box(center: Vector3, half: Vector2) -> void:
	var c0 := cell_of(center - Vector3(half.x, 0, half.y))
	var c1 := cell_of(center + Vector3(half.x, 0, half.y))
	for y in range(maxi(0, c0.y), mini(h - 1, c1.y) + 1):
		for x in range(maxi(0, c0.x), mini(w - 1, c1.x) + 1):
			blocked[y * w + x] = 0

## Works out the flow field toward [target] (only if it moved to another cell, unless [force]).
func update(target: Vector3, force := false) -> void:
	var tc := cell_of(target)
	if not walkable(tc):
		tc = cell_of(nearest_walkable(target))
	if tc == target_cell and not force:
		return
	target_cell = tc
	dist.fill(-1)
	if not inside(tc):
		return
	var x0 := maxi(0, tc.x - RADIUS)
	var x1 := mini(w - 1, tc.x + RADIUS)
	var y0 := maxi(0, tc.y - RADIUS)
	var y1 := mini(h - 1, tc.y + RADIUS)
	var queue := PackedInt32Array()
	queue.resize((x1 - x0 + 1) * (y1 - y0 + 1) + 1)
	var head := 0
	var tail := 0
	var start := tc.y * w + tc.x
	dist[start] = 0
	queue[tail] = start
	tail += 1
	while head < tail:
		var i := queue[head]
		head += 1
		var cx := i % w
		var cy := i / w
		var nd := dist[i] + 1
		for k in 4:
			var nx := cx + (1 if k == 0 else (-1 if k == 1 else 0))
			var ny := cy + (1 if k == 2 else (-1 if k == 3 else 0))
			if nx < x0 or nx > x1 or ny < y0 or ny > y1:
				continue
			var j := ny * w + nx
			if blocked[j] != 0 or dist[j] != -1:
				continue
			dist[j] = nd
			queue[tail] = j
			tail += 1

## The way to walk from [from] toward the target: down the flow field, or straight when outside it.
func direction(from: Vector3, target: Vector3) -> Vector3:
	var straight := Vector3(target.x - from.x, 0, target.z - from.z)
	var c := cell_of(from)
	if not inside(c):
		return straight.normalized()
	var here := dist[c.y * w + c.x] if walkable(c) else -1
	if here == -1:
		# outside the field (or inside a wall after a shove): the nearest cell that is in it, else straight
		var best := Vector2i(-1, -1)
		var best_d := 1 << 30
		for dy in range(-1, 2):
			for dx in range(-1, 2):
				var n := c + Vector2i(dx, dy)
				if walkable(n):
					var d := dist[n.y * w + n.x]
					if d != -1 and d < best_d:
						best_d = d
						best = n
		if best.x < 0:
			return straight.normalized()
		return (center_of(best) - Vector3(from.x, floor_y, from.z)).normalized()
	if here <= 1:
		return straight.normalized()
	# The lowest neighbour (diagonals only where both sides are open, so nobody cuts a corner)
	var flat := Vector3(from.x, floor_y, from.z)
	var best_dir := Vector3.ZERO
	var best_v := float(here)
	for dy in range(-1, 2):
		for dx in range(-1, 2):
			if dx == 0 and dy == 0:
				continue
			var n := c + Vector2i(dx, dy)
			if not walkable(n):
				continue
			var diagonal := dx != 0 and dy != 0
			if diagonal and (not walkable(c + Vector2i(dx, 0)) or not walkable(c + Vector2i(0, dy))):
				continue
			var d := dist[n.y * w + n.x]
			if d == -1:
				continue
			var v := float(d) + (0.4 if diagonal else 0.0)
			if v < best_v:
				best_v = v
				best_dir = center_of(n) - flat
	if best_dir == Vector3.ZERO:
		return straight.normalized()
	best_dir.y = 0
	return best_dir.normalized()

## The walkable spot nearest [p] (searching outward ring by ring).
func nearest_walkable(p: Vector3) -> Vector3:
	var c := cell_of(p)
	if walkable(c):
		return Vector3(p.x, floor_y, p.z)
	for r in range(1, 30):
		for dy in range(-r, r + 1):
			for dx in range(-r, r + 1):
				if absi(dx) != r and absi(dy) != r:
					continue
				var n := c + Vector2i(dx, dy)
				if walkable(n):
					return center_of(n)
	return Vector3(p.x, floor_y, p.z)

## True if [b] can be walked to from [a] (a full search: for checking the city when it is made).
func connected(a: Vector3, b: Vector3) -> bool:
	var mask := reachable_from(a)
	return reaches(mask, b)

func cell_index(p: Vector3) -> int:
	var c := cell_of(nearest_walkable(p))
	return c.y * w + c.x

## True if [p] is in a set made by [method reachable_from].
func reaches(mask: PackedByteArray, p: Vector3) -> bool:
	var i := cell_index(p)
	return i >= 0 and i < mask.size() and mask[i] == 1

## Every cell reachable from [a]: 1 where it can be walked to, 0 elsewhere.
func reachable_from(a: Vector3) -> PackedByteArray:
	var seen := PackedByteArray()
	seen.resize(w * h)
	seen.fill(0)
	var start := cell_of(nearest_walkable(a))
	if not walkable(start):
		return seen
	var queue := PackedInt32Array()
	queue.resize(w * h)
	var head := 0
	var tail := 1
	queue[0] = start.y * w + start.x
	seen[queue[0]] = 1
	while head < tail:
		var i := queue[head]
		head += 1
		var cx := i % w
		var cy := i / w
		for k in 4:
			var nx := cx + (1 if k == 0 else (-1 if k == 1 else 0))
			var ny := cy + (1 if k == 2 else (-1 if k == 3 else 0))
			if nx < 0 or ny < 0 or nx >= w or ny >= h:
				continue
			var j := ny * w + nx
			if blocked[j] != 0 or seen[j] != 0:
				continue
			seen[j] = 1
			queue[tail] = j
			tail += 1
	return seen
