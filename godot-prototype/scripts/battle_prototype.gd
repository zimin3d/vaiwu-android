extends Node3D

const ALL_HEROINES := [
	{"slug": "rin",     "name": "Rin",     "role": "Fire AoE",     "foot_y": 194.0, "atb_rate": 0.27, "atk_dur": 0.64, "idle_fps": 7.4, "spd": "Mid",   "color": Color(1.00, 0.42, 0.30), "ult": "CRIMSON EXPLOSION!"},
	{"slug": "akane",   "name": "Akane",   "role": "Fire Claw",    "foot_y": 189.0, "atb_rate": 0.36, "atk_dur": 0.52, "idle_fps": 8.6, "spd": "Fast",  "color": Color(1.00, 0.56, 0.22), "ult": "BLAZING FOX FANG!"},
	{"slug": "vesper",  "name": "Vesper",  "role": "Dark Hex",     "foot_y": 187.0, "atb_rate": 0.20, "atk_dur": 0.74, "idle_fps": 6.4, "spd": "Heavy", "color": Color(0.72, 0.36, 1.00), "ult": "ABYSSAL ECLIPSE!"},
	{"slug": "aoi",     "name": "Aoi",     "role": "Water Mage",   "foot_y": 191.0, "atb_rate": 0.25, "atk_dur": 0.66, "idle_fps": 7.0, "spd": "Mid",   "color": Color(0.30, 0.76, 1.00), "ult": "TIDAL TEMPEST!"},
	{"slug": "hina",    "name": "Hina",    "role": "Wind Striker", "foot_y": 191.0, "atb_rate": 0.42, "atk_dur": 0.46, "idle_fps": 9.2, "spd": "Fast",  "color": Color(0.42, 0.92, 0.58), "ult": "GALE PALM STORM!"},
	{"slug": "yuki",    "name": "Yuki",    "role": "Sakura Heal",  "foot_y": 191.0, "atb_rate": 0.23, "atk_dur": 0.68, "idle_fps": 6.8, "spd": "Mid",   "color": Color(0.84, 0.62, 1.00), "ult": "SAKURA BLESSING!"},
	{"slug": "unicorn", "name": "Unicorn", "role": "Light Buff",   "foot_y": 194.0, "atb_rate": 0.29, "atk_dur": 0.60, "idle_fps": 7.8, "spd": "Mid",   "color": Color(1.00, 0.90, 0.44), "ult": "STARLIGHT RADIANCE!"},
	{"slug": "kolobok", "name": "Kolobok", "role": "Earth Tank",   "foot_y": 134.0, "atb_rate": 0.18, "atk_dur": 0.78, "idle_fps": 6.0, "spd": "Heavy", "color": Color(0.96, 0.74, 0.26), "ult": "GOLDEN CRUST SLAM!"},
]

const STAGES := [
	{"name": "Ruins",       "bg": "res://assets/backgrounds/party_bg_ruins_pano.png",  "floor": "res://assets/floors/floor_ruins.png",  "part_col": Color(0.55, 0.95, 1.00, 0.85)},
	{"name": "Forest",      "bg": "res://assets/backgrounds/party_bg_forest_pano.png", "floor": "res://assets/floors/floor_forest.png", "part_col": Color(1.00, 0.95, 0.58, 0.85)},
	{"name": "Dragon Lair", "bg": "res://assets/backgrounds/party_bg_dragon_pano.png", "floor": "res://assets/floors/floor_dragon.png", "part_col": Color(1.00, 0.52, 0.22, 0.90)},
]

# Real 3D floor coordinates (Y = 0.0 is the exact stone floor!)
const HERO_SLOTS_3D := [
	Vector3(1.65, 0.0, -0.95),
	Vector3(2.85, 0.0,  0.65),
	Vector3(3.95, 0.0, -0.35),
]

const ENEMY_SLOTS_3D := [
	{"name": "Slime", "base": "monster_slime_side", "pos": Vector3(-3.70, 0.0, -0.45), "fly": 0.0,  "height": 1.40, "atb_rate": 0.19, "hp": 380.0},
	{"name": "Golem", "base": "monster_golem_side", "pos": Vector3(-2.10, 0.0,  0.60), "fly": 0.0,  "height": 2.15, "atb_rate": 0.12, "hp": 580.0},
	{"name": "Bat",   "base": "monster_bat_side",   "pos": Vector3(-2.95, 0.0, -1.05), "fly": 1.15, "height": 1.25, "atb_rate": 0.24, "hp": 320.0},
]

var _cam: Camera3D
var _bg_mesh: MeshInstance3D
var _bg_mat: StandardMaterial3D
var _floor_mesh: MeshInstance3D
var _floor_mat: StandardMaterial3D
var _target_ring: Sprite3D
var _active_ring: Sprite3D
var _hit_particles: CPUParticles3D
var _ambient_particles: CPUParticles3D
var _ult_particles: CPUParticles3D
var _ult_pillar: MeshInstance3D
var _ult_pillar_mat: StandardMaterial3D
var _ult_shockwave: Sprite3D
var _ult_aura_ring: Sprite3D

var _ui_layer: CanvasLayer
var _battle_hud: Control
var _setup_panel: Control
var _setup_slot_cards: Array = []
var _setup_roster_btns: Array = []
var _setup_stage_btn: Button
var _setup_start_btn: Button

var _dim_overlay: ColorRect
var _cutin_panel: Panel
var _cutin_portrait: TextureRect
var _cutin_label: Label
var _wave_label: Label
var _timer_label: Label
var _btn_auto: Button
var _btn_speed: Button
var _btn_cam: Button
var _btn_atk: Button
var _btn_s1: Button
var _btn_s2: Button
var _btn_ult: Button

var _portraits: Dictionary = {}
var _selected_indices: Array[int] = [0, 1, 4] # Default: Rin, Akane, Hina
var _in_battle := false

var _hero_cards: Array = []
var _heroes: Array = []
var _enemies: Array = []
var _float_texts: Array = []

var _stage_idx := 0
var _target_enemy_idx := 1
var _active_hero_idx := 0
var _auto_battle := false
var _speed_mult := 1.0
var _low_angle_cam := false
var _wave := 1
var _battle_time := 90.0
var _elapsed := 0.0
var _shake_timer := 0.0
var _ult_cam_timer := 0.0
var _ult_cam_pos := Vector3(0, 2.7, 9.6)
var _ult_cam_look := Vector3(0, 1.35, 0)
var _ult_seq_timer := 0.0
var _ult_seq_dur := 1.35
var _ult_seq_hero_idx := -1
var _ult_seq_color := Color(1.0, 0.8, 0.2)
var _ult_impact_done := false
var _cutin_timer := 0.0


func _ready() -> void:
	_load_portraits()
	_build_environment_and_camera()
	_build_arena_3d()
	_build_particles_3d()
	_build_rings_3d()
	_build_ui()
	_build_party_setup_ui()
	_spawn_squad()
	_spawn_enemies()
	_show_party_setup()


func _load_portraits() -> void:
	for spec in ALL_HEROINES:
		var slug: String = String(spec["slug"])
		var tex := load("res://assets/portraits/portrait_%s.png" % slug) as Texture2D
		if tex != null:
			_portraits[slug] = tex


func _build_environment_and_camera() -> void:
	var env := Environment.new()
	env.background_mode = Environment.BG_COLOR
	env.background_color = Color(0.05, 0.04, 0.10)
	env.ambient_light_source = Environment.AMBIENT_SOURCE_COLOR
	env.ambient_light_color = Color(0.85, 0.85, 0.95)
	env.ambient_light_energy = 1.15
	var we := WorldEnvironment.new()
	we.environment = env
	add_child(we)

	var sun := DirectionalLight3D.new()
	sun.rotation_degrees = Vector3(-42, 28, 0)
	sun.light_energy = 1.15
	add_child(sun)

	_cam = Camera3D.new()
	_cam.fov = 38.0
	_cam.position = Vector3(0.0, 2.70, 9.60)
	add_child(_cam)
	_cam.look_at(Vector3(0.0, 1.25, 0.0), Vector3.UP)


func _make_circle_tex(col: Color, ring_only: bool) -> ImageTexture:
	var sz := 128
	var img := Image.create(sz, sz, false, Image.FORMAT_RGBA8)
	var c := float(sz) * 0.5
	for y in sz:
		for x in sz:
			var dx := (x - c) / c
			var dy := (y - c) / c
			var r := sqrt(dx * dx + dy * dy)
			var a := 0.0
			if ring_only:
				if r <= 1.0 and r >= 0.78:
					a = 1.0 - abs(r - 0.89) / 0.11
			else:
				if r <= 1.0:
					a = clampf(1.0 - r * r, 0.0, 1.0)
			img.set_pixel(x, y, Color(col.r, col.g, col.b, col.a * a))
	return ImageTexture.create_from_image(img)


