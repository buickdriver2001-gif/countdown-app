class_name Survivor
extends CharacterBody3D
## The player: runs with the left stick, aims (and fires) with the right, sprints on stamina, patches up with med
## kits. Perk cards change these numbers as the night goes on.

signal died
signal hurt(amount: float)
signal weapon_changed(id: String)

const JOG := 4.6
const SPRINT := 7.2
const RADIUS := 0.38
const BASE_HP := 100.0
const BASE_STAMINA := 5.0
const MEDKIT_HEAL := 60.0

var run: Run
var rig: Rig
var tree: AnimationTree
var gun: Node3D
var gun_muzzle := Vector3.ZERO
var flashlight: SpotLight3D
var xray: ShaderMaterial

var hp := BASE_HP
var stamina := BASE_STAMINA
var medkits := 1
var weapon_id := "pistol"
var weapon: Dictionary = Data.WEAPONS["pistol"]
var ammo := 12
var reload_left := 0.0
var cooldown := 0.0
var sprinting := false
var dead := false
var controllable := true
var facing := Vector3(0, 0, -1)
var aiming := false
var ground_y := 0.0
## Extra speed from kill streaks (Adrenaline).
var rush := 0.0
var perks := {}
var push := Vector3.ZERO
## Where the last bite came from (for the red marks at the edge of the screen).
var last_hit_from := Vector3.ZERO

var _heal_left := 0.0
var _hurt_cool := 0.0
var _flash := 0.0
var _step_acc := 0.0
var _exhausted := false
## Reload sounds already played this reload: magazine out, in, slide (or shells, one by one).
var _reload_marks := 0
var _pump_in := -1.0
var _step_side := false

func _init() -> void:
	collision_layer = 2
	collision_mask = 1
	motion_mode = CharacterBody3D.MOTION_MODE_FLOATING
	wall_min_slide_angle = 0.0
	var shape := CapsuleShape3D.new()
	shape.radius = RADIUS
	shape.height = 1.8
	var col := CollisionShape3D.new()
	col.shape = shape
	col.position = Vector3(0, 1.0, 0)
	add_child(col)
	rig = Rig.new()
	rig.name = "Rig"
	add_child(rig)
	rig.dress(Rig.survivor_outfit())
	xray = ShaderMaterial.new()
	xray.shader = preload("res://shaders/xray.gdshader")
	xray.render_priority = 1
	rig.material.next_pass = xray
	flashlight = SpotLight3D.new()
	flashlight.name = "Flashlight"
	flashlight.position = Vector3(0, 1.45, 0.3)
	# (a spot light shines along its -Z; the survivor faces +Z)
	flashlight.rotation = Vector3(-0.32, PI, 0)
	flashlight.spot_range = 17.0
	flashlight.spot_angle = 34.0
	flashlight.spot_attenuation = 0.8
	flashlight.light_energy = 0.0
	flashlight.light_color = Color(1.0, 0.95, 0.85)
	flashlight.shadow_enabled = false
	flashlight.visible = false
	add_child(flashlight)
	# A soft ring at the feet, to find yourself in a crowd
	var ring := MeshInstance3D.new()
	ring.name = "Ring"
	var pm := PlaneMesh.new()
	pm.size = Vector2(1.5, 1.5)
	ring.mesh = pm
	var rm := StandardMaterial3D.new()
	rm.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	rm.blend_mode = BaseMaterial3D.BLEND_MODE_ADD
	rm.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	rm.albedo_texture = Run.ring_texture()
	rm.albedo_color = Color(0.35, 0.85, 1.0, 0.7)
	ring.material_override = rm
	ring.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	ring.position.y = 0.05
	add_child(ring)

func _ready() -> void:
	_build_tree()
	set_weapon("pistol")

func setup(r: Run) -> void:
	run = r

# ---- Numbers that perks change ----

func stacks(id: String) -> int:
	return int(perks.get(id, 0))

