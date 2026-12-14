extends Node2D

const ALL_HEROINES := [
	{"slug": "rin",     "name": "Rin",     "role": "Fire AoE",     "color": Color(1.00, 0.42, 0.30), "ult": "CRIMSON EXPLOSION!"},
	{"slug": "akane",   "name": "Akane",   "role": "Fire Claw",    "color": Color(1.00, 0.56, 0.22), "ult": "BLAZING FOX FANG!"},
	{"slug": "vesper",  "name": "Vesper",  "role": "Dark Hex",     "color": Color(0.72, 0.36, 1.00), "ult": "ABYSSAL ECLIPSE!"},
	{"slug": "aoi",     "name": "Aoi",     "role": "Water Mage",   "color": Color(0.30, 0.76, 1.00), "ult": "TIDAL TEMPEST!"},
	{"slug": "hina",    "name": "Hina",    "role": "Wind Striker", "color": Color(0.42, 0.92, 0.58), "ult": "GALE PALM STORM!"},
	{"slug": "yuki",    "name": "Yuki",    "role": "Sakura Heal",  "color": Color(0.84, 0.62, 1.00), "ult": "SAKURA BLESSING!"},
	{"slug": "unicorn", "name": "Unicorn", "role": "Light Buff",   "color": Color(1.00, 0.90, 0.44), "ult": "STARLIGHT RADIANCE!"},
	{"slug": "kolobok", "name": "Kolobok", "role": "Earth Tank",   "color": Color(0.96, 0.74, 0.26), "ult": "GOLDEN CRUST SLAM!"},
]

const STAGES := [
	{"name": "Ruins",       "bg": "res://assets/backgrounds/party_bg_ruins.png",  "back_y": 745.0, "front_y": 850.0},
	{"name": "Forest",      "bg": "res://assets/backgrounds/party_bg_forest.png", "back_y": 750.0, "front_y": 855.0},
	{"name": "Dragon Lair", "bg": "res://assets/backgrounds/party_bg_dragon.png", "back_y": 760.0, "front_y": 845.0},
]

# Relative depth (0.0 = back edge of floor, 1.0 = front edge of floor)
const HERO_SLOT_LAYOUT := [
	{"x": 1240.0, "depth": 0.20},
	{"x": 1465.0, "depth": 0.92},
	{"x": 1685.0, "depth": 0.42},
]

const ENEMY_SLOT_LAYOUT := [
	{"name": "Slime", "base": "monster_slime", "x": 285.0, "depth": 0.35, "fly": 0.0,   "scale": 0.54, "hp": 380.0},
	{"name": "Golem", "base": "monster_golem", "x": 555.0, "depth": 0.90, "fly": 0.0,   "scale": 0.68, "hp": 580.0},
	{"name": "Bat",   "base": "monster_bat",   "x": 420.0, "depth": 0.20, "fly": 145.0, "scale": 0.46, "hp": 320.0},
]

var _cam: Camera2D
var _bg_sprite: Sprite2D
var _world_layer: Node2D
var _fx_layer: Node2D
var _ui_layer: CanvasLayer
var _target_ring: Sprite2D
var _active_ring: Sprite2D
var _hit_particles: CPUParticles2D
var _ambient_particles: CPUParticles2D
var _dim_overlay: ColorRect
var _cutin_panel: Panel
var _cutin_label: Label

var _wave_label: Label
var _timer_label: Label
var _btn_auto: Button
var _btn_speed: Button
var _btn_atk: Button
var _btn_s1: Button
var _btn_s2: Button
var _btn_ult: Button

var _hero_cards: Array = []
var _heroes: Array = []
var _enemies: Array = []
var _float_texts: Array = []

var _stage_idx := 0
var _squad_offset := 0
var _target_enemy_idx := 1
var _active_hero_idx := 0
var _auto_battle := false
var _speed_mult := 1.0
var _wave := 1
var _battle_time := 90.0
var _elapsed := 0.0
var _shake_timer := 0.0
var _zoom_timer := 0.0
var _zoom_focus := Vector2(960, 540)
var _cutin_timer := 0.0


func _ready() -> void:
	_cam = Camera2D.new()
	_cam.position = Vector2(960, 540)
	_cam.enabled = true
	add_child(_cam)

	_world_layer = Node2D.new()
	add_child(_world_layer)

	_fx_layer = Node2D.new()
	_fx_layer.z_index = 1200
	add_child(_fx_layer)

	_build_background()
	_build_particles()
	_build_rings()
	_build_ui()
	_spawn_squad()
	_spawn_enemies()
	_update_hud()