func _make_floor_tex(base_col: Color, line_col: Color) -> ImageTexture:
	var sz := 256
	var img := Image.create(sz, sz, false, Image.FORMAT_RGBA8)
	for y in sz:
		for x in sz:
			var border: bool = (x < 4 or y < 4 or absi(x - 128) < 2 or absi(y - 128) < 2)
			var noise := sin(float(x) * 0.17) * cos(float(y) * 0.19) * 0.04
			var col := Color(
				clampf(base_col.r + noise, 0.0, 1.0),
				clampf(base_col.g + noise, 0.0, 1.0),
				clampf(base_col.b + noise, 0.0, 1.0),
				1.0
			)
			if border:
				col = col.lerp(Color(line_col.r, line_col.g, line_col.b, 1.0), line_col.a)
			img.set_pixel(x, y, col)
	return ImageTexture.create_from_image(img)


func _build_curved_backdrop_mesh(radius: float, height: float, y_bottom: float, arc_deg: float, segments: int) -> ArrayMesh:
	var st := SurfaceTool.new()
	st.begin(Mesh.PRIMITIVE_TRIANGLES)
	var half_rad: float = deg_to_rad(arc_deg * 0.5)
	for i in segments:
		var t0: float = float(i) / float(segments)
		var t1: float = float(i + 1) / float(segments)
		var a0: float = lerpf(-half_rad, half_rad, t0)
		var a1: float = lerpf(-half_rad, half_rad, t1)

		var x0: float = sin(a0) * radius
		var z0: float = -cos(a0) * radius
		var x1: float = sin(a1) * radius
		var z1: float = -cos(a1) * radius

		var p00 := Vector3(x0, y_bottom, z0)
		var p10 := Vector3(x1, y_bottom, z1)
		var p01 := Vector3(x0, y_bottom + height, z0)
		var p11 := Vector3(x1, y_bottom + height, z1)

		# Tri 1
		st.set_uv(Vector2(t0, 1.0)); st.add_vertex(p00)
		st.set_uv(Vector2(t1, 1.0)); st.add_vertex(p10)
		st.set_uv(Vector2(t1, 0.0)); st.add_vertex(p11)
		# Tri 2
		st.set_uv(Vector2(t0, 1.0)); st.add_vertex(p00)
		st.set_uv(Vector2(t1, 0.0)); st.add_vertex(p11)
		st.set_uv(Vector2(t0, 0.0)); st.add_vertex(p01)
	return st.commit()


func _build_arena_3d() -> void:
	# Real 3D floor plane at Y = 0.0
	_floor_mesh = MeshInstance3D.new()
	var plane := PlaneMesh.new()
	plane.size = Vector2(30.0, 12.0)
	_floor_mesh.mesh = plane
	_floor_mesh.position = Vector3(0.0, 0.0, 0.0)
	_floor_mat = StandardMaterial3D.new()
	_floor_mat.uv1_scale = Vector3(8.0, 3.2, 1.0)
	_floor_mat.roughness = 0.85
	_floor_mesh.material_override = _floor_mat
	add_child(_floor_mesh)

	# 170-degree curved panoramic 3D backdrop wrapping around the arena (no edges visible during 3D camera swoop!)
	_bg_mesh = MeshInstance3D.new()
	_bg_mesh.mesh = _build_curved_backdrop_mesh(11.5, 10.5, -0.6, 170.0, 36)
	_bg_mesh.position = Vector3(0.0, 0.0, 2.2)
	_bg_mat = StandardMaterial3D.new()
	_bg_mat.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	_bg_mat.cull_mode = BaseMaterial3D.CULL_DISABLED
	_bg_mesh.material_override = _bg_mat
	add_child(_bg_mesh)

	_apply_stage()


func _apply_stage() -> void:
	var st: Dictionary = STAGES[_stage_idx]
	var tex := load(String(st["bg"])) as Texture2D
	if tex != null:
		_bg_mat.albedo_texture = tex
	var ftex := load(String(st["floor"])) as Texture2D
	if ftex != null:
		_floor_mat.albedo_texture = ftex
	if _ambient_particles != null and _ambient_particles.mesh != null:
		var pm := (_ambient_particles.mesh as QuadMesh).material as StandardMaterial3D
		if pm != null:
			pm.albedo_color = st["part_col"] as Color


func _build_particles_3d() -> void:
	_ambient_particles = CPUParticles3D.new()
	_ambient_particles.position = Vector3(0.0, 1.8, 0.0)
	_ambient_particles.amount = 36
	_ambient_particles.lifetime = 4.5
	_ambient_particles.emission_shape = CPUParticles3D.EMISSION_SHAPE_BOX
	_ambient_particles.emission_box_extents = Vector3(6.5, 2.2, 2.2)
	_ambient_particles.direction = Vector3(0, 1, 0)
	_ambient_particles.gravity = Vector3(0, 0.15, 0)
	_ambient_particles.initial_velocity_min = 0.15
	_ambient_particles.initial_velocity_max = 0.45
	var quad := QuadMesh.new()
	quad.size = Vector2(0.28, 0.28)
	var pmat := StandardMaterial3D.new()
	pmat.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	pmat.billboard_mode = BaseMaterial3D.BILLBOARD_ENABLED
	pmat.albedo_texture = load("res://assets/particles/particle_orb.png") as Texture2D
	pmat.albedo_color = STAGES[_stage_idx]["part_col"] as Color
	pmat.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	pmat.blend_mode = BaseMaterial3D.BLEND_MODE_ADD
	quad.material = pmat
	_ambient_particles.mesh = quad
	add_child(_ambient_particles)

	_hit_particles = CPUParticles3D.new()
	_hit_particles.emitting = false
	_hit_particles.one_shot = true
	_hit_particles.explosiveness = 0.92
	_hit_particles.amount = 36
	_hit_particles.lifetime = 0.48
	_hit_particles.spread = 180.0
	_hit_particles.gravity = Vector3(0, -3.0, 0)
	_hit_particles.initial_velocity_min = 2.2
	_hit_particles.initial_velocity_max = 5.6
	var hquad := QuadMesh.new()
	hquad.size = Vector2(0.55, 0.55)
	var hmat := StandardMaterial3D.new()
	hmat.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	hmat.billboard_mode = BaseMaterial3D.BILLBOARD_ENABLED
	hmat.albedo_texture = load("res://assets/particles/particle_star.png") as Texture2D
	hmat.vertex_color_use_as_albedo = true
	hmat.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	hmat.blend_mode = BaseMaterial3D.BLEND_MODE_ADD
	hquad.material = hmat
	_hit_particles.mesh = hquad
	add_child(_hit_particles)

	# Dedicated Ultimate VFX: massive 80-star elemental burst
	_ult_particles = CPUParticles3D.new()
	_ult_particles.emitting = false
	_ult_particles.one_shot = true
	_ult_particles.explosiveness = 0.88
	_ult_particles.amount = 80
	_ult_particles.lifetime = 0.78
	_ult_particles.spread = 180.0
	_ult_particles.gravity = Vector3(0, -1.8, 0)
	_ult_particles.initial_velocity_min = 3.2
	_ult_particles.initial_velocity_max = 8.4
	var uquad := QuadMesh.new()
	uquad.size = Vector2(0.85, 0.85)
	var umat := StandardMaterial3D.new()
	umat.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	umat.billboard_mode = BaseMaterial3D.BILLBOARD_ENABLED
	umat.albedo_texture = load("res://assets/particles/particle_star.png") as Texture2D
	umat.vertex_color_use_as_albedo = true
	umat.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	umat.blend_mode = BaseMaterial3D.BLEND_MODE_ADD
	uquad.material = umat
	_ult_particles.mesh = uquad
	add_child(_ult_particles)

	# Dedicated Ultimate VFX: vertical 3D elemental light pillar onto enemies
	_ult_pillar = MeshInstance3D.new()
	var cyl := CylinderMesh.new()
	cyl.top_radius = 1.65
	cyl.bottom_radius = 2.15
	cyl.height = 12.0
	_ult_pillar.mesh = cyl
	_ult_pillar_mat = StandardMaterial3D.new()
	_ult_pillar_mat.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	_ult_pillar_mat.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	_ult_pillar_mat.blend_mode = BaseMaterial3D.BLEND_MODE_ADD
	_ult_pillar_mat.cull_mode = BaseMaterial3D.CULL_DISABLED
	_ult_pillar_mat.albedo_color = Color(1.0, 0.85, 0.35, 0.0)
	_ult_pillar.material_override = _ult_pillar_mat
	_ult_pillar.position = Vector3(-2.9, 6.0, -0.3)
	_ult_pillar.visible = false
	add_child(_ult_pillar)

	# Dedicated Ultimate VFX: expanding 3D floor shockwave ring
	_ult_shockwave = Sprite3D.new()
	_ult_shockwave.texture = _make_circle_tex(Color(1.0, 1.0, 1.0, 0.95), true)
	_ult_shockwave.rotation_degrees = Vector3(-90, 0, 0)
	_ult_shockwave.pixel_size = 0.016
	_ult_shockwave.shaded = false
	_ult_shockwave.visible = false
	add_child(_ult_shockwave)

	# Dedicated Ultimate VFX: glowing magic aura circle under casting heroine
	_ult_aura_ring = Sprite3D.new()
	_ult_aura_ring.texture = _make_circle_tex(Color(1.0, 1.0, 1.0, 0.95), true)
	_ult_aura_ring.rotation_degrees = Vector3(-90, 0, 0)
	_ult_aura_ring.pixel_size = 0.020
	_ult_aura_ring.shaded = false
	_ult_aura_ring.visible = false
	add_child(_ult_aura_ring)


