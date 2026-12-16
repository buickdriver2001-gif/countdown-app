extends Node
## Every control the player has (the touch screen, a keyboard and mouse, or a game pad) gathered in one place. The
## player reads this, never the devices. Button presses are buffered briefly, so a press a moment before the knight
## is ready still counts (as in the games this plays like).

const BUFFER := 0.3

## Movement: x is right, y is forward (camera-relative), length 0..1.
var move := Vector2.ZERO
## Camera turn gathered since the camera last read it (degrees).
var look := Vector2.ZERO
var block_held := false
var dodge_held := false
## Seconds the dodge button has been held (sprinting starts past a moment).
var dodge_held_for := 0.0
## Set by the touch screen while it is moving the knight, so the keyboard doesn't fight it.
var touch_move := false
var enabled := true

var clock := 0.0
var _buffer := {}
var _keys := {}

func _process(delta: float) -> void:
	clock += delta
	if dodge_held:
		dodge_held_for += delta
	else:
		dodge_held_for = 0.0
	_keyboard()

func press(action: String) -> void:
	if enabled:
		_buffer[action] = clock

## True (once) if [action] was pressed within the last [window] seconds.
func consume(action: String, window := BUFFER) -> bool:
	if _buffer.has(action) and clock - float(_buffer[action]) <= window:
		_buffer.erase(action)
		return true
	return false

func pending(action: String, window := BUFFER) -> bool:
	return _buffer.has(action) and clock - float(_buffer[action]) <= window

func take_look() -> Vector2:
	var l := look
	look = Vector2.ZERO
	return l

func clear() -> void:
	_buffer.clear()
	move = Vector2.ZERO
	look = Vector2.ZERO
	block_held = false
	dodge_held = false
	dodge_held_for = 0.0

# ---- Keyboard, mouse and game pad (for playing on a computer, and for a pad paired with the phone) ----

const KEY_ACTIONS := {
	KEY_J: "attack", KEY_K: "heavy", KEY_P: "parry", KEY_TAB: "lock", KEY_E: "interact", KEY_R: "flask",
	KEY_ESCAPE: "menu",
}

func _input(event: InputEvent) -> void:
	if not enabled:
		return
	if event is InputEventKey and not event.echo:
		var k: int = event.physical_keycode
		_keys[k] = event.pressed
		if event.pressed and KEY_ACTIONS.has(k):
			press(KEY_ACTIONS[k])
		if k == KEY_SPACE:
			if event.pressed:
				dodge_held = true
			else:
				if dodge_held and dodge_held_for < 0.28:
					press("dodge")
				dodge_held = false
		if k == KEY_L or k == KEY_SHIFT:
			block_held = event.pressed
	elif event is InputEventJoypadButton:
		match event.button_index:
			JOY_BUTTON_RIGHT_SHOULDER:
				if event.pressed: press("attack")
			JOY_BUTTON_LEFT_SHOULDER:
				block_held = event.pressed
			JOY_BUTTON_B:
				if event.pressed:
					dodge_held = true
				else:
					if dodge_held and dodge_held_for < 0.28:
						press("dodge")
					dodge_held = false
			JOY_BUTTON_RIGHT_STICK:
				if event.pressed: press("lock")
			JOY_BUTTON_A:
				if event.pressed: press("interact")
			JOY_BUTTON_X:
				if event.pressed: press("flask")
			JOY_BUTTON_START:
				if event.pressed: press("menu")
	elif event is InputEventJoypadMotion:
		if event.axis == JOY_AXIS_TRIGGER_RIGHT and event.axis_value > 0.6:
			press("heavy")
		if event.axis == JOY_AXIS_TRIGGER_LEFT and event.axis_value > 0.6:
			press("parry")
	elif event is InputEventMouseMotion and Input.mouse_mode == Input.MOUSE_MODE_CAPTURED:
		look += event.relative * 0.15

func _keyboard() -> void:
	if touch_move:
		return
	var v := Vector2.ZERO
	if _keys.get(KEY_A, false): v.x -= 1.0
	if _keys.get(KEY_D, false): v.x += 1.0
	if _keys.get(KEY_W, false): v.y += 1.0
	if _keys.get(KEY_S, false): v.y -= 1.0
	var pad := Vector2(Input.get_joy_axis(0, JOY_AXIS_LEFT_X), -Input.get_joy_axis(0, JOY_AXIS_LEFT_Y))
	if pad.length() > 0.18:
		v = pad
	var rs := Vector2(Input.get_joy_axis(0, JOY_AXIS_RIGHT_X), Input.get_joy_axis(0, JOY_AXIS_RIGHT_Y))
	if rs.length() > 0.18:
		look += rs * 3.2
	# (only while keys or the stick are in use, and once more to stop, so touch and tests aren't overridden)
	if v != Vector2.ZERO:
		move = v.limit_length(1.0)
		_kb_moving = true
	elif _kb_moving:
		move = Vector2.ZERO
		_kb_moving = false

var _kb_moving := false