func _floor_y(depth: float) -> float:
	var st: Dictionary = STAGES[_stage_idx]
	return lerpf(float(st["back_y"]), float(st["front_y"]), clampf(depth, 0.0, 1.0))


func _depth_scale(depth: float) -> float:
	return lerpf(0.88, 1.00, clampf(depth, 0.0, 1.0))


func _make_circle_tex(col: Color, ring_only: bool) -> ImageTexture:
	var sz := 128
	var img := Image.create(sz, sz, false, Image.FORMAT_RGBA8)
	var c := (sz - 1) * 0.5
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


func _build_background() -> void:
	_bg_sprite = Sprite2D.new()
	_bg_sprite.position = Vector2(960, 540)
	_bg_sprite.z_index = -100
	_world_layer.add_child(_bg_sprite)
	_apply_stage_bg()


func _apply_stage_bg() -> void:
	var st: Dictionary = STAGES[_stage_idx]
	var tex := load(String(st["bg"])) as Texture2D
	if tex != null:
		_bg_sprite.texture = tex
		var s := maxf(2120.0 / float(tex.get_width()), 1220.0 / float(tex.get_height()))
		_bg_sprite.scale = Vector2(s, s)
	_reposition_units_for_stage()


func _reposition_units_for_stage() -> void:
	for i in _heroes.size():
		var h: Dictionary = _heroes[i]
		var lay: Dictionary = HERO_SLOT_LAYOUT[i]
		var fy := _floor_y(float(lay["depth"]))
		h["base_pos"] = Vector2(float(lay["x"]), fy)
		h["root"].position = h["base_pos"]
		h["root"].z_index = int(fy)
	for i in _enemies.size():
		var e: Dictionary = _enemies[i]
		var lay: Dictionary = ENEMY_SLOT_LAYOUT[i]
		var fy := _floor_y(float(lay["depth"]))
		e["base_pos"] = Vector2(float(lay["x"]), fy)
		e["root"].position = e["base_pos"]
		e["root"].z_index = int(fy)


func _build_particles() -> void:
	_ambient_particles = CPUParticles2D.new()
	_ambient_particles.position = Vector2(960, 480)
	_ambient_particles.amount = 34
	_ambient_particles.lifetime = 4.5
	_ambient_particles.emission_shape = CPUParticles2D.EMISSION_SHAPE_RECTANGLE
	_ambient_particles.emission_rect_extents = Vector2(920, 400)
	_ambient_particles.direction = Vector2(0, -1)
	_ambient_particles.spread = 45.0
	_ambient_particles.gravity = Vector2(0, -12)
	_ambient_particles.initial_velocity_min = 15.0
	_ambient_particles.initial_velocity_max = 45.0
	_ambient_particles.scale_amount_min = 4.0
	_ambient_particles.scale_amount_max = 8.0
	_ambient_particles.color = Color(1.0, 0.92, 0.65, 0.45)
	_ambient_particles.z_index = -10
	_world_layer.add_child(_ambient_particles)

	_hit_particles = CPUParticles2D.new()
	_hit_particles.emitting = false
	_hit_particles.one_shot = true
	_hit_particles.explosiveness = 0.92
	_hit_particles.amount = 32
	_hit_particles.lifetime = 0.48
	_hit_particles.spread = 180.0
	_hit_particles.gravity = Vector2(0, 260)
	_hit_particles.initial_velocity_min = 200.0
	_hit_particles.initial_velocity_max = 560.0
	_hit_particles.scale_amount_min = 8.0
	_hit_particles.scale_amount_max = 20.0
	_fx_layer.add_child(_hit_particles)


func _build_rings() -> void:
	_target_ring = Sprite2D.new()
	_target_ring.texture = _make_circle_tex(Color(1.0, 0.28, 0.28, 0.92), true)
	_target_ring.scale = Vector2(1.9, 0.52)
	_target_ring.z_index = 10
	_world_layer.add_child(_target_ring)

	_active_ring = Sprite2D.new()
	_active_ring.texture = _make_circle_tex(Color(1.0, 0.86, 0.24, 0.95), true)
	_active_ring.scale = Vector2(2.0, 0.55)
	_active_ring.z_index = 10
	_world_layer.add_child(_active_ring)