func _build_rings_3d() -> void:
	_target_ring = Sprite3D.new()
	_target_ring.texture = _make_circle_tex(Color(1.0, 0.28, 0.28, 0.92), true)
	_target_ring.rotation_degrees = Vector3(-90, 0, 0)
	_target_ring.pixel_size = 0.014
	_target_ring.shaded = false
	add_child(_target_ring)

	_active_ring = Sprite3D.new()
	_active_ring.texture = _make_circle_tex(Color(1.0, 0.86, 0.24, 0.95), true)
	_active_ring.rotation_degrees = Vector3(-90, 0, 0)
	_active_ring.pixel_size = 0.015
	_active_ring.shaded = false
	add_child(_active_ring)


func _spawn_squad() -> void:
	for h in _heroes:
		if is_instance_valid(h["root"]):
			h["root"].queue_free()
	_heroes.clear()

	for i in 3:
		var idx: int = _selected_indices[i] if i < _selected_indices.size() else i
		var spec: Dictionary = ALL_HEROINES[clampi(idx, 0, ALL_HEROINES.size() - 1)]
		var base_pos: Vector3 = HERO_SLOTS_3D[i]

		var idle_frames: Array[Texture2D] = []
		var atk_frames: Array[Texture2D] = []
		for f in 8:
			var t_i := load("res://assets/sprites/sprite_%s_battle_idle_%02d.png" % [spec["slug"], f]) as Texture2D
			var t_a := load("res://assets/sprites/sprite_%s_battle_attack_%02d.png" % [spec["slug"], f]) as Texture2D
			if t_i != null: idle_frames.append(t_i)
			if t_a != null: atk_frames.append(t_a)

		var root := Node3D.new()
		root.position = base_pos
		add_child(root)

		var foot_y := float(spec["foot_y"])
		var sh := Sprite3D.new()
		if idle_frames.size() > 0:
			sh.texture = idle_frames[0]
		sh.pixel_size = 0.0068
		sh.centered = true
		sh.offset = Vector2(0, foot_y)
		sh.rotation_degrees = Vector3(-90.0, 18.0, 0.0)
		sh.scale = Vector3(1.0, 0.44, 1.0)
		sh.position = Vector3(0, 0.015, 0)
		sh.modulate = Color(0.03, 0.02, 0.08, 0.42)
		sh.shaded = false
		sh.double_sided = true
		sh.render_priority = 1
		root.add_child(sh)

		var spr := Sprite3D.new()
		if idle_frames.size() > 0:
			spr.texture = idle_frames[0]
		spr.pixel_size = 0.0068
		spr.centered = true
		spr.offset = Vector2(0, foot_y)
		spr.shaded = false
		spr.billboard = BaseMaterial3D.BILLBOARD_FIXED_Y
		root.add_child(spr)

		_heroes.append({
			"slug": spec["slug"],
			"name": spec["name"],
			"role": spec["role"],
			"spd": spec["spd"],
			"ult": spec["ult"],
			"color": spec["color"],
			"atb_rate": float(spec["atb_rate"]),
			"atk_dur": float(spec["atk_dur"]),
			"idle_fps": float(spec["idle_fps"]),
			"idle": idle_frames,
			"attack": atk_frames,
			"root": root,
			"sprite": spr,
			"shadow": sh,
			"base_pos": base_pos,
			"hp": 220.0,
			"max_hp": 220.0,
			"atb": 0.20 + i * 0.28,
			"super": 45.0 + i * 20.0,
			"s1_cd": 0.0,
			"s2_cd": 0.0,
			"atk_timer": 0.0,
			"hit_flash": 0.0,
		})
	_active_hero_idx = 0


func _spawn_enemies() -> void:
	for e in _enemies:
		if is_instance_valid(e["root"]):
			e["root"].queue_free()
	_enemies.clear()

	for i in ENEMY_SLOTS_3D.size():
		var d: Dictionary = ENEMY_SLOTS_3D[i]
		var base_pos: Vector3 = d["pos"]
		var fly := float(d["fly"])

		var frames: Array[Texture2D] = []
		var t0 := load("res://assets/sprites/%s.png" % d["base"]) as Texture2D
		if t0 != null: frames.append(t0)
		for k in range(1, 4):
			var tk := load("res://assets/sprites/%s_%02d.png" % [d["base"], k]) as Texture2D
			if tk != null: frames.append(tk)

		var root := Node3D.new()
		root.position = base_pos
		add_child(root)

		var target_h := float(d["height"])
		var init_tex: Texture2D = frames[0] if frames.size() > 0 else null
		var init_ps: float = target_h / float(init_tex.get_height()) if init_tex != null else 0.005
		var init_off: float = float(init_tex.get_height()) * 0.44 if init_tex != null else 155.0

		var sh := Sprite3D.new()
		sh.texture = init_tex
		sh.flip_h = false
		sh.centered = true
		sh.offset = Vector2(0, init_off)
		sh.pixel_size = init_ps
		sh.rotation_degrees = Vector3(-90.0, 18.0, 0.0)
		sh.scale = Vector3(0.85, 0.36, 1.0) if fly > 0.0 else Vector3(1.0, 0.44, 1.0)
		sh.position = Vector3(0, 0.015, -0.22 if fly > 0.0 else 0.0)
		sh.modulate = Color(0.03, 0.02, 0.08, 0.25 if fly > 0.0 else 0.42)
		sh.shaded = false
		sh.double_sided = true
		sh.render_priority = 1
		root.add_child(sh)

		var spr := Sprite3D.new()
		spr.texture = init_tex
		spr.pixel_size = init_ps
		spr.flip_h = false # already drawn in 3/4 side profile facing right toward heroines!
		spr.centered = true
		spr.offset = Vector2(0, init_off)
		spr.position = Vector3(0, fly, 0)
		spr.shaded = false
		spr.billboard = BaseMaterial3D.BILLBOARD_FIXED_Y
		root.add_child(spr)

		_enemies.append({
			"name": d["name"],
			"frames": frames,
			"root": root,
			"sprite": spr,
			"shadow": sh,
			"height": target_h,
			"atb_rate": float(d["atb_rate"]),
			"base_pos": base_pos,
			"fly": fly,
			"hp": float(d["hp"]),
			"max_hp": float(d["hp"]),
			"atb": 0.15 + i * 0.27,
			"hit_flash": 0.0,
		})
	_target_enemy_idx = 1


