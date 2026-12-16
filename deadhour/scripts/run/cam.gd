class_name Cam
extends Camera3D
## The camera: high above and a little behind the survivor, looking ahead to where they aim, with a shake for
## gunfire and explosions.

const OFFSET := Vector3(0.0, 23.0, 14.5)
const ROOF_OFFSET := Vector3(0.0, 20.0, 12.5)

var target: Node3D
var look_ahead := Vector3.ZERO
var roof := false
var _trauma := 0.0
var _clock := 0.0
var _focus := Vector3.ZERO
var _noise := FastNoiseLite.new()

func _init() -> void:
	fov = 44.0
	near = 1.0
	far = 160.0
	_noise.frequency = 2.5

func snap(to: Vector3) -> void:
	_focus = to
	_apply(0.0)

func shake(amount: float) -> void:
	_trauma = minf(1.0, _trauma + amount)

## Where the camera is looking on the ground.
func focus() -> Vector3:
	return _focus

func _process(delta: float) -> void:
	_clock += delta
	if target:
		var want := target.global_position + look_ahead
		_focus = _focus.lerp(want, minf(1.0, delta * 5.0))
	_trauma = maxf(0.0, _trauma - delta * 1.6)
	_apply(_trauma * _trauma)

func _apply(shake_amount: float) -> void:
	var off := ROOF_OFFSET if roof else OFFSET
	var jolt := Vector3(_noise.get_noise_2d(_clock * 40.0, 0.0), _noise.get_noise_2d(0.0, _clock * 40.0), 0.0) * shake_amount * 0.9
	global_position = _focus + off + jolt
	look_at(_focus + jolt * 0.5, Vector3.UP)

## The rectangle of ground the camera sees (x, z), from its four corner rays (for showing zombies only when seen).
func ground_view(y: float) -> Rect2:
	var vp := get_viewport()
	if vp == null:
		return Rect2(_focus.x - 30, _focus.z - 25, 60, 50)
	var vsize := vp.get_visible_rect().size
	var r := Rect2()
	var first := true
	for c: Vector2 in [Vector2.ZERO, Vector2(vsize.x, 0), Vector2(0, vsize.y), vsize]:
		var o := project_ray_origin(c)
		var d := project_ray_normal(c)
		if absf(d.y) < 0.05:
			continue
		var t := (y - o.y) / d.y
		var p := o + d * clampf(t, 0.0, 200.0)
		var q := Vector2(p.x, p.z)
		if first:
			r = Rect2(q, Vector2.ZERO)
			first = false
		else:
			r = r.expand(q)
	return r.grow(4.0)
