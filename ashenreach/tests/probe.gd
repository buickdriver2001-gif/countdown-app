extends RefCounted
# One-off measurements of the imported models, printed into the test log: their node trees, animation lengths,
# how fast the sword hand moves through each attack (to set hit windows) and how far each dodge carries the hips.

static func tree(n: Node, depth := 0, max_depth := 7) -> void:
	if depth > max_depth:
		return
	var extra := ""
	if n is MeshInstance3D:
		extra = " aabb=%s" % str(n.get_aabb())
	if n is BoneAttachment3D:
		extra = " bone=%s" % n.bone_name
	if n is Skeleton3D:
		extra = " bones=%d" % n.get_bone_count()
	print("  ".repeat(depth), "- ", n.name, " [", n.get_class(), "]", extra)
	for c in n.get_children():
		tree(c, depth + 1, max_depth)

static func run(root: Node) -> void:
	for path in ["res://assets/characters/Knight.glb", "res://assets/characters/Skeleton_Warrior.glb"]:
		print("PROBE tree of ", path)
		var m: Node3D = load(path).instantiate()
		root.add_child(m)
		tree(m)
		var anim: AnimationPlayer = m.find_child("AnimationPlayer", true, false)
		var skel: Skeleton3D = m.find_child("Skeleton3D", true, false)
		if anim == null or skel == null:
			print("PROBE no anim/skeleton")
			continue
		var hand := skel.find_bone("hand.r")
		var hips := skel.find_bone("hips")
		print("PROBE bones: ", hand, " ", hips, " names: ", ", ".join(range(skel.get_bone_count()).map(func(i): return skel.get_bone_name(i))))
		for name in anim.get_animation_list():
			var a := anim.get_animation(name)
			var line := "PROBE anim %s len=%.3f loop=%d" % [name, a.length, a.loop_mode]
			var want_profile: bool = name.contains("Attack") or name.begins_with("Dodge") or name.begins_with("Block") or name.contains("Hit") or name.contains("Death") or name.contains("Jump_Chop") or name.contains("Spellcast_Shoot") or name.contains("Ranged_Shoot")
			if want_profile:
				anim.play(name)
				var prev := Vector3.ZERO
				var speeds: Array[String] = []
				var hipsx: Array[String] = []
				var t := 0.0
				var first := true
				while t <= a.length + 0.001:
					anim.seek(t, true)
					var hp: Vector3 = skel.get_bone_global_pose(hand).origin
					var hip: Vector3 = skel.get_bone_global_pose(hips).origin
					if not first:
						speeds.append("%.1f" % ((hp - prev).length() / (1.0 / 30.0)))
					hipsx.append("(%.2f,%.2f,%.2f)" % [hip.x, hip.y, hip.z])
					prev = hp
					first = false
					t += 1.0 / 30.0
				line += "\n    hand speed m/s per 1/30 s: " + " ".join(speeds)
				if name.begins_with("Dodge") or name.contains("Jump_Chop") or name.contains("Death") or name.contains("Attack_Spin"):
					line += "\n    hips: " + " ".join(hipsx.slice(0, hipsx.size(), 3))
				anim.stop()
			print(line)
		m.queue_free()
	for w in ["sword_1handed", "sword_2handed", "axe_1handed", "axe_2handed", "shield_round", "Skeleton_Blade", "Skeleton_Axe", "Skeleton_Crossbow", "Skeleton_Shield_Small_A", "Skeleton_Arrow"]:
		var s: Node3D = load("res://assets/weapons/%s.gltf" % w).instantiate()
		root.add_child(s)
		print("PROBE weapon ", w)
		tree(s, 1, 4)
		s.queue_free()