func _build_ui() -> void:
	_ui_layer = CanvasLayer.new()
	add_child(_ui_layer)

	_battle_hud = Control.new()
	_battle_hud.set_anchors_preset(Control.PRESET_FULL_RECT)
	_battle_hud.mouse_filter = Control.MOUSE_FILTER_IGNORE
	_ui_layer.add_child(_battle_hud)

	_dim_overlay = ColorRect.new()
	_dim_overlay.color = Color(0.02, 0.01, 0.06, 0.0)
	_dim_overlay.set_anchors_preset(Control.PRESET_FULL_RECT)
	_dim_overlay.mouse_filter = Control.MOUSE_FILTER_IGNORE
	_battle_hud.add_child(_dim_overlay)

	# Top bar
	var top_bar := Panel.new()
	top_bar.set_anchors_preset(Control.PRESET_TOP_WIDE)
	top_bar.offset_bottom = 92
	var ts := StyleBoxFlat.new()
	ts.bg_color = Color(0.06, 0.06, 0.12, 0.82)
	top_bar.add_theme_stylebox_override("panel", ts)
	_battle_hud.add_child(top_bar)

	_wave_label = Label.new()
	_wave_label.position = Vector2(28, 22)
	_wave_label.add_theme_font_size_override("font_size", 34)
	_wave_label.add_theme_color_override("font_color", Color(0.95, 0.96, 1.0))
	top_bar.add_child(_wave_label)

	_timer_label = Label.new()
	_timer_label.position = Vector2(680, 22)
	_timer_label.add_theme_font_size_override("font_size", 34)
	_timer_label.add_theme_color_override("font_color", Color(1.0, 0.90, 0.45))
	top_bar.add_child(_timer_label)

	var top_btns := HBoxContainer.new()
	top_btns.set_anchors_preset(Control.PRESET_TOP_RIGHT)
	top_btns.offset_left = -990
	top_btns.offset_top = 14
	top_btns.offset_right = -24
	top_btns.offset_bottom = 78
	top_btns.alignment = BoxContainer.ALIGNMENT_END
	top_btns.add_theme_constant_override("separation", 12)
	top_bar.add_child(top_btns)

	var btn_stage := _make_pill_btn("Stage", Color(0.24, 0.32, 0.56), 145)
	btn_stage.pressed.connect(func():
		_stage_idx = (_stage_idx + 1) % STAGES.size()
		_apply_stage()
	)
	top_btns.add_child(btn_stage)

	var btn_party := _make_pill_btn("Party", Color(0.46, 0.26, 0.58), 145)
	btn_party.pressed.connect(_show_party_setup)
	top_btns.add_child(btn_party)

	_btn_cam = _make_pill_btn("Cam: 3D", Color(0.24, 0.44, 0.54), 170)
	_btn_cam.pressed.connect(func():
		_low_angle_cam = not _low_angle_cam
		_btn_cam.text = "Cam: Low" if _low_angle_cam else "Cam: 3D"
	)
	top_btns.add_child(_btn_cam)

	_btn_speed = _make_pill_btn("1x", Color(0.26, 0.28, 0.40), 115)
	_btn_speed.pressed.connect(func():
		_speed_mult = 2.0 if _speed_mult < 1.5 else 1.0
		_btn_speed.text = "2x" if _speed_mult > 1.5 else "1x"
	)
	top_btns.add_child(_btn_speed)

	_btn_auto = _make_pill_btn("AUTO: OFF", Color(0.18, 0.54, 0.34), 220)
	_btn_auto.pressed.connect(func():
		_auto_battle = not _auto_battle
		_btn_auto.text = "AUTO: ON" if _auto_battle else "AUTO: OFF"
	)
	top_btns.add_child(_btn_auto)

	# Bottom KonoFan HUD dock
	var bot_bar := Panel.new()
	bot_bar.set_anchors_preset(Control.PRESET_BOTTOM_WIDE)
	bot_bar.offset_top = -182
	var bs := StyleBoxFlat.new()
	bs.bg_color = Color(0.05, 0.05, 0.11, 0.90)
	bs.border_width_top = 2
	bs.border_color = Color(0.32, 0.44, 0.68, 0.65)
	bot_bar.add_theme_stylebox_override("panel", bs)
	_battle_hud.add_child(bot_bar)

	var bot_row := HBoxContainer.new()
	bot_row.set_anchors_preset(Control.PRESET_FULL_RECT)
	bot_row.offset_left = 20
	bot_row.offset_top = 14
	bot_row.offset_right = -20
	bot_row.offset_bottom = -14
	bot_row.add_theme_constant_override("separation", 14)
	bot_bar.add_child(bot_row)

	var cards_box := HBoxContainer.new()
	cards_box.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	cards_box.size_flags_stretch_ratio = 1.15
	cards_box.add_theme_constant_override("separation", 12)
	bot_row.add_child(cards_box)

	for i in 3:
		var card := _make_hero_card(i)
		cards_box.add_child(card["panel"])
		_hero_cards.append(card)

	var skills_box := HBoxContainer.new()
	skills_box.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	skills_box.size_flags_stretch_ratio = 1.0
	skills_box.add_theme_constant_override("separation", 12)
	bot_row.add_child(skills_box)

	_btn_atk = _make_skill_btn("ATTACK", Color(0.22, 0.46, 0.86))
	_btn_atk.pressed.connect(func(): _trigger_action(_active_hero_idx, 0))
	skills_box.add_child(_btn_atk)

	_btn_s1 = _make_skill_btn("SKILL 1\nAoE", Color(0.84, 0.34, 0.22))
	_btn_s1.pressed.connect(func(): _trigger_action(_active_hero_idx, 1))
	skills_box.add_child(_btn_s1)

	_btn_s2 = _make_skill_btn("SKILL 2\nHeal", Color(0.16, 0.62, 0.44))
	_btn_s2.pressed.connect(func(): _trigger_action(_active_hero_idx, 2))
	skills_box.add_child(_btn_s2)

	_btn_ult = _make_skill_btn("ULTIMATE\nSUPER", Color(0.92, 0.64, 0.14))
	_btn_ult.pressed.connect(func(): _trigger_action(_active_hero_idx, 3))
	skills_box.add_child(_btn_ult)

	# KonoFan-style dramatic full-width Ultimate Cut-In banner with HUGE visible heroine!
	_cutin_panel = Panel.new()
	_cutin_panel.set_anchors_preset(Control.PRESET_HCENTER_WIDE)
	_cutin_panel.anchor_top = 0.20
	_cutin_panel.anchor_bottom = 0.72
	_cutin_panel.offset_left = 0
	_cutin_panel.offset_right = 0
	var cs := StyleBoxFlat.new()
	cs.bg_color = Color(0.07, 0.04, 0.16, 0.92)
	cs.border_width_top = 6
	cs.border_width_bottom = 6
	cs.border_color = Color(1.0, 0.84, 0.24)
	_cutin_panel.add_theme_stylebox_override("panel", cs)
	_cutin_panel.visible = false
	_battle_hud.add_child(_cutin_panel)

	var cutin_hb := HBoxContainer.new()
	cutin_hb.set_anchors_preset(Control.PRESET_FULL_RECT)
	cutin_hb.offset_left = 80; cutin_hb.offset_top = 10; cutin_hb.offset_right = -80; cutin_hb.offset_bottom = -10
	cutin_hb.add_theme_constant_override("separation", 36)
	_cutin_panel.add_child(cutin_hb)

	_cutin_label = Label.new()
	_cutin_label.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	_cutin_label.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	_cutin_label.vertical_alignment = VERTICAL_ALIGNMENT_CENTER
	_cutin_label.add_theme_font_size_override("font_size", 64)
	_cutin_label.add_theme_color_override("font_color", Color(1.0, 0.94, 0.45))
	cutin_hb.add_child(_cutin_label)

	_cutin_portrait = TextureRect.new()
	_cutin_portrait.custom_minimum_size = Vector2(520, 520)
	_cutin_portrait.expand_mode = TextureRect.EXPAND_IGNORE_SIZE
	_cutin_portrait.stretch_mode = TextureRect.STRETCH_KEEP_ASPECT_CENTERED
	cutin_hb.add_child(_cutin_portrait)


