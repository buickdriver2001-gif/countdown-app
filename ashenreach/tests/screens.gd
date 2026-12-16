extends SceneTree
# Renders a few pictures of the game (on a desktop with a screen) into shots/.

func _initialize() -> void:
	_run.call_deferred()

func _run() -> void:
	var main: Node = load("res://scenes/main.tscn").instantiate()
	root.add_child(main)
	var anim: AnimationPlayer = main.get_node("Knight").find_child("AnimationPlayer", true, false)
	if anim:
		anim.play("Idle")
	for i in 60:
		await process_frame
	DirAccess.make_dir_recursive_absolute(ProjectSettings.globalize_path("res://shots"))
	var img := root.get_viewport().get_texture().get_image()
	img.save_png(ProjectSettings.globalize_path("res://shots/main.png"))
	print("saved shots/main.png ", img.get_size())
	quit(0)