func max_hp() -> float:
	return BASE_HP + 30.0 * stacks("thick_skin")

func max_stamina() -> float:
	return BASE_STAMINA * (1.0 + 0.5 * stacks("marathon"))

func medkit_cap() -> int:
	return 2 + stacks("field_medic")

func pickup_radius() -> float:
	return 2.2 + 1.6 * stacks("scavenger")

func mag_size() -> int:
	return int(round(float(weapon["mag"]) * (1.0 + 0.5 * stacks("deep_mags"))))

func reload_time() -> float:
	return float(weapon["reload"]) * pow(0.74, stacks("quick_hands"))

func shot_delay() -> float:
	return float(weapon["delay"]) / (1.0 + 0.18 * stacks("steady_hands"))

func damage() -> float:
	return float(weapon["dmg"]) * (1.0 + 0.25 * stacks("hollow_points"))

func speed() -> float:
	var s := SPRINT if sprinting else JOG
	return s * (1.0 + 0.12 * stacks("leg_day")) * (1.0 + rush)

## Takes a perk card. Returns false if it can't be taken any more.
func add_perk(id: String) -> void:
	var info: Dictionary = Data.PERKS[id]
	match String(info["kind"]):
		"weapon":
			set_weapon(String(info["weapon"]))
			perks[id] = 1
		"now":
			pass
		_:
			perks[id] = stacks(id) + 1
			match id:
				"thick_skin":
					hp = minf(max_hp(), hp + 30.0)
				"field_medic":
					medkits = mini(medkit_cap(), medkits + 1)
				"marathon":
					stamina = max_stamina()
				"deep_mags":
					ammo = mag_size()

func set_weapon(id: String) -> void:
	weapon_id = id
	weapon = Data.WEAPONS[id]
	ammo = mag_size()
	reload_left = 0.0
	if gun:
		gun.queue_free()
	var built := Guns.build(id)
	gun = built["node"]
	gun_muzzle = built["muzzle"]
	gun.top_level = true
	add_child(gun)
	weapon_changed.emit(id)

# ---- Animation ----

func _build_tree() -> void:
	if rig.player == null:
		return
	var bt := AnimationNodeBlendTree.new()
	var loco := AnimationNodeBlendSpace2D.new()
	loco.add_blend_point(_anim("Pistol_Idle"), Vector2.ZERO, -1, &"idle")
	loco.add_blend_point(_anim("Jog_Fwd"), Vector2(0, 1), -1, &"fwd")
	loco.add_blend_point(_anim("Jog_Bwd"), Vector2(0, -1), -1, &"bwd")
	loco.add_blend_point(_anim("Jog_Left"), Vector2(-1, 0), -1, &"left")
	loco.add_blend_point(_anim("Jog_Right"), Vector2(1, 0), -1, &"right")
	bt.add_node("loco", loco)
	bt.add_node("sprint_anim", _anim("Sprint"))
	bt.add_node("run_mix", AnimationNodeBlend2.new())
	bt.connect_node("run_mix", 0, "loco")
	bt.connect_node("run_mix", 1, "sprint_anim")
	var upper_paths := rig.upper_tracks("Pistol_Aim_Neutral")
	bt.add_node("aim_anim", _anim("Pistol_Aim_Neutral"))
	var upper := AnimationNodeBlend2.new()
	_filter(upper, upper_paths)
	bt.add_node("upper", upper)
	bt.connect_node("upper", 0, "run_mix")
	bt.connect_node("upper", 1, "aim_anim")
	var shoot := AnimationNodeOneShot.new()
	shoot.fadein_time = 0.03
	shoot.fadeout_time = 0.12
	_filter(shoot, upper_paths)
	bt.add_node("shoot", shoot)
	bt.add_node("shoot_anim", _anim("Pistol_Shoot"))
	bt.connect_node("shoot", 0, "upper")
	bt.connect_node("shoot", 1, "shoot_anim")
	var reload := AnimationNodeOneShot.new()
	reload.fadein_time = 0.1
	reload.fadeout_time = 0.2
	_filter(reload, upper_paths)
	bt.add_node("reload", reload)
	bt.add_node("reload_anim", _anim("Pistol_Reload"))
	bt.add_node("reload_speed", AnimationNodeTimeScale.new())
	bt.connect_node("reload_speed", 0, "reload_anim")
	bt.connect_node("reload", 0, "shoot")
	bt.connect_node("reload", 1, "reload_speed")
	var hit := AnimationNodeOneShot.new()
	hit.fadein_time = 0.05
	hit.fadeout_time = 0.15
	_filter(hit, upper_paths)
	bt.add_node("hit", hit)
	bt.add_node("hit_anim", _anim("Hit_Chest"))
	bt.connect_node("hit", 0, "reload")
	bt.connect_node("hit", 1, "hit_anim")
	bt.connect_node("output", 0, "hit")
	tree = AnimationTree.new()
	tree.name = "AnimationTree"
	rig.player.get_parent().add_child(tree)
	tree.anim_player = NodePath("../" + String(rig.player.name))
	tree.tree_root = bt
	tree.active = true