func _build_party_setup_ui() -> void:
	_setup_panel = Panel.new()
	_setup_panel.set_anchors_preset(Control.PRESET_FULL_RECT)
	var bg_sb := StyleBoxFlat.new()
	bg_sb.bg_color = Color(0.04, 0.04, 0.09, 0.84)
	_setup_panel.add_theme_stylebox_override("panel", bg_sb)
	_ui_layer.add_child(_setup_panel)

	var main_vb := VBoxContainer.new()
	main_vb.set_anchors_preset(Control.PRESET_FULL_RECT)
	main_vb.offset_left = 48
	main_vb.offset_top = 28
	main_vb.offset_right = -48
	main_vb.offset_bottom = -28
	main_vb.add_theme_constant_override("separation", 18)
	_setup_panel.add_child(main_vb)

	# Title
	var title := Label.new()
	title.text = "PARTY SETUP  —  SELECT 3 HEROINES"
	title.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	title.add_theme_font_size_override("font_size", 40)
	title.add_theme_color_override("font_color", Color(1.0, 0.92, 0.55))
	main_vb.add_child(title)

	# Selected 3 Party Slots (with square bust portraits!)
	var slots_hb := HBoxContainer.new()
	slots_hb.alignment = BoxContainer.ALIGNMENT_CENTER
	slots_hb.add_theme_constant_override("separation", 24)
	slots_hb.custom_minimum_size = Vector2(0, 150)
	main_vb.add_child(slots_hb)

	for s in 3:
		var slot_btn := Button.new()
		slot_btn.custom_minimum_size = Vector2(460, 156)
		var ssb := StyleBoxFlat.new()
		ssb.bg_color = Color(0.11, 0.12, 0.22, 0.96)
		ssb.border_width_left = 3; ssb.border_width_right = 3; ssb.border_width_top = 3; ssb.border_width_bottom = 3
		ssb.border_color = Color(1.0, 0.82, 0.28, 0.85)
		ssb.set_corner_radius_all(16)
		slot_btn.add_theme_stylebox_override("normal", ssb)
		slot_btn.add_theme_stylebox_override("hover", ssb)
		slot_btn.add_theme_stylebox_override("pressed", ssb)
		var slot_idx := s
		slot_btn.pressed.connect(func():
			if slot_idx < _selected_indices.size():
				_selected_indices.remove_at(slot_idx)
				_refresh_party_setup()
		)
		slots_hb.add_child(slot_btn)

		var hb := HBoxContainer.new()
		hb.set_anchors_preset(Control.PRESET_FULL_RECT)
		hb.offset_left = 14; hb.offset_top = 12; hb.offset_right = -14; hb.offset_bottom = -12
		hb.add_theme_constant_override("separation", 16)
		hb.mouse_filter = Control.MOUSE_FILTER_IGNORE
		slot_btn.add_child(hb)

		var portrait := TextureRect.new()
		portrait.custom_minimum_size = Vector2(132, 132)
		portrait.expand_mode = TextureRect.EXPAND_IGNORE_SIZE
		portrait.stretch_mode = TextureRect.STRETCH_KEEP_ASPECT_CENTERED
		portrait.mouse_filter = Control.MOUSE_FILTER_IGNORE
		hb.add_child(portrait)

		var info_vb := VBoxContainer.new()
		info_vb.size_flags_horizontal = Control.SIZE_EXPAND_FILL
		info_vb.alignment = BoxContainer.ALIGNMENT_CENTER
		info_vb.mouse_filter = Control.MOUSE_FILTER_IGNORE
		hb.add_child(info_vb)

		var name_lbl := Label.new()
		name_lbl.add_theme_font_size_override("font_size", 30)
		name_lbl.mouse_filter = Control.MOUSE_FILTER_IGNORE
		info_vb.add_child(name_lbl)

		var sub_lbl := Label.new()
		sub_lbl.add_theme_font_size_override("font_size", 22)
		sub_lbl.add_theme_color_override("font_color", Color(0.75, 0.84, 0.98))
		sub_lbl.mouse_filter = Control.MOUSE_FILTER_IGNORE
		info_vb.add_child(sub_lbl)

		_setup_slot_cards.append({"btn": slot_btn, "portrait": portrait, "name": name_lbl, "sub": sub_lbl})

	# 8-Heroine Roster Grid (4x2) with bust portraits
	var grid := GridContainer.new()
	grid.columns = 4
	grid.size_flags_vertical = Control.SIZE_EXPAND_FILL
	grid.add_theme_constant_override("h_separation", 18)
	grid.add_theme_constant_override("v_separation", 16)
	main_vb.add_child(grid)

	for i in ALL_HEROINES.size():
		var spec: Dictionary = ALL_HEROINES[i]
		var slug: String = String(spec["slug"])
		var btn := Button.new()
		btn.size_flags_horizontal = Control.SIZE_EXPAND_FILL
		btn.size_flags_vertical = Control.SIZE_EXPAND_FILL
		var hero_i := i
		btn.pressed.connect(func(): _toggle_hero_in_party(hero_i))
		grid.add_child(btn)

		var hb := HBoxContainer.new()
		hb.set_anchors_preset(Control.PRESET_FULL_RECT)
		hb.offset_left = 14; hb.offset_top = 12; hb.offset_right = -14; hb.offset_bottom = -12
		hb.add_theme_constant_override("separation", 14)
		hb.mouse_filter = Control.MOUSE_FILTER_IGNORE
		btn.add_child(hb)

		var port := TextureRect.new()
		port.custom_minimum_size = Vector2(176, 176)
		port.expand_mode = TextureRect.EXPAND_IGNORE_SIZE
		port.stretch_mode = TextureRect.STRETCH_KEEP_ASPECT_CENTERED
		port.mouse_filter = Control.MOUSE_FILTER_IGNORE
		if _portraits.has(slug):
			port.texture = _portraits[slug] as Texture2D
		hb.add_child(port)

		var vb := VBoxContainer.new()
		vb.size_flags_horizontal = Control.SIZE_EXPAND_FILL
		vb.alignment = BoxContainer.ALIGNMENT_CENTER
		vb.mouse_filter = Control.MOUSE_FILTER_IGNORE
		hb.add_child(vb)

		var nl := Label.new()
		nl.text = String(spec["name"])
		nl.add_theme_font_size_override("font_size", 28)
		nl.mouse_filter = Control.MOUSE_FILTER_IGNORE
		vb.add_child(nl)

		var rl := Label.new()
		rl.text = String(spec["role"])
		rl.add_theme_font_size_override("font_size", 20)
		rl.add_theme_color_override("font_color", Color(0.75, 0.80, 0.92))
		rl.mouse_filter = Control.MOUSE_FILTER_IGNORE
		vb.add_child(rl)

		var sl := Label.new()
		sl.text = "SPD: %s (%.1f/s)" % [String(spec["spd"]), float(spec["atb_rate"])]
		sl.add_theme_font_size_override("font_size", 19)
		sl.add_theme_color_override("font_color", spec["color"] as Color)
		sl.mouse_filter = Control.MOUSE_FILTER_IGNORE
		vb.add_child(sl)

		var badge := Label.new()
		badge.add_theme_font_size_override("font_size", 22)
		badge.add_theme_color_override("font_color", Color(1.0, 0.92, 0.35))
		badge.mouse_filter = Control.MOUSE_FILTER_IGNORE
		vb.add_child(badge)

		_setup_roster_btns.append({"btn": btn, "badge": badge, "color": spec["color"] as Color})

	# Bottom bar: Stage toggle + START BATTLE
	var foot_hb := HBoxContainer.new()
	foot_hb.alignment = BoxContainer.ALIGNMENT_CENTER
	foot_hb.add_theme_constant_override("separation", 28)
	foot_hb.custom_minimum_size = Vector2(0, 88)
	main_vb.add_child(foot_hb)

	_setup_stage_btn = _make_pill_btn("Stage: Ruins", Color(0.24, 0.34, 0.56), 340)
	_setup_stage_btn.custom_minimum_size = Vector2(340, 82)
	_setup_stage_btn.pressed.connect(func():
		_stage_idx = (_stage_idx + 1) % STAGES.size()
		_apply_stage()
		_refresh_party_setup()
	)
	foot_hb.add_child(_setup_stage_btn)

	_setup_start_btn = _make_pill_btn("START BATTLE", Color(0.18, 0.66, 0.36), 440)
	_setup_start_btn.custom_minimum_size = Vector2(440, 82)
	_setup_start_btn.add_theme_font_size_override("font_size", 34)
	_setup_start_btn.pressed.connect(_start_battle)
	foot_hb.add_child(_setup_start_btn)


func _toggle_hero_in_party(idx: int) -> void:
	var pos := _selected_indices.find(idx)
	if pos >= 0:
		_selected_indices.remove_at(pos)
	elif _selected_indices.size() < 3:
		_selected_indices.append(idx)
	_refresh_party_setup()


