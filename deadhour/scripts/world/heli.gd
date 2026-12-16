class_name Heli
extends Node3D
## The rescue helicopter: flies in from across the city with its searchlight sweeping, settles on the roof's pad,
## waits with the rotor turning, and lifts off once the survivor is aboard.

enum { AWAY, INBOUND, LANDING, WAITING, LEAVING, GONE }

const MODEL := "res://assets/heli/LowPoly_Helicopter.glb"
const SCALE := 1.65
## The model's skids are this far below its origin (before scaling).
const SKIDS := 0.84
const ROTOR_PARTS := ["Blade_Grip", "Blade_Root", "Pitch_Link", "Rotor_Blade", "Rotor_Hub", "Swashplate_Upper"]

var state := AWAY
var pad := Vector3.ZERO
var timer := 0.0
var inbound_time := 30.0
var rotor: Node3D
var light: SpotLight3D
var spin := 0.0
var focus := Vector3.ZERO
var _from := Vector3.ZERO
var _hover := Vector3.ZERO

func _ready() -> void:
	var body := Node3D.new()
	body.name = "Body"
	# (the model's nose points along +X; turn it so it flies nose first along -Z... set by facing below)
	body.scale = Vector3.ONE * SCALE
	add_child(body)
	var model := MeshKit.instance(MODEL)
	body.add_child(model)
	rotor = Node3D.new()
	rotor.name = "Rotor"
	rotor.position = Vector3(0.3, 1.8, 0.0)
	body.add_child(rotor)
	for m in MeshKit.meshes_in(model):
		var keep := false
		for part: String in ROTOR_PARTS:
			if m.name.begins_with(part):
				keep = true
		if keep:
			var xf := m.transform
			m.get_parent().remove_child(m)
			rotor.add_child(m)
			m.transform = Transform3D(xf.basis, xf.origin - Vector3(0.3, 1.8, 0.0))
	light = SpotLight3D.new()
	light.name = "Searchlight"
	light.position = Vector3(2.0, -0.2, 0.0)
	light.spot_range = 45.0
	light.spot_angle = 16.0
	light.light_energy = 6.0
	light.light_color = Color(0.95, 0.97, 1.0)
	light.shadow_enabled = false
	body.add_child(light)
	visible = false

## Starts flying in to land on [pad_pos] in [seconds].
func call_in(pad_pos: Vector3, seconds: float) -> void:
	pad = pad_pos
	inbound_time = maxf(4.0, seconds)
	_hover = pad + Vector3(0, 14.0, 0)
	_from = pad + Vector3(-150.0, 55.0, 120.0)
	global_position = _from
	state = INBOUND
	timer = 0.0
	visible = true

## Lands at once (when the countdown ends early in tests).
func land_now() -> void:
	if state == AWAY:
		call_in(pad, 4.0)
	state = LANDING
	timer = 0.0
	_from = global_position

func lift_off() -> void:
	state = LEAVING
	timer = 0.0
	_from = global_position

func landed() -> bool:
	return state == WAITING

func _process(delta: float) -> void:
	if state == AWAY or state == GONE:
		Sfx.loop("", -80.0)
		return
	timer += delta
	spin = move_toward(spin, 1.0, delta * 0.5)
	rotor.rotation.y += delta * 28.0 * spin
	var facing := Vector3.ZERO
	match state:
		INBOUND:
			var t := clampf(timer / inbound_time, 0.0, 1.0)
			var e := 1.0 - pow(1.0 - t, 2.2)
			var p := _from.lerp(_hover, e)
			facing = _hover - _from
			global_position = p
			# (the searchlight sweeps the streets on the way in)
			light.rotation = Vector3(-0.9 + sin(timer * 0.8) * 0.25, sin(timer * 0.6) * 0.5, 0)
			if t >= 1.0:
				state = LANDING
				timer = 0.0
				_from = global_position
		LANDING:
			var t2 := clampf(timer / 5.0, 0.0, 1.0)
			var e2 := t2 * t2 * (3.0 - 2.0 * t2)
			global_position = _from.lerp(pad + Vector3(0, SKIDS * SCALE, 0), e2)
			light.rotation = Vector3(-1.3, 0, 0)
			if t2 >= 1.0:
				state = WAITING
				timer = 0.0
		WAITING:
			global_position = pad + Vector3(0, SKIDS * SCALE + sin(timer * 3.0) * 0.03, 0)
		LEAVING:
			var t3 := timer
			global_position = _from + Vector3(t3 * t3 * 1.5, t3 * 4.0 + t3 * t3 * 1.2, -t3 * t3 * 2.0)
			facing = Vector3(1.5, 0, -2.0)
			if t3 > 9.0:
				state = GONE
				visible = false
	if facing.length() > 0.1:
		var yaw := atan2(-facing.z, facing.x)
		rotation.y = lerp_angle(rotation.y, yaw, minf(1.0, delta * 2.0))
		# (nose down while flying forward)
		rotation.z = lerpf(rotation.z, -0.12, delta * 2.0)
	else:
		rotation.z = lerpf(rotation.z, 0.0, delta * 2.0)
	var d := global_position.distance_to(focus)
	Sfx.loop("helicopter_loop", clampf(4.0 - d * 0.12, -40.0, 4.0))