func _anim(anim_name: String) -> AnimationNodeAnimation:
	var a := AnimationNodeAnimation.new()
	a.animation = anim_name
	return a

func _filter(node: AnimationNode, paths: Array[NodePath]) -> void:
	node.filter_enabled = true
	for p in paths:
		node.set_filter_path(p, true)

func _oneshot(param: String) -> void:
	if tree and tree.active:
		tree.set("parameters/%s/request" % param, AnimationNodeOneShot.ONE_SHOT_REQUEST_FIRE)

# ---- Every frame ----

func _physics_process(delta: float) -> void:
	if dead:
		velocity = Vector3.ZERO
		return
	var stick := Pad.move if controllable else Vector2.ZERO
	var want := Vector3(stick.x, 0.0, -stick.y)
	if want.length() > 1.0:
		want = want.normalized()
	# Sprint: a toggle, as on a stick click; it ends when stamina runs out or the survivor stops
	if controllable and Pad.consume("sprint"):
		if sprinting:
			sprinting = false
		elif stamina > 0.4 and not _exhausted:
			sprinting = true
	if sprinting and (want.length() < 0.2 or stamina <= 0.0):
		sprinting = false
	if sprinting:
		stamina = maxf(0.0, stamina - delta)
		if stamina <= 0.0:
			_exhausted = true
	else:
		var rate := 0.7 * (1.0 + 0.5 * stacks("marathon"))
		stamina = minf(max_stamina(), stamina + delta * rate)
		if stamina > max_stamina() * 0.35:
			_exhausted = false
	var target_v := want * speed()
	var accel := 40.0 if want.length() > 0.05 else 30.0
	var flat := Vector3(velocity.x, 0, velocity.z).move_toward(target_v, accel * delta)
	velocity = flat + push * 6.0
	push = Vector3.ZERO
	move_and_slide()
	# Stand on the street, the curb, or the roof
	global_position.y = move_toward(global_position.y, ground_y, delta * 3.0)
	_steps(delta, flat.length())

func _process(delta: float) -> void:
	if dead:
		_place_gun()
		return
	_hurt_cool = maxf(0.0, _hurt_cool - delta)
	_flash = maxf(0.0, _flash - delta * 5.0)
	rig.set_param("flash", _flash)
	# Aim: where the right stick points; otherwise where the survivor runs
	var aim := Pad.aim if controllable else Vector2.ZERO
	aiming = aim.length() > 0.2
	if aiming:
		facing = Vector3(aim.x, 0, -aim.y).normalized()
		if sprinting and Pad.firing():
			sprinting = false
	elif Vector2(velocity.x, velocity.z).length() > 0.5:
		facing = Vector3(velocity.x, 0, velocity.z).normalized()
	var yaw := atan2(facing.x, facing.z)
	rotation.y = lerp_angle(rotation.y, yaw, minf(1.0, delta * (22.0 if aiming else 12.0)))
	_animate(delta)
	_place_gun()
	_shooting(delta)
	_healing(delta)