func _refresh_party_setup() -> void:
	for s in 3:
		var card: Dictionary = _setup_slot_cards[s]
		var port: TextureRect = card["portrait"]
		var nl: Label = card["name"]
		var sl: Label = card["sub"]
		if s < _selected_indices.size():
			var spec: Dictionary = ALL_HEROINES[_selected_indices[s]]
			var slug: String = String(spec["slug"])
			port.texture = _portraits[slug] as Texture2D if _portraits.has(slug) else null
			nl.text = "#%d  %s" % [s + 1, String(spec["name"])]
			sl.text = "%s  •  %s" % [String(spec["role"]), String(spec["spd"])]
		else:
			port.texture = null
			nl.text = "Slot %d — Empty" % (s + 1)
			sl.text = "Tap a heroine below"

	for i in _setup_roster_btns.size():
		var item: Dictionary = _setup_roster_btns[i]
		var btn: Button = item["btn"]
		var badge: Label = item["badge"]
		var col: Color = item["color"]
		var pos := _selected_indices.find(i)
		var sb := StyleBoxFlat.new()
		sb.set_corner_radius_all(14)
		sb.border_width_left = 3; sb.border_width_right = 3; sb.border_width_top = 3; sb.border_width_bottom = 3
		if pos >= 0:
			sb.bg_color = Color(0.14, 0.16, 0.28, 0.98)
			sb.border_color = col
			badge.text = "✓ SLOT %d" % (pos + 1)
		else:
			sb.bg_color = Color(0.08, 0.08, 0.15, 0.90)
			sb.border_color = Color(0.28, 0.30, 0.44, 0.55)
			badge.text = ""
		btn.add_theme_stylebox_override("normal", sb)
		btn.add_theme_stylebox_override("hover", sb)
		btn.add_theme_stylebox_override("pressed", sb)

	_setup_stage_btn.text = "Stage: %s" % String(STAGES[_stage_idx]["name"])
	var ready := _selected_indices.size() == 3
	_setup_start_btn.disabled = not ready
	_setup_start_btn.text = "START BATTLE" if ready else "PICK %d MORE" % (3 - _selected_indices.size())
	if ready:
		_spawn_squad()


func _show_party_setup() -> void:
	_in_battle = false
	_battle_hud.visible = false
	_setup_panel.visible = true
	_refresh_party_setup()


func _start_battle() -> void:
	if _selected_indices.size() != 3:
		return
	_spawn_squad()
	_spawn_enemies()
	_wave = 1
	_battle_time = 90.0
	_in_battle = true
	_setup_panel.visible = false
	_battle_hud.visible = true
	_update_hud()


func _make_pill_btn(label: String, bg: Color, min_w: float) -> Button:
	var b := Button.new()
	b.text = label
	b.custom_minimum_size = Vector2(min_w, 60)
	b.add_theme_font_size_override("font_size", 24)
	var sb := StyleBoxFlat.new()
	sb.bg_color = bg
	sb.set_corner_radius_all(12)
	b.add_theme_stylebox_override("normal", sb)
	var hb := sb.duplicate() as StyleBoxFlat
	hb.bg_color = bg.lightened(0.14)
	b.add_theme_stylebox_override("hover", hb)
	b.add_theme_stylebox_override("pressed", hb)
	return b


func _make_skill_btn(label: String, bg: Color) -> Button:
	var b := Button.new()
	b.text = label
	b.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	b.size_flags_vertical = Control.SIZE_EXPAND_FILL
	b.add_theme_font_size_override("font_size", 26)
	var sb := StyleBoxFlat.new()
	sb.bg_color = bg
	sb.set_corner_radius_all(14)
	b.add_theme_stylebox_override("normal", sb)
	var hb := sb.duplicate() as StyleBoxFlat
	hb.bg_color = bg.lightened(0.15)
	b.add_theme_stylebox_override("hover", hb)
	b.add_theme_stylebox_override("pressed", hb)
	var db := sb.duplicate() as StyleBoxFlat
	db.bg_color = Color(0.16, 0.16, 0.22, 0.72)
	b.add_theme_stylebox_override("disabled", db)
	return b


func _make_hero_card(idx: int) -> Dictionary:
	var p := Button.new()
	p.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	p.size_flags_vertical = Control.SIZE_EXPAND_FILL
	var sb := StyleBoxFlat.new()
	sb.bg_color = Color(0.10, 0.11, 0.20, 0.94)
	sb.border_width_left = 2; sb.border_width_right = 2; sb.border_width_top = 2; sb.border_width_bottom = 2
	sb.border_color = Color(0.32, 0.36, 0.52, 0.7)
	sb.set_corner_radius_all(12)
	p.add_theme_stylebox_override("normal", sb)
	p.add_theme_stylebox_override("hover", sb)
	p.add_theme_stylebox_override("pressed", sb)
	p.pressed.connect(func(): _active_hero_idx = idx)

	var hb := HBoxContainer.new()
	hb.set_anchors_preset(Control.PRESET_FULL_RECT)
	hb.offset_left = 10; hb.offset_top = 10; hb.offset_right = -10; hb.offset_bottom = -10
	hb.add_theme_constant_override("separation", 10)
	hb.mouse_filter = Control.MOUSE_FILTER_IGNORE
	p.add_child(hb)

	var port := TextureRect.new()
	port.custom_minimum_size = Vector2(112, 112)
	port.expand_mode = TextureRect.EXPAND_IGNORE_SIZE
	port.stretch_mode = TextureRect.STRETCH_KEEP_ASPECT_CENTERED
	port.mouse_filter = Control.MOUSE_FILTER_IGNORE
	hb.add_child(port)

	var vb := VBoxContainer.new()
	vb.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	vb.add_theme_constant_override("separation", 5)
	vb.mouse_filter = Control.MOUSE_FILTER_IGNORE
	hb.add_child(vb)

	var top_hb := HBoxContainer.new()
	top_hb.mouse_filter = Control.MOUSE_FILTER_IGNORE
	vb.add_child(top_hb)

	var name_l := Label.new()
	name_l.add_theme_font_size_override("font_size", 24)
	name_l.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	name_l.mouse_filter = Control.MOUSE_FILTER_IGNORE
	top_hb.add_child(name_l)

	var role_l := Label.new()
	role_l.add_theme_font_size_override("font_size", 18)
	role_l.add_theme_color_override("font_color", Color(0.72, 0.78, 0.92))
	role_l.mouse_filter = Control.MOUSE_FILTER_IGNORE
	top_hb.add_child(role_l)

	var hp_bar := _make_bar(Color(0.24, 0.86, 0.44), 16)
	var atb_bar := _make_bar(Color(0.32, 0.78, 1.00), 12)
	var sup_bar := _make_bar(Color(1.00, 0.78, 0.20), 12)
	vb.add_child(hp_bar)
	vb.add_child(atb_bar)
	vb.add_child(sup_bar)

	return {"panel": p, "style": sb, "portrait": port, "name": name_l, "role": role_l, "hp": hp_bar, "atb": atb_bar, "super": sup_bar}


func _make_bar(fill_col: Color, h: float) -> ProgressBar:
	var bar := ProgressBar.new()
	bar.show_percentage = false
	bar.custom_minimum_size = Vector2(0, h)
	bar.mouse_filter = Control.MOUSE_FILTER_IGNORE
	var bg := StyleBoxFlat.new()
	bg.bg_color = Color(0.05, 0.05, 0.09, 0.95)
	bg.set_corner_radius_all(4)
	bar.add_theme_stylebox_override("background", bg)
	var fl := StyleBoxFlat.new()
	fl.bg_color = fill_col
	fl.set_corner_radius_all(4)
	bar.add_theme_stylebox_override("fill", fl)
	return bar


func _unhandled_input(event: InputEvent) -> void:
	if not _in_battle:
		return
	var tap_pos := Vector2(-1, -1)
	if event is InputEventMouseButton and event.pressed and event.button_index == MOUSE_BUTTON_LEFT:
		tap_pos = event.position
	elif event is InputEventScreenTouch and event.pressed:
		tap_pos = event.position
	if tap_pos.x < 0:
		return
	var vp := get_viewport().get_visible_rect().size
	if tap_pos.y < 100 or tap_pos.y > vp.y - 190:
		return

	var best_i := -1
	var best_d := 220.0
	for i in _enemies.size():
		var ep: Vector3 = _enemies[i]["base_pos"]
		var sp := _cam.unproject_position(ep + Vector3(0, 1.0 + float(_enemies[i]["fly"]), 0))
		var d := tap_pos.distance_to(sp)
		if d < best_d:
			best_d = d
			best_i = i
	if best_i >= 0:
		_target_enemy_idx = best_i


