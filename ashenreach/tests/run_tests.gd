extends SceneTree
# Headless checks: loads the game and checks it works. Prints "ALL TESTS PASSED" at the end, or the failures.

var failures := 0

func check(ok: bool, what: String) -> void:
	if ok:
		print("  ok   ", what)
	else:
		failures += 1
		print("  FAIL ", what)

func _initialize() -> void:
	_run.call_deferred()

func _run() -> void:
	load("res://tests/probe.gd").run(root)
	for i in 3:
		await process_frame
	var main: Node = load("res://scenes/main.tscn").instantiate()
	root.add_child(main)
	for i in 10:
		await process_frame
	var knight := main.get_node("Knight")
	var anim: AnimationPlayer = knight.find_child("AnimationPlayer", true, false)
	check(anim != null, "the knight has an AnimationPlayer")
	if anim:
		var names := anim.get_animation_list()
		print("  animations: ", names.size())
		check(names.has("Idle") and names.has("Dodge_Forward") and names.has("Block"), "the knight has idle, dodge and block animations")
		anim.play("Idle")
	for i in 30:
		await process_frame
	print("ALL TESTS PASSED" if failures == 0 else "TESTS FAILED: %d" % failures)
	quit(0 if failures == 0 else 1)