func _animate(_delta: float) -> void:
	if tree == null:
		return
	var local := global_transform.basis.inverse() * Vector3(velocity.x, 0, velocity.z)
	# (the mannequin faces +Z, so its right is -X)
	var blend := Vector2(-local.x, local.z) / JOG
	if blend.length() > 1.0:
		blend = blend.normalized()
	tree.set("parameters/loco/blend_position", blend)
	var sprint_amount := 1.0 if sprinting else 0.0
	tree.set("parameters/run_mix/blend_amount", lerpf(float(tree.get("parameters/run_mix/blend_amount")), sprint_amount, 0.2))
	tree.set("parameters/upper/blend_amount", 0.0 if sprinting else 1.0)
	tree.set("parameters/reload_speed/scale", rig.length_of("Pistol_Reload") / maxf(0.3, reload_time()))

func _place_gun() -> void:
	if gun == null:
		return
	var hand := rig.bone_position("hand_r")
	var hold := Basis(Vector3.UP, rotation.y)
	if sprinting or dead:
		# (held low while sprinting)
		hold = hold * Basis(Vector3.RIGHT, 0.9)
	gun.global_transform = Transform3D(hold, hand + hold * Vector3(0, 0.02, 0.04))

func muzzle_position() -> Vector3:
	return gun.global_transform * gun_muzzle if gun else global_position + Vector3(0, 1.4, 0)

func _shooting(delta: float) -> void:
	cooldown = maxf(0.0, cooldown - delta)
	if _pump_in > 0.0:
		_pump_in -= delta
		if _pump_in <= 0.0:
			Sfx.play_ui("pump", -7.0, randf_range(0.97, 1.03))
	if reload_left > 0.0:
		reload_left -= delta
		_reload_sounds()
		if reload_left <= 0.0:
			ammo = mag_size()
		return
	if controllable and Pad.consume("reload") and ammo < mag_size():
		_start_reload()
		return
	if not controllable or not Pad.firing() or sprinting or cooldown > 0.0:
		return
	if ammo <= 0:
		_start_reload()
		return
	ammo -= 1
	cooldown = shot_delay()
	_oneshot("shoot")
	if weapon_id == "shotgun" and ammo > 0:
		_pump_in = minf(0.32, shot_delay() * 0.45)
	if run:
		run.fire(self)
		run.fx.casing(muzzle_position() - facing * 0.15, Vector3(-facing.z, 0, facing.x))
	if ammo <= 0:
		_start_reload()

func _start_reload() -> void:
	if reload_left > 0.0:
		return
	reload_left = reload_time()
	_reload_marks = 0
	_oneshot("reload")
	if ammo == 0:
		Sfx.play_ui("dry_fire", -8.0)

## The sounds of reloading, in step with the reload: for magazines, out, in, then the slide; for the shotgun, a
## shell at a time and a pump; the revolver, its rounds and the cylinder clicking shut.
func _reload_sounds() -> void:
	var t := 1.0 - reload_left / maxf(0.01, reload_time())
	match weapon_id:
		"shotgun", "revolver":
			var shells := 4 if weapon_id == "shotgun" else 3
			for k in shells:
				var at := 0.12 + 0.68 * float(k) / float(shells)
				if t >= at and _reload_marks == k:
					_reload_marks += 1
					Sfx.play_ui("shell_in", -6.0, randf_range(0.95, 1.08))
			if t >= 0.9 and _reload_marks == shells:
				_reload_marks += 1
				Sfx.play_ui("pump" if weapon_id == "shotgun" else "rack", -6.0, 1.0 if weapon_id == "shotgun" else 1.3)
		_:
			if t >= 0.05 and _reload_marks == 0:
				_reload_marks = 1
				Sfx.play_ui("mag_out", -5.0, randf_range(0.95, 1.05))
			if t >= 0.55 and _reload_marks == 1:
				_reload_marks = 2
				Sfx.play_ui("mag_in", -4.0, randf_range(0.95, 1.05))
			if t >= 0.86 and _reload_marks == 2:
				_reload_marks = 3
				Sfx.play_ui("rack", -5.0, 0.9 if weapon_id == "rifle" else 1.05)

