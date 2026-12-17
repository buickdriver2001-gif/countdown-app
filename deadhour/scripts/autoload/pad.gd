extends Node
## Every control in one place: the touch sticks and buttons, a keyboard and mouse, or a game pad. The survivor
## reads this, never the devices. Taps are buffered briefly so a press a moment early still counts.

const BUFFER := 0.25
## How far the aim stick must be pushed before the gun fires (as in twin-stick shooters: aiming is shooting).
const FIRE_THRESHOLD := 0.35

## Movement on screen: x right, y up, length 0..1.
var move := Vector2.ZERO
## Aim on screen: x right, y up, length 0..1 (zero: not aiming).
var aim := Vector2.ZERO
## Where the survivor is on screen, for aiming with a mouse.
var player_screen := Vector2.ZERO
var enabled := true
var clock := 0.0

## Set while a finger holds each touch stick, so the keyboard doesn't fight it.
var touch_move := false
var touch_aim := false

var _buffer := {}
var _keys := {}
var _mouse_held := false
var _kb_moving := false
var _pad_aiming := false

func _ready() -> void:
	process_mode = Node.PROCESS_MODE_ALWAYS

func _process(delta: float) -> void:
	clock += delta
	if enabled:
		_keyboard_and_pad()

## True while the aim stick is pushed far enough to fire.
func firing() -> bool:
	return enabled and aim.length() >= FIRE_THRESHOLD

func press(action: String) -> void:
	if enabled:
		_buffer[action] = clock

## True (once) if [action] was pressed within the last [window] seconds.
func consume(action: String, window := BUFFER) -> bool:
	if _buffer.has(action) and clock - float(_buffer[action]) <= window:
		_buffer.erase(action)
		return true
	return false

func clear() -> void:
	_buffer.clear()
	move = Vector2.ZERO
	aim = Vector2.ZERO
	touch_move = false
	touch_aim = false
	_mouse_held = false

# ---- Keyboard, mouse and game pad (for playing on a computer, or a pad paired with the phone) ----

const KEY_ACTIONS := {
	KEY_SHIFT: "sprint", KEY_Q: "medkit", KEY_R: "reload", KEY_ESCAPE: "pause", KEY_P: "pause",
	KEY_E: "interact", KEY_SPACE: "sprint", KEY_M: "map", KEY_TAB: "map",
}

func _input(event: InputEvent) -> void:
	if not enabled:
		return
	if event is InputEventKey and not event.echo:
		var k: int = event.physical_keycode
		_keys[k] = event.pressed
		if event.pressed and KEY_ACTIONS.has(k):
			press(KEY_ACTIONS[k])
	elif event is InputEventMouseButton and event.button_index == MOUSE_BUTTON_LEFT and not touch_aim:
		# (only a real mouse: touches that the engine copies as mouse clicks are left to the touch screen)
		if event.device != -1:
			_mouse_held = event.pressed
	elif event is InputEventJoypadButton and event.pressed:
		match event.button_index:
			JOY_BUTTON_LEFT_STICK, JOY_BUTTON_LEFT_SHOULDER:
				press("sprint")
			JOY_BUTTON_X:
				press("reload")
			JOY_BUTTON_Y, JOY_BUTTON_RIGHT_STICK:
				press("medkit")
			JOY_BUTTON_A:
				press("interact")
			JOY_BUTTON_START:
				press("pause")
			JOY_BUTTON_BACK:
				press("map")

func _keyboard_and_pad() -> void:
	# Movement
	if not touch_move:
		var v := Vector2.ZERO
		if _keys.get(KEY_A, false) or _keys.get(KEY_LEFT, false): v.x -= 1.0
		if _keys.get(KEY_D, false) or _keys.get(KEY_RIGHT, false): v.x += 1.0
		if _keys.get(KEY_W, false) or _keys.get(KEY_UP, false): v.y += 1.0
		if _keys.get(KEY_S, false) or _keys.get(KEY_DOWN, false): v.y -= 1.0
		var ls := Vector2(Input.get_joy_axis(0, JOY_AXIS_LEFT_X), -Input.get_joy_axis(0, JOY_AXIS_LEFT_Y))
		if ls.length() > 0.18:
			v = ls
		# (only while keys or the stick are in use, and once more to stop, so tests and touch aren't overridden)
		if v != Vector2.ZERO:
			move = v.limit_length(1.0)
			_kb_moving = true
		elif _kb_moving:
			move = Vector2.ZERO
			_kb_moving = false
	# Aim
	if not touch_aim:
		var rs := Vector2(Input.get_joy_axis(0, JOY_AXIS_RIGHT_X), -Input.get_joy_axis(0, JOY_AXIS_RIGHT_Y))
		if rs.length() > 0.2:
			aim = rs.limit_length(1.0)
			_pad_aiming = true
		elif _mouse_held:
			var m := get_viewport().get_mouse_position() - player_screen
			aim = Vector2(m.x, -m.y).normalized() if m.length() > 4.0 else aim
		elif _pad_aiming:
			aim = Vector2.ZERO
			_pad_aiming = false
		elif not _mouse_held and aim != Vector2.ZERO and not _pad_aiming:
			aim = Vector2.ZERO