func _trigger_action(hero_idx: int, kind: int) -> void:
	if not _in_battle or _heroes.is_empty() or _enemies.is_empty():
		return
	var h: Dictionary = _heroes[clampi(hero_idx, 0, _heroes.size() - 1)]
	if float(h["atk_timer"]) > 0.0:
		return
	if kind == 1 and float(h["s1_cd"]) > 0.0:
		return
	if kind == 2 and float(h["s2_cd"]) > 0.0:
		return
	if kind == 3 and float(h["super"]) < 100.0:
		return

	h["atk_timer"] = float(h["atk_dur"])
	h["atb"] = 0.0
	if kind == 1: h["s1_cd"] = 8.0
	if kind == 2: h["s2_cd"] = 12.0
	if kind == 3:
		h["super"] = 0.0
	else:
		h["super"] = minf(100.0, float(h["super"]) + (30.0 if kind > 0 else 20.0))

	if kind == 2:
		for ally in _heroes:
			ally["hp"] = minf(float(ally["max_hp"]), float(ally["hp"]) + 65.0)
			_spawn_float_text((ally["base_pos"] as Vector3) + Vector3(0, 2.5, 0), "+65 HP", Color(0.32, 0.98, 0.56))
	elif kind == 3:
		# Launch dedicated 3-phase cinematic Ultimate sequence + 3D VFX!
		var hp: Vector3 = h["base_pos"]
		_ult_seq_hero_idx = clampi(hero_idx, 0, _heroes.size() - 1)
		_ult_seq_timer = _ult_seq_dur
		_ult_seq_color = h["color"] as Color
		_ult_impact_done = false
		h["atk_timer"] = _ult_seq_dur

		_ult_cam_timer = _ult_seq_dur
		_ult_cam_pos = hp + Vector3(-1.55, 1.85, 4.45)
		_ult_cam_look = hp + Vector3(-0.45, 1.35, 0.0)

		var atk_arr: Array = h["attack"]
		var cutin_tex: Texture2D = atk_arr[2] as Texture2D if atk_arr.size() > 2 else (_portraits[String(h["slug"])] as Texture2D if _portraits.has(String(h["slug"])) else null)
		_cutin_portrait.texture = cutin_tex
		_cutin_label.text = "%s\n%s" % [String(h["name"]).to_upper(), String(h["ult"])]
		_cutin_timer = 0.72
		_cutin_panel.visible = true

		_ult_aura_ring.position = hp + Vector3(0, 0.03, 0)
		_ult_aura_ring.modulate = _ult_seq_color
		_ult_aura_ring.scale = Vector3(0.6, 0.6, 1.0)
		_ult_aura_ring.visible = true
	elif kind == 1:
		_shake_timer = 0.20
		var dmg := randi_range(135, 185)
		for e in _enemies:
			_apply_damage(e, dmg, h["color"] as Color, "WEAK! -%d" % dmg)
	else:
		_shake_timer = 0.08
		var dmg := randi_range(95, 135)
		var target: Dictionary = _enemies[clampi(_target_enemy_idx, 0, _enemies.size() - 1)]
		_apply_damage(target, dmg, h["color"] as Color, "-%d" % dmg)


func _apply_damage(e: Dictionary, dmg: int, fx_col: Color, msg: String) -> void:
	e["hp"] = float(e["hp"]) - float(dmg)
	e["hit_flash"] = 0.22

	_hit_particles.position = (e["base_pos"] as Vector3) + Vector3(0, 1.0 + float(e["fly"]), 0.2)
	_hit_particles.color = fx_col
	_hit_particles.restart()
	_hit_particles.emitting = true

	_spawn_float_text((e["base_pos"] as Vector3) + Vector3(0, 2.0 + float(e["fly"]), 0), msg, fx_col)

	if float(e["hp"]) <= 0.0:
		e["hp"] = float(e["max_hp"])
		_wave += 1
		_spawn_float_text((e["base_pos"] as Vector3) + Vector3(0, 2.7, 0), "WAVE %d!" % _wave, Color(1, 0.95, 0.35))


func _spawn_float_text(world_pos: Vector3, msg: String, col: Color) -> void:
	var lbl := Label.new()
	lbl.text = msg
	lbl.position = _cam.unproject_position(world_pos) - Vector2(80, 24)
	lbl.add_theme_font_size_override("font_size", 42)
	lbl.add_theme_color_override("font_color", col)
	_battle_hud.add_child(lbl)
	_float_texts.append({"label": lbl, "age": 0.0})