func reload_progress() -> float:
	return 1.0 - reload_left / maxf(0.01, reload_time()) if reload_left > 0.0 else 1.0

func _healing(delta: float) -> void:
	if controllable and Pad.consume("medkit"):
		use_medkit()
	if _heal_left > 0.0:
		var step := minf(_heal_left, MEDKIT_HEAL * delta / 1.5)
		_heal_left -= step
		hp = minf(max_hp(), hp + step)
	var regen := 1.5 * stacks("second_wind")
	if regen > 0.0 and hp < max_hp():
		hp = minf(max_hp(), hp + regen * delta)

func use_medkit() -> bool:
	if medkits <= 0 or hp >= max_hp() - 0.5 or _heal_left > 0.0:
		return false
	medkits -= 1
	_heal_left = MEDKIT_HEAL
	Sfx.play_ui("fx_rise03", -4.0)
	if run:
		run.fx.heal_burst(global_position)
	return true

func heal(amount: float) -> void:
	hp = minf(max_hp(), hp + amount)

## Called for every zombie (and bullet) the survivor's shots land on.
func landed_hits(count: int) -> void:
	if count <= 0:
		return
	if stacks("vampire") > 0:
		heal(float(count))
	if stacks("hit_and_run") > 0:
		stamina = minf(max_stamina(), stamina + 0.12 * count * stacks("hit_and_run"))

func take_hit(amount: float, from: Vector3) -> void:
	if dead or _hurt_cool > 0.0:
		return
	_hurt_cool = 0.12
	hp -= amount
	_flash = 0.6
	last_hit_from = from
	hurt.emit(amount)
	var away := global_position - from
	away.y = 0
	if away.length() > 0.01:
		push += away.normalized() * 0.25
	Sfx.play("hit", global_position, -2.0, 0.8)
	if bool(Game.settings.get("vibration", true)):
		Input.vibrate_handheld(60)
	if amount >= 8.0:
		_oneshot("hit")
	if hp <= 0.0:
		hp = 0.0
		die()

func die() -> void:
	if dead:
		return
	dead = true
	sprinting = false
	# (the gun drops out of sight rather than hanging in the air)
	if gun:
		gun.visible = false
	if tree:
		tree.active = false
	if has_node("Ring"):
		(get_node("Ring") as Node3D).visible = false
	rig.play_again("Death01" if randf() < 0.5 else "Death02", 0.1)
	died.emit()

func _steps(delta: float, moving: float) -> void:
	if moving < 0.5:
		_step_acc = 0.0
		return
	_step_acc += delta * moving * (0.62 if not sprinting else 0.5)
	if _step_acc >= 1.0:
		_step_acc = 0.0
		_step_side = not _step_side
		# (the player's own feet, close and clear; left and right a touch different)
		Sfx.play_ui("step", -12.0 if not sprinting else -8.0, randf_range(0.92, 1.0) if _step_side else randf_range(1.0, 1.08))
		if sprinting and randf() < 0.35:
			Sfx.play_ui("cloth", -16.0, randf_range(0.9, 1.1))

## Night (0 day .. 1 full night): the flashlight comes on as it gets dark.
func set_night(n: float) -> void:
	flashlight.visible = n > 0.25
	flashlight.light_energy = clampf((n - 0.25) / 0.4, 0.0, 1.0) * 3.2