func _spawn_squad() -> void:
	for h in _heroes:
		if is_instance_valid(h["root"]):
			h["root"].queue_free()
	_heroes.clear()

	var shadow_tex := _make_circle_tex(Color(0, 0, 0, 0.42), false)
	for i in 3:
		var spec: Dictionary = ALL_HEROINES[(_squad_offset + i) % ALL_HEROINES.size()]
		var lay: Dictionary = HERO_SLOT_LAYOUT[i]
		var depth := float(lay["depth"])
		var fy := _floor_y(depth)
		var base_pos := Vector2(float(lay["x"]), fy)

		var idle_frames: Array[Texture2D] = []
		var atk_frames: Array[Texture2D] = []
		for f in 8:
			var t_i := load("res://assets/sprites/sprite_%s_battle_idle_%02d.png" % [spec["slug"], f]) as Texture2D
			var t_a := load("res://assets/sprites/sprite_%s_battle_attack_%02d.png" % [spec["slug"], f]) as Texture2D
			if t_i != null: idle_frames.append(t_i)
			if t_a != null: atk_frames.append(t_a)

		var root := Node2D.new()
		root.position = base_pos
		root.z_index = int(fy)
		_world_layer.add_child(root)

		var sc := _depth_scale(depth) * 0.94
		var sh := Sprite2D.new()
		sh.texture = shadow_tex
		sh.scale = Vector2(1.65 * sc, 0.44 * sc)
		sh.z_index = -1
		root.add_child(sh)

		var spr := Sprite2D.new()
		if idle_frames.size() > 0:
			spr.texture = idle_frames[0]
		spr.scale = Vector2(sc, sc)
		spr.position = Vector2(0, -185.0 * sc)
		root.add_child(spr)

		_heroes.append({
			"slug": spec["slug"],
			"name": spec["name"],
			"role": spec["role"],
			"ult": spec["ult"],
			"color": spec["color"],
			"idle": idle_frames,
			"attack": atk_frames,
			"root": root,
			"sprite": spr,
			"base_pos": base_pos,
			"hp": 220.0,
			"max_hp": 220.0,
			"atb": 0.45 + i * 0.22,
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

	var shadow_tex := _make_circle_tex(Color(0, 0, 0, 0.42), false)
	for i in ENEMY_SLOT_LAYOUT.size():
		var d: Dictionary = ENEMY_SLOT_LAYOUT[i]
		var depth := float(d["depth"])
		var fy := _floor_y(depth)
		var base_pos := Vector2(float(d["x"]), fy)
		var fly := float(d["fly"])

		var frames: Array[Texture2D] = []
		var t0 := load("res://assets/sprites/%s.png" % d["base"]) as Texture2D
		if t0 != null: frames.append(t0)
		for k in range(1, 4):
			var tk := load("res://assets/sprites/%s_%02d.png" % [d["base"], k]) as Texture2D
			if tk != null: frames.append(tk)

		var root := Node2D.new()
		root.position = base_pos
		root.z_index = int(fy)
		_world_layer.add_child(root)

		var sc := float(d["scale"]) * _depth_scale(depth)
		var sh := Sprite2D.new()
		sh.texture = shadow_tex
		var sh_scale := 0.72 if fly > 0.0 else 1.0
		sh.scale = Vector2(1.55 * sh_scale, 0.42 * sh_scale)
		sh.z_index = -1
		root.add_child(sh)

		var spr := Sprite2D.new()
		if frames.size() > 0:
			spr.texture = frames[0]
		spr.scale = Vector2(-sc, sc)
		spr.position = Vector2(0, -145.0 * sc - fly)
		root.add_child(spr)

		# Floating HP + ATB mini-bar above enemy
		var bar_bg := ColorRect.new()
		bar_bg.color = Color(0.05, 0.04, 0.10, 0.82)
		bar_bg.size = Vector2(130, 18)
		bar_bg.position = Vector2(-65, -290.0 * sc - fly - 36.0)
		root.add_child(bar_bg)

		var hp_fill := ColorRect.new()
		hp_fill.color = Color(0.95, 0.28, 0.30)
		hp_fill.size = Vector2(126, 9)
		hp_fill.position = Vector2(2, 2)
		bar_bg.add_child(hp_fill)

		var atb_fill := ColorRect.new()
		atb_fill.color = Color(1.0, 0.78, 0.22)
		atb_fill.size = Vector2(40, 4)
		atb_fill.position = Vector2(2, 12)
		bar_bg.add_child(atb_fill)

		_enemies.append({
			"name": d["name"],
			"frames": frames,
			"root": root,
			"sprite": spr,
			"hp_fill": hp_fill,
			"atb_fill": atb_fill,
			"base_pos": base_pos,
			"fly": fly,
			"scale": sc,
			"hp": float(d["hp"]),
			"max_hp": float(d["hp"]),
			"atb": 0.15 + i * 0.25,
			"hit_flash": 0.0,
		})
	_target_enemy_idx = 1


func _build_ui() -> void:
	_ui_layer = CanvasLayer.new()
	add_child(_ui_layer)

	# Ultimate dim overlay + cut-in banner
	_dim_overlay = ColorRect.new()
	_dim_overlay.color = Color(0.02, 0.01, 0.06, 0.0)
	_dim_overlay.set_anchors_preset(Control.PRESET_FULL_RECT)
	_dim_overlay.mouse_filter = Control.MOUSE_FILTER_IGNORE
	_ui_layer.add_child(_dim_overlay)

	_cutin_panel = Panel.new()
	_cutin_panel.position = Vector2(0, 380)
	_cutin_panel.size = Vector2(1920, 150)
	_cutin_panel.visible = false
	_cutin_panel.mouse_filter = Control.MOUSE_FILTER_IGNORE
	var c_style := StyleBoxFlat.new()
	c_style.bg_color = Color(0.12, 0.06, 0.22, 0.90)
	c_style.border_width_top = 4
	c_style.border_width_bottom = 4
	c_style.border_color = Color(1.0, 0.85, 0.25)
	_cutin_panel.add_theme_stylebox_override("panel", c_style)
	_ui_layer.add_child(_cutin_panel)

	_cutin_label = Label.new()
	_cutin_label.set_anchors_preset(Control.PRESET_FULL_RECT)
	_cutin_label.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	_cutin_label.vertical_alignment = VERTICAL_ALIGNMENT_CENTER
	_cutin_label.add_theme_font_size_override("font_size", 58)
	_cutin_label.add_theme_color_override("font_color", Color(1.0, 0.94, 0.65))
	_cutin_panel.add_child(_cutin_label)

	# Top HUD bar
	var top_bar := ColorRect.new()
	top_bar.color = Color(0.06, 0.05, 0.13, 0.80)
	top_bar.set_anchors_preset(Control.PRESET_TOP_WIDE)
	top_bar.offset_bottom = 96
	_ui_layer.add_child(top_bar)

	_wave_label = Label.new()
	_wave_label.position = Vector2(28, 22)
	_wave_label.add_theme_font_size_override("font_size", 34)
	top_bar.add_child(_wave_label)

	_timer_label = Label.new()
	_timer_label.position = Vector2(720, 22)
	_timer_label.add_theme_font_size_override("font_size", 34)
	_timer_label.add_theme_color_override("font_color", Color(1.0, 0.88, 0.42))
	top_bar.add_child(_timer_label)

	var btn_stage := _make_button("Stage", Vector2(1070, 14), Vector2(190, 68), Color(0.24, 0.32, 0.56), 26)
	btn_stage.pressed.connect(func():
		_stage_idx = (_stage_idx + 1) % STAGES.size()
		_apply_stage_bg()
		_update_hud()
	)
	top_bar.add_child(btn_stage)

	var btn_squad := _make_button("Squad", Vector2(1276, 14), Vector2(190, 68), Color(0.42, 0.25, 0.58), 26)
	btn_squad.pressed.connect(func():
		_squad_offset = (_squad_offset + 3) % ALL_HEROINES.size()
		_spawn_squad()
		_update_hud()
	)
	top_bar.add_child(btn_squad)

	_btn_speed = _make_button("1x", Vector2(1482, 14), Vector2(140, 68), Color(0.32, 0.30, 0.46), 26)
	_btn_speed.pressed.connect(func():
		_speed_mult = 2.0 if _speed_mult < 1.5 else 1.0
		_btn_speed.text = "2x" if _speed_mult > 1.5 else "1x"
	)
	top_bar.add_child(_btn_speed)

	_btn_auto = _make_button("AUTO: OFF", Vector2(1638, 14), Vector2(250, 68), Color(0.20, 0.46, 0.34), 26)
	_btn_auto.pressed.connect(func():
		_auto_battle = not _auto_battle
		_btn_auto.text = "AUTO: ON" if _auto_battle else "AUTO: OFF"
	)
	top_bar.add_child(_btn_auto)

	# Bottom KonoFan-inspired Party Cards + Skill Command Dock
	var bot_bar := ColorRect.new()
	bot_bar.color = Color(0.05, 0.04, 0.11, 0.88)
	bot_bar.set_anchors_preset(Control.PRESET_BOTTOM_WIDE)
	bot_bar.offset_top = -182
	_ui_layer.add_child(bot_bar)

	# 3 Heroine Party Cards on the left
	_hero_cards.clear()
	for i in 3:
		var card := Panel.new()
		card.position = Vector2(24 + i * 314, 16)
		card.size = Vector2(298, 150)
		var st := StyleBoxFlat.new()
		st.bg_color = Color(0.11, 0.09, 0.20, 0.95)
		st.corner_radius_top_left = 14
		st.corner_radius_top_right = 14
		st.corner_radius_bottom_left = 14
		st.corner_radius_bottom_right = 14
		st.border_width_left = 3
		st.border_width_right = 3
		st.border_width_top = 3
		st.border_width_bottom = 3
		st.border_color = Color(0.28, 0.24, 0.44)
		card.add_theme_stylebox_override("panel", st)
		bot_bar.add_child(card)

		var name_lbl := Label.new()
		name_lbl.position = Vector2(16, 10)
		name_lbl.add_theme_font_size_override("font_size", 26)
		card.add_child(name_lbl)

		var role_lbl := Label.new()
		role_lbl.position = Vector2(150, 14)
		role_lbl.add_theme_font_size_override("font_size", 20)
		role_lbl.add_theme_color_override("font_color", Color(0.78, 0.76, 0.92))
		card.add_child(role_lbl)

		var hp_bg := ColorRect.new()
		hp_bg.color = Color(0.06, 0.05, 0.10)
		hp_bg.position = Vector2(16, 54)
		hp_bg.size = Vector2(266, 20)
		card.add_child(hp_bg)
		var hp_fill := ColorRect.new()
		hp_fill.color = Color(0.24, 0.84, 0.46)
		hp_fill.size = Vector2(266, 20)
		hp_bg.add_child(hp_fill)

		var atb_bg := ColorRect.new()
		atb_bg.color = Color(0.06, 0.05, 0.10)
		atb_bg.position = Vector2(16, 84)
		atb_bg.size = Vector2(266, 14)
		card.add_child(atb_bg)
		var atb_fill := ColorRect.new()
		atb_fill.color = Color(0.26, 0.78, 1.00)
		atb_fill.size = Vector2(120, 14)
		atb_bg.add_child(atb_fill)

		var sup_bg := ColorRect.new()
		sup_bg.color = Color(0.06, 0.05, 0.10)
		sup_bg.position = Vector2(16, 108)
		sup_bg.size = Vector2(266, 14)
		card.add_child(sup_bg)
		var sup_fill := ColorRect.new()
		sup_fill.color = Color(1.00, 0.82, 0.22)
		sup_fill.size = Vector2(120, 14)
		sup_bg.add_child(sup_fill)

		var idx_copy := i
		var click_btn := Button.new()
		click_btn.flat = true
		click_btn.set_anchors_preset(Control.PRESET_FULL_RECT)
		click_btn.pressed.connect(func(): _active_hero_idx = idx_copy)
		card.add_child(click_btn)

		_hero_cards.append({
			"panel": card, "style": st, "name": name_lbl, "role": role_lbl,
			"hp": hp_fill, "atb": atb_fill, "sup": sup_fill,
		})

	# 4 Skill Command Buttons on the right
	_btn_atk = _make_button("ATTACK", Vector2(980, 26), Vector2(215, 130), Color(0.20, 0.44, 0.76), 26)
	_btn_atk.pressed.connect(func(): _trigger_action(0))
	bot_bar.add_child(_btn_atk)

	_btn_s1 = _make_button("SKILL 1\nAoE", Vector2(1210, 26), Vector2(215, 130), Color(0.78, 0.34, 0.22), 24)
	_btn_s1.pressed.connect(func(): _trigger_action(1))
	bot_bar.add_child(_btn_s1)

	_btn_s2 = _make_button("SKILL 2\nHeal", Vector2(1440, 26), Vector2(215, 130), Color(0.18, 0.56, 0.44), 24)
	_btn_s2.pressed.connect(func(): _trigger_action(2))
	bot_bar.add_child(_btn_s2)

	_btn_ult = _make_button("ULTIMATE\nSUPER", Vector2(1670, 26), Vector2(226, 130), Color(0.86, 0.64, 0.12), 25)
	_btn_ult.pressed.connect(func(): _trigger_action(3))
	bot_bar.add_child(_btn_ult)


func _make_button(label: String, pos: Vector2, sz: Vector2, bg: Color, fsize: int) -> Button:
	var b := Button.new()
	b.text = label
	b.position = pos
	b.size = sz
	b.add_theme_font_size_override("font_size", fsize)
	var style := StyleBoxFlat.new()
	style.bg_color = bg
	style.corner_radius_top_left = 14
	style.corner_radius_top_right = 14
	style.corner_radius_bottom_left = 14
	style.corner_radius_bottom_right = 14
	b.add_theme_stylebox_override("normal", style)
	return b


func _unhandled_input(event: InputEvent) -> void:
	if event is InputEventMouseButton and event.pressed and event.button_index == MOUSE_BUTTON_LEFT:
		var wp := get_global_mouse_position()
		var best := 230.0
		for i in _enemies.size():
			var e: Dictionary = _enemies[i]
			var center := (e["base_pos"] as Vector2) + Vector2(0, -100 - float(e["fly"]))
			var d := wp.distance_to(center)
			if d < best:
				best = d
				_target_enemy_idx = i


func _trigger_action(kind: int) -> void:
	if _heroes.is_empty() or _enemies.is_empty():
		return
	var h: Dictionary = _heroes[_active_hero_idx]
	if float(h["atk_timer"]) > 0.0:
		return
	if kind == 1 and float(h["s1_cd"]) > 0.0:
		return
	if kind == 2 and float(h["s2_cd"]) > 0.0:
		return
	if kind == 3 and float(h["super"]) < 100.0:
		return

	h["atk_timer"] = 0.64
	h["atb"] = 0.0
	if kind == 1: h["s1_cd"] = 8.0
	if kind == 2: h["s2_cd"] = 12.0
	if kind == 3:
		h["super"] = 0.0
	else:
		h["super"] = minf(100.0, float(h["super"]) + (30.0 if kind > 0 else 20.0))

	if kind == 2:
		# Party Heal + Buff
		for ally in _heroes:
			ally["hp"] = minf(float(ally["max_hp"]), float(ally["hp"]) + 65.0)
			_spawn_float_text((ally["base_pos"] as Vector2) + Vector2(-70, -290), "+65 HP", Color(0.32, 0.98, 0.56))
	elif kind == 3:
		# Dramatic Ultimate cut-in + camera zoom + AoE burst
		_zoom_timer = 0.72
		_zoom_focus = (h["base_pos"] as Vector2) + Vector2(-140, -150)
		_shake_timer = 0.38
		_cutin_timer = 0.85
		_cutin_label.text = "%s  —  %s" % [String(h["name"]).to_upper(), String(h["ult"])]
		_cutin_panel.visible = true
		var dmg := randi_range(290, 370)
		for e in _enemies:
			_apply_damage(e, dmg, h["color"] as Color, "ULT! -%d" % dmg)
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

	_active_hero_idx = (_active_hero_idx + 1) % _heroes.size()


func _apply_damage(e: Dictionary, dmg: int, fx_col: Color, msg: String) -> void:
	e["hp"] = float(e["hp"]) - float(dmg)
	e["hit_flash"] = 0.22

	_hit_particles.position = (e["base_pos"] as Vector2) + Vector2(0, -120 - float(e["fly"]))
	_hit_particles.color = fx_col
	_hit_particles.restart()
	_hit_particles.emitting = true

	_spawn_float_text((e["base_pos"] as Vector2) + Vector2(-90, -250 - float(e["fly"])), msg, fx_col)

	if float(e["hp"]) <= 0.0:
		e["hp"] = float(e["max_hp"])
		_wave += 1
		_spawn_float_text((e["base_pos"] as Vector2) + Vector2(-80, -320), "WAVE %d!" % _wave, Color(1, 0.95, 0.35))


func _spawn_float_text(pos: Vector2, msg: String, col: Color) -> void:
	var lbl := Label.new()
	lbl.text = msg
	lbl.position = pos
	lbl.add_theme_font_size_override("font_size", 40)
	lbl.add_theme_color_override("font_color", col)
	lbl.z_index = 60
	_fx_layer.add_child(lbl)
	_float_texts.append({"label": lbl, "age": 0.0})


func _process(delta: float) -> void:
	var dt := delta * _speed_mult
	_elapsed += dt
	_battle_time = maxf(0.0, _battle_time - dt)
	if _battle_time <= 0.0:
		_battle_time = 90.0

	# Ultimate cut-in & camera zoom/shake
	if _cutin_timer > 0.0:
		_cutin_timer -= delta
		_dim_overlay.color.a = clampf(_cutin_timer * 0.55, 0.0, 0.42)
		if _cutin_timer <= 0.0:
			_cutin_panel.visible = false
			_dim_overlay.color.a = 0.0

	var target_zoom := Vector2(1.16, 1.16) if _zoom_timer > 0.0 else Vector2(1.0, 1.0)
	var target_cam := _zoom_focus if _zoom_timer > 0.0 else Vector2(960 + sin(_elapsed * 0.7) * 9.0, 540 + cos(_elapsed * 0.5) * 5.0)
	if _zoom_timer > 0.0:
		_zoom_timer -= delta
	_cam.zoom = _cam.zoom.lerp(target_zoom, delta * 7.0)
	var cam_pos := _cam.position.lerp(target_cam, delta * 7.0)
	if _shake_timer > 0.0:
		_shake_timer -= delta
		cam_pos += Vector2(randf_range(-16, 16), randf_range(-12, 12))
	_cam.position = cam_pos

	# Animate heroines
	for i in _heroes.size():
		var h: Dictionary = _heroes[i]
		h["atb"] = minf(1.0, float(h["atb"]) + dt * 0.26)
		h["s1_cd"] = maxf(0.0, float(h["s1_cd"]) - dt)
		h["s2_cd"] = maxf(0.0, float(h["s2_cd"]) - dt)
		var spr: Sprite2D = h["sprite"]
		var root: Node2D = h["root"]

		if float(h["hit_flash"]) > 0.0:
			h["hit_flash"] = float(h["hit_flash"]) - delta
			spr.modulate = Color(1.0, 0.55, 0.55)
		else:
			spr.modulate = Color.WHITE

		if float(h["atk_timer"]) > 0.0:
			h["atk_timer"] = maxf(0.0, float(h["atk_timer"]) - dt)
			var p: float = 1.0 - (float(h["atk_timer"]) / 0.64)
			var atk: Array = h["attack"]
			if atk.size() > 0:
				spr.texture = atk[clampi(int(p * atk.size()), 0, atk.size() - 1)]
			root.position = (h["base_pos"] as Vector2) + Vector2(-sin(p * PI) * 165.0, 0)
		else:
			var idle: Array = h["idle"]
			if idle.size() > 0:
				spr.texture = idle[(int(_elapsed * 7.5) + i * 2) % idle.size()]
			root.position = h["base_pos"] as Vector2

	if _auto_battle and not _heroes.is_empty():
		var ah: Dictionary = _heroes[_active_hero_idx]
		if float(ah["atb"]) >= 1.0 and float(ah["atk_timer"]) <= 0.0:
			if float(ah["super"]) >= 100.0:
				_trigger_action(3)
			elif float(ah["s1_cd"]) <= 0.0:
				_trigger_action(1)
			elif float(ah["s2_cd"]) <= 0.0 and float(ah["hp"]) < float(ah["max_hp"]) * 0.75:
				_trigger_action(2)
			else:
				_trigger_action(0)

	# Animate enemies + enemy counter-attacks
	for i in _enemies.size():
		var e: Dictionary = _enemies[i]
		var frames: Array = e["frames"]
		if frames.size() > 0:
			e["sprite"].texture = frames[(int(_elapsed * 5.2) + i) % frames.size()]
		var bob := sin(_elapsed * 3.4 + i * 1.4) * (10.0 if float(e["fly"]) > 0.0 else 4.0)
		e["sprite"].position.y = -145.0 * float(e["scale"]) - float(e["fly"]) + bob
		e["hp_fill"].size.x = 126.0 * clampf(float(e["hp"]) / float(e["max_hp"]), 0.0, 1.0)
		e["atb"] = minf(1.0, float(e["atb"]) + dt * 0.16)
		e["atb_fill"].size.x = 126.0 * float(e["atb"])

		if float(e["atb"]) >= 1.0 and not _heroes.is_empty():
			e["atb"] = 0.0
			var victim: Dictionary = _heroes[randi() % _heroes.size()]
			var edmg := randi_range(16, 28)
			victim["hp"] = maxf(25.0, float(victim["hp"]) - float(edmg))
			victim["hit_flash"] = 0.20
			_spawn_float_text((victim["base_pos"] as Vector2) + Vector2(-60, -270), "-%d" % edmg, Color(1.0, 0.35, 0.35))

		if float(e["hit_flash"]) > 0.0:
			e["hit_flash"] = float(e["hit_flash"]) - delta
			e["sprite"].modulate = Color(1.0, 0.52, 0.52)
		else:
			e["sprite"].modulate = Color.WHITE

	# Rings
	if not _enemies.is_empty():
		var te: Dictionary = _enemies[clampi(_target_enemy_idx, 0, _enemies.size() - 1)]
		var p := 1.0 + 0.08 * sin(_elapsed * 7.0)
		_target_ring.position = te["base_pos"] as Vector2
		_target_ring.scale = Vector2(1.9 * p, 0.52 * p)
	if not _heroes.is_empty():
		var ah: Dictionary = _heroes[_active_hero_idx]
		var p := 1.0 + 0.08 * sin(_elapsed * 7.0)
		_active_ring.position = ah["root"].position
		_active_ring.scale = Vector2(2.0 * p, 0.55 * p)

	# Floating damage text
	for i in range(_float_texts.size() - 1, -1, -1):
		var item: Dictionary = _float_texts[i]
		item["age"] = float(item["age"]) + delta
		var lbl: Label = item["label"]
		lbl.position.y -= 95.0 * delta
		lbl.modulate.a = clampf(1.0 - float(item["age"]) / 0.95, 0.0, 1.0)
		if float(item["age"]) >= 0.95:
			lbl.queue_free()
			_float_texts.remove_at(i)

	_update_hud()


func _update_hud() -> void:
	var st: Dictionary = STAGES[_stage_idx]
	if _wave_label != null:
		_wave_label.text = "WAVE %d/3  |  %s" % [((_wave - 1) % 3) + 1, String(st["name"])]
	if _timer_label != null:
		var mins := int(_battle_time) / 60
		var secs := int(_battle_time) % 60
		_timer_label.text = "%02d:%02d" % [mins, secs]

	for i in mini(_heroes.size(), _hero_cards.size()):
		var h: Dictionary = _heroes[i]
		var c: Dictionary = _hero_cards[i]
		c["name"].text = String(h["name"])
		c["role"].text = String(h["role"])
		c["hp"].size.x = 266.0 * clampf(float(h["hp"]) / float(h["max_hp"]), 0.0, 1.0)
		c["atb"].size.x = 266.0 * clampf(float(h["atb"]), 0.0, 1.0)
		c["sup"].size.x = 266.0 * clampf(float(h["super"]) / 100.0, 0.0, 1.0)
		var st_box: StyleBoxFlat = c["style"]
		st_box.border_color = Color(1.0, 0.85, 0.24) if i == _active_hero_idx else Color(0.28, 0.24, 0.44)

	if not _heroes.is_empty():
		var ah: Dictionary = _heroes[_active_hero_idx]
		_btn_s1.disabled = float(ah["s1_cd"]) > 0.0
		_btn_s1.text = "SKILL 1\n%ds" % int(ceil(float(ah["s1_cd"]))) if float(ah["s1_cd"]) > 0.0 else "SKILL 1\nAoE"
		_btn_s2.disabled = float(ah["s2_cd"]) > 0.0
		_btn_s2.text = "SKILL 2\n%ds" % int(ceil(float(ah["s2_cd"]))) if float(ah["s2_cd"]) > 0.0 else "SKILL 2\nHeal"
		_btn_ult.disabled = float(ah["super"]) < 100.0