func _process(delta: float) -> void:
	var dt := delta * _speed_mult
	_elapsed += dt

	# 3D Camera breathing + low-angle toggle + Ultimate swoop
	var base_cam_pos := Vector3(sin(_elapsed * 0.55) * 0.35, 1.75 if _low_angle_cam else 2.70, 8.85 if _low_angle_cam else 9.60)
	var base_look := Vector3(0.0, 1.45 if _low_angle_cam else 1.25, 0.0)
	var target_pos := _ult_cam_pos if _ult_cam_timer > 0.0 else base_cam_pos
	var target_look := _ult_cam_look if _ult_cam_timer > 0.0 else base_look
	if _ult_cam_timer > 0.0:
		_ult_cam_timer -= delta

	_cam.position = _cam.position.lerp(target_pos, delta * 6.5)
	if _shake_timer > 0.0:
		_shake_timer -= delta
		_cam.position += Vector3(randf_range(-0.14, 0.14), randf_range(-0.10, 0.10), 0.0)
	_cam.look_at(target_look, Vector3.UP)

	# Idle animation runs even behind Party Setup
	if not _in_battle:
		for i in _heroes.size():
			var h: Dictionary = _heroes[i]
			var idle: Array = h["idle"]
			if idle.size() > 0:
				var spr: Sprite3D = h["sprite"]
				var hsh: Sprite3D = h["shadow"]
				spr.texture = idle[(int(_elapsed * float(h["idle_fps"])) + i * 2) % idle.size()]
				hsh.texture = spr.texture
		return

	_battle_time = maxf(0.0, _battle_time - dt)
	if _battle_time <= 0.0:
		_battle_time = 90.0

	if _cutin_timer > 0.0:
		_cutin_timer -= delta
		_dim_overlay.color.a = clampf(_cutin_timer * 0.58, 0.0, 0.46)
		if _cutin_timer <= 0.0:
			_cutin_panel.visible = false
			_dim_overlay.color.a = 0.0

	# Dedicated 3-phase Ultimate sequence & 3D VFX
	if _ult_seq_timer > 0.0:
		_ult_seq_timer -= delta
		var uprog: float = clampf(1.0 - (_ult_seq_timer / _ult_seq_dur), 0.0, 1.0)
		# Phase 1: Expanding aura ring under caster
		if uprog < 0.40:
			var s_aura: float = 0.6 + uprog * 4.5
			_ult_aura_ring.scale = Vector3(s_aura, s_aura, 1.0)
			_ult_aura_ring.rotation.z = uprog * 12.0
		else:
			_ult_aura_ring.visible = false

		# Phase 2: Impact at uprog >= 0.38 -> Pillar + Shockwave + 80-star burst + Damage!
		if uprog >= 0.38 and not _ult_impact_done:
			_ult_impact_done = true
			_shake_timer = 0.48
			_ult_cam_pos = Vector3(-1.2, 2.35, 7.6)
			_ult_cam_look = Vector3(-2.6, 1.35, -0.3)

			_ult_pillar.visible = true
			_ult_shockwave.position = Vector3(-2.9, 0.04, -0.3)
			_ult_shockwave.modulate = _ult_seq_color
			_ult_shockwave.scale = Vector3(0.5, 0.5, 1.0)
			_ult_shockwave.visible = true

			_ult_particles.position = Vector3(-2.9, 1.4, -0.2)
			_ult_particles.color = _ult_seq_color
			_ult_particles.restart()
			_ult_particles.emitting = true

			var dmg := randi_range(310, 395)
			for e in _enemies:
				_apply_damage(e, dmg, _ult_seq_color, "ULT! -%d" % dmg)

		if uprog >= 0.38:
			var imp_t: float = clampf((uprog - 0.38) / 0.55, 0.0, 1.0)
			_ult_pillar_mat.albedo_color = Color(_ult_seq_color.r, _ult_seq_color.g, _ult_seq_color.b, (1.0 - imp_t) * 0.72)
			_ult_pillar.scale = Vector3(1.0 + imp_t * 0.6, 1.0, 1.0 + imp_t * 0.6)
			var sw_s: float = 0.6 + imp_t * 6.0
			_ult_shockwave.scale = Vector3(sw_s, sw_s, 1.0)
			_ult_shockwave.modulate = Color(_ult_seq_color.r, _ult_seq_color.g, _ult_seq_color.b, (1.0 - imp_t) * 0.95)

		if _ult_seq_timer <= 0.0:
			_ult_pillar.visible = false
			_ult_shockwave.visible = false
			_ult_aura_ring.visible = false
			_ult_seq_hero_idx = -1

	# Animate heroines with independent per-heroine attack speeds!
	for i in _heroes.size():
		var h: Dictionary = _heroes[i]
		h["atb"] = minf(1.0, float(h["atb"]) + dt * float(h["atb_rate"]))
		h["s1_cd"] = maxf(0.0, float(h["s1_cd"]) - dt)
		h["s2_cd"] = maxf(0.0, float(h["s2_cd"]) - dt)
		var spr: Sprite3D = h["sprite"]
		var root: Node3D = h["root"]

		if float(h["hit_flash"]) > 0.0:
			h["hit_flash"] = float(h["hit_flash"]) - delta
			spr.modulate = Color(1.0, 0.55, 0.55)
		else:
			spr.modulate = Color.WHITE

		if i == _ult_seq_hero_idx and _ult_seq_timer > 0.0:
			h["atk_timer"] = maxf(0.0, _ult_seq_timer)
			var up: float = clampf(1.0 - (_ult_seq_timer / _ult_seq_dur), 0.0, 1.0)
			var atk: Array = h["attack"]
			if atk.size() > 0:
				var fi: int = clampi(int(fmod(up * 2.0, 1.0) * atk.size()), 0, atk.size() - 1)
				spr.texture = atk[fi]
			var dash_x: float = -sin(up * PI) * 2.85
			var leap_y: float = sin(up * PI) * 0.65
			root.position = (h["base_pos"] as Vector3) + Vector3(dash_x, leap_y, 0.0)
			spr.modulate = Color(1.35, 1.25, 1.05)
		elif float(h["atk_timer"]) > 0.0:
			h["atk_timer"] = maxf(0.0, float(h["atk_timer"]) - dt)
			var dur: float = float(h["atk_dur"])
			var p: float = 1.0 - (float(h["atk_timer"]) / dur)
			var atk: Array = h["attack"]
			if atk.size() > 0:
				spr.texture = atk[clampi(int(p * atk.size()), 0, atk.size() - 1)]
			root.position = (h["base_pos"] as Vector3) + Vector3(-sin(p * PI) * 1.45, 0.0, 0.0)
		else:
			var idle: Array = h["idle"]
			if idle.size() > 0:
				spr.texture = idle[(int(_elapsed * float(h["idle_fps"])) + i * 2) % idle.size()]
			root.position = h["base_pos"] as Vector3

		var hsh: Sprite3D = h["shadow"]
		hsh.texture = spr.texture

		# Independent AUTO trigger per heroine based on her own ATB speed!
		if _auto_battle and float(h["atb"]) >= 1.0 and float(h["atk_timer"]) <= 0.0:
			_active_hero_idx = i
			if float(h["super"]) >= 100.0:
				_trigger_action(i, 3)
			elif float(h["s1_cd"]) <= 0.0:
				_trigger_action(i, 1)
			elif float(h["s2_cd"]) <= 0.0 and float(h["hp"]) < float(h["max_hp"]) * 0.75:
				_trigger_action(i, 2)
			else:
				_trigger_action(i, 0)

	# Animate enemies with normalized height & independent ATB rates
	for i in _enemies.size():
		var e: Dictionary = _enemies[i]
		var frames: Array = e["frames"]
		if frames.size() > 0:
			var tex: Texture2D = frames[(int(_elapsed * 5.2) + i) % frames.size()]
			var espr: Sprite3D = e["sprite"]
			var esh: Sprite3D = e["shadow"]
			var th: float = float(e["height"])
			var ps: float = th / float(tex.get_height())
			var off_y: float = float(tex.get_height()) * 0.44
			espr.texture = tex
			espr.pixel_size = ps
			espr.offset = Vector2(0, off_y)
			esh.texture = tex
			esh.pixel_size = ps
			esh.offset = Vector2(0, off_y)
		var bob := sin(_elapsed * 3.4 + i * 1.4) * (0.14 if float(e["fly"]) > 0.0 else 0.03)
		e["sprite"].position.y = float(e["fly"]) + bob
		e["atb"] = minf(1.0, float(e["atb"]) + dt * float(e["atb_rate"]))

		if float(e["atb"]) >= 1.0 and not _heroes.is_empty():
			e["atb"] = 0.0
			var victim: Dictionary = _heroes[randi() % _heroes.size()]
			var edmg := randi_range(16, 28)
			victim["hp"] = maxf(25.0, float(victim["hp"]) - float(edmg))
			victim["hit_flash"] = 0.20
			_spawn_float_text((victim["base_pos"] as Vector3) + Vector3(0, 2.3, 0), "-%d" % edmg, Color(1.0, 0.35, 0.35))

		if float(e["hit_flash"]) > 0.0:
			e["hit_flash"] = float(e["hit_flash"]) - delta
			e["sprite"].modulate = Color(1.0, 0.52, 0.52)
		else:
			e["sprite"].modulate = Color.WHITE

	# 3D floor rings
	if not _enemies.is_empty():
		var te: Dictionary = _enemies[clampi(_target_enemy_idx, 0, _enemies.size() - 1)]
		var p := 1.0 + 0.08 * sin(_elapsed * 7.0)
		_target_ring.position = (te["base_pos"] as Vector3) + Vector3(0, 0.025, 0)
		_target_ring.scale = Vector3(p, p, 1.0)
	if not _heroes.is_empty():
		var ah2: Dictionary = _heroes[_active_hero_idx]
		var q := 1.0 + 0.06 * sin(_elapsed * 5.0)
		_active_ring.position = (ah2["root"] as Node3D).position + Vector3(0, 0.025, 0)
		_active_ring.scale = Vector3(q, q, 1.0)

	# Floating damage numbers
	var alive: Array = []
	for ft in _float_texts:
		ft["age"] = float(ft["age"]) + delta
		var lbl: Label = ft["label"]
		if float(ft["age"]) >= 0.85:
			lbl.queue_free()
		else:
			lbl.position.y -= 95.0 * delta
			lbl.modulate.a = 1.0 - (float(ft["age"]) / 0.85)
			alive.append(ft)
	_float_texts = alive

	_update_hud()


func _update_hud() -> void:
	var st: Dictionary = STAGES[_stage_idx]
	_wave_label.text = "3D WAVE %d/3  |  %s" % [((_wave - 1) % 3) + 1, String(st["name"])]
	var secs := int(_battle_time)
	_timer_label.text = "%02d:%02d" % [secs / 60, secs % 60]

	for i in min(_heroes.size(), _hero_cards.size()):
		var h: Dictionary = _heroes[i]
		var c: Dictionary = _hero_cards[i]
		var slug: String = String(h["slug"])
		(c["portrait"] as TextureRect).texture = _portraits[slug] as Texture2D if _portraits.has(slug) else null
		(c["name"] as Label).text = String(h["name"])
		(c["role"] as Label).text = String(h["spd"])
		var hp_b: ProgressBar = c["hp"]
		hp_b.max_value = float(h["max_hp"])
		hp_b.value = float(h["hp"])
		(c["atb"] as ProgressBar).value = float(h["atb"]) * 100.0
		(c["super"] as ProgressBar).value = float(h["super"])
		var sb: StyleBoxFlat = c["style"]
		sb.border_color = Color(1.0, 0.86, 0.28) if i == _active_hero_idx else Color(0.32, 0.36, 0.52, 0.65)

	if not _heroes.is_empty():
		var ah: Dictionary = _heroes[_active_hero_idx]
		var s1_cd := float(ah["s1_cd"])
		var s2_cd := float(ah["s2_cd"])
		var sup := float(ah["super"])
		_btn_s1.disabled = s1_cd > 0.0
		_btn_s1.text = ("SKILL 1\n%.0fs" % ceil(s1_cd)) if s1_cd > 0.0 else "SKILL 1\nAoE"
		_btn_s2.disabled = s2_cd > 0.0
		_btn_s2.text = ("SKILL 2\n%.0fs" % ceil(s2_cd)) if s2_cd > 0.0 else "SKILL 2\nHeal"
		_btn_ult.disabled = sup < 100.0
		_btn_ult.text = "ULTIMATE!\nREADY" if sup >= 100.0 else "ULTIMATE\n%d%%" % int(sup)
