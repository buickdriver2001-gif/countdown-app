class_name Batcher
extends Node3D
## Draws thousands of copies of the city's models cheaply. Copies are grouped by model and by area of the city
## into one MultiMesh each, so whole areas off screen are skipped by the renderer.

const CHUNK := 44.0

## Materials showing lit rooms behind windows (they glow at night).
static var window_materials: Array[StandardMaterial3D] = []
static var _seen_materials := {}

var _lists := {}

## Adds a copy of the model at [path], placed by [xf] (which already includes any fitting).
func add(path: String, xf: Transform3D, shadow := true) -> void:
	var cx := int(floor(xf.origin.x / CHUNK))
	var cz := int(floor(xf.origin.z / CHUNK))
	var key := "%s|%d|%d|%d" % [path, cx, cz, 1 if shadow else 0]
	if not _lists.has(key):
		_lists[key] = {"path": path, "shadow": shadow, "xforms": []}
	(_lists[key]["xforms"] as Array).append(xf)

## Makes the MultiMeshes (call once after every add).
func build() -> void:
	for key: String in _lists.keys():
		var entry: Dictionary = _lists[key]
		var path: String = entry["path"]
		var xforms: Array = entry["xforms"]
		for part: Array in MeshKit.parts(path):
			var mesh: Mesh = part[0]
			var offset: Transform3D = part[1]
			_note_materials(mesh)
			var mm := MultiMesh.new()
			mm.transform_format = MultiMesh.TRANSFORM_3D
			mm.mesh = mesh
			mm.instance_count = xforms.size()
			for i in xforms.size():
				mm.set_instance_transform(i, (xforms[i] as Transform3D) * offset)
			var mmi := MultiMeshInstance3D.new()
			mmi.multimesh = mm
			mmi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_ON if entry["shadow"] else GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
			add_child(mmi)
	_lists.clear()

static func _note_materials(mesh: Mesh) -> void:
	for s in mesh.get_surface_count():
		var m := mesh.surface_get_material(s)
		if m == null or _seen_materials.has(m.get_instance_id()):
			continue
		_seen_materials[m.get_instance_id()] = true
		if m is StandardMaterial3D:
			var sm := m as StandardMaterial3D
			var tex := sm.albedo_texture
			if tex != null and "lit_interior" in tex.resource_path:
				window_materials.append(sm)
