extends Node2D

const ALL_HEROINES := [
	{"slug": "rin",     "name": "Rin",     "color": Color(1.00, 0.42, 0.32)},
	{"slug": "akane",   "name": "Akane",   "color": Color(1.00, 0.56, 0.22)},
	{"slug": "vesper",  "name": "Vesper",  "color": Color(0.72, 0.36, 1.00)},
	{"slug": "aoi",     "name": "Aoi",     "color": Color(0.32, 0.76, 1.00)},
	{"slug": "hina",    "name": "Hina",    "color": Color(0.45, 0.92, 0.58)},
	{"slug": "yuki",    "name": "Yuki",    "color": Color(0.80, 0.60, 1.00)},
	{"slug": "unicorn", "name": "Unicorn", "color": Color(1.00, 0.90, 0.44)},
	{"slug": "kolobok", "name": "Kolobok", "color": Color(0.96, 0.74, 0.26)},
]

const STAGE_BGS := [
	"res://assets/backgrounds/party_bg_ruins.png",
	"res://assets/backgrounds/party_bg_forest.png",
	"res://assets/backgrounds/party_bg_dragon.png",
]
const STAGE_NAMES := ["Ruins", "Forest", "Dragon Lair"]

const HERO_SLOTS := [
	Vector2(1240, 760),
	Vector2(1470, 835),
	Vector2(1680, 780),
]

const ENEMY_DEFS := [
	{"name": "Slime", "base": "monster_slime", "pos": Vector2(300, 775), "scale": 0.56, "hp": 360.0},
	{"name": "Golem", "base": "monster_golem", "pos": Vector2(560, 830), "scale": 0.70, "hp": 540.0},
	{"name": "Bat",   "base": "monster_bat",   "pos": Vector2(430, 620), "scale": 0.48, "hp": 320.0},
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

var _header_label: Label
var _status_label: Label
var _btn_ult: Button
var _btn_auto: Button

var _heroes: Array = []
var _enemies: Array = []
var _float_texts: Array = []

var _stage_idx := 0
var _squad_offset := 0
var _target_enemy_idx := 1
var _active_hero_idx := 0
var _auto_battle := false
var _wave := 1
var _elapsed := 0.0
var _shake_timer := 0.0
var _zoom_timer := 0.0


func _ready() -> void:
	_cam = Camera2D.new()
	_cam.position = Vector2(960, 540)
	_cam.enabled = true
	add_child(_cam)

	_world_layer = Node2D.new()
	add_child(_world_layer)

	_fx_layer = Node2D.new()
	_fx_layer.z_index = 40
	add_child(_fx_layer)

	_build_background()
	_build_particles()
	_build_rings()
	_build_ui()
	_spawn_squad()
	_spawn_enemies()
	_update_hud()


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
	_bg_sprite.z_index = -50
	_world_layer.add_child(_bg_sprite)
	_apply_stage_bg()


func _apply_stage_bg() -> void:
	var tex := load(STAGE_BGS[_stage_idx]) as Texture2D
	if tex != null:
		_bg_sprite.texture = tex
		var sx := 2100.0 / float(tex.get_width())
		var sy := 1200.0 / float(tex.get_height())
		var s := maxf(sx, sy)
		_bg_sprite.scale = Vector2(s, s)


func _build_particles() -> void:
	_ambient_particles = CPUParticles2D.new()
	_ambient_particles.position = Vector2(960, 500)
	_ambient_particles.amount = 36
	_ambient_particles.lifetime = 4.5
	_ambient_particles.emission_shape = CPUParticles2D.EMISSION_SHAPE_RECTANGLE
	_ambient_particles.emission_rect_extents = Vector2(920, 420)
	_ambient_particles.direction = Vector2(0, -1)
	_ambient_particles.spread = 45.0
	_ambient_particles.gravity = Vector2(0, -12)
	_ambient_particles.initial_velocity_min = 15.0
	_ambient_particles.initial_velocity_max = 45.0
	_ambient_particles.scale_amount_min = 4.0
	_ambient_particles.scale_amount_max = 9.0
	_ambient_particles.color = Color(1.0, 0.92, 0.65, 0.5)
	_ambient_particles.z_index = -5
	_world_layer.add_child(_ambient_particles)

	_hit_particles = CPUParticles2D.new()
	_hit_particles.emitting = false
	_hit_particles.one_shot = true
	_hit_particles.explosiveness = 0.92
	_hit_particles.amount = 28
	_hit_particles.lifetime = 0.45
	_hit_particles.spread = 180.0
	_hit_particles.gravity = Vector2(0, 260)
	_hit_particles.initial_velocity_min = 180.0
	_hit_particles.initial_velocity_max = 520.0
	_hit_particles.scale_amount_min = 8.0
	_hit_particles.scale_amount_max = 18.0
	_fx_layer.add_child(_hit_particles)


func _build_rings() -> void:
	_target_ring = Sprite2D.new()
	_target_ring.texture = _make_circle_tex(Color(1.0, 0.28, 0.28, 0.92), true)
	_target_ring.scale = Vector2(1.9, 0.55)
	_target_ring.z_index = -2
	_world_layer.add_child(_target_ring)

	_active_ring = Sprite2D.new()
	_active_ring.texture = _make_circle_tex(Color(1.0, 0.85, 0.25, 0.95), true)
	_active_ring.scale = Vector2(2.0, 0.58)
	_active_ring.z_index = -2
	_world_layer.add_child(_active_ring)


func _spawn_squad() -> void:
	for h in _heroes:
		if is_instance_valid(h["root"]):
			h["root"].queue_free()
	_heroes.clear()

	var shadow_tex := _make_circle_tex(Color(0, 0, 0, 0.42), false)
	for i in 3:
		var spec: Dictionary = ALL_HEROINES[(_squad_offset + i) % ALL_HEROINES.size()]
		var idle_frames: Array[Texture2D] = []
		var atk_frames: Array[Texture2D] = []
		for f in 8:
			var t_i := load("res://assets/sprites/sprite_%s_battle_idle_%02d.png" % [spec["slug"], f]) as Texture2D
			var t_a := load("res://assets/sprites/sprite_%s_battle_attack_%02d.png" % [spec["slug"], f]) as Texture2D
			if t_i != null: idle_frames.append(t_i)
			if t_a != null: atk_frames.append(t_a)

		var root := Node2D.new()
		root.position = HERO_SLOTS[i]
		root.z_index = 10 + i * 2
		_world_layer.add_child(root)

		var sh := Sprite2D.new()
		sh.texture = shadow_tex
		sh.scale = Vector2(1.65, 0.46)
		sh.z_index = -1
		root.add_child(sh)

		var spr := Sprite2D.new()
		if idle_frames.size() > 0:
			spr.texture = idle_frames[0]
		var sc := 0.88 if i != 1 else 0.96
		spr.scale = Vector2(sc, sc)
		spr.position = Vector2(0, -185.0 * sc)
		root.add_child(spr)

		_heroes.append({
			"slug": spec["slug"],
			"name": spec["name"],
			"color": spec["color"],
			"idle": idle_frames,
			"attack": atk_frames,
			"root": root,
			"sprite": spr,
			"base_pos": HERO_SLOTS[i],
			"atb": 0.35 + i * 0.22,
			"super": 40.0,
			"atk_timer": 0.0,
		})
	_active_hero_idx = 0


func _spawn_enemies() -> void:
	for e in _enemies:
		if is_instance_valid(e["root"]):
			e["root"].queue_free()
	_enemies.clear()

	var shadow_tex := _make_circle_tex(Color(0, 0, 0, 0.42), false)
	for i in ENEMY_DEFS.size():
		var d: Dictionary = ENEMY_DEFS[i]
		var frames: Array[Texture2D] = []
		var t0 := load("res://assets/sprites/%s.png" % d["base"]) as Texture2D
		if t0 != null: frames.append(t0)
		for k in range(1, 4):
			var tk := load("res://assets/sprites/%s_%02d.png" % [d["base"], k]) as Texture2D
			if tk != null: frames.append(tk)

		var root := Node2D.new()
		root.position = d["pos"]
		root.z_index = 10 + i * 2
		_world_layer.add_child(root)

		var sh := Sprite2D.new()
		sh.texture = shadow_tex
		sh.scale = Vector2(1.6, 0.45)
		sh.z_index = -1
		root.add_child(sh)

		var spr := Sprite2D.new()
		if frames.size() > 0:
			spr.texture = frames[0]
		var sc: float = d["scale"]
		spr.scale = Vector2(-sc, sc) # face right toward heroines
		spr.position = Vector2(0, -140.0 * sc)
		root.add_child(spr)

		_enemies.append({
			"name": d["name"],
			"frames": frames,
			"root": root,
			"sprite": spr,
			"base_pos": d["pos"],
			"hp": d["hp"],
			"max_hp": d["hp"],
			"hit_flash": 0.0,
		})
	_target_enemy_idx = 1


func _build_ui() -> void:
	_ui_layer = CanvasLayer.new()
	add_child(_ui_layer)

	# Top bar
	var top_bar := ColorRect.new()
	top_bar.color = Color(0.07, 0.06, 0.14, 0.78)
	top_bar.set_anchors_preset(Control.PRESET_TOP_WIDE)
	top_bar.offset_bottom = 104
	_ui_layer.add_child(top_bar)

	_header_label = Label.new()
	_header_label.position = Vector2(32, 26)
	_header_label.add_theme_font_size_override("font_size", 36)
	top_bar.add_child(_header_label)

	var btn_stage := _make_button("Stage", Vector2(1140, 16), Vector2(230, 72), Color(0.24, 0.32, 0.56))
	btn_stage.pressed.connect(func():
		_stage_idx = (_stage_idx + 1) % STAGE_BGS.size()
		_apply_stage_bg()
		_update_hud()
	)
	top_bar.add_child(btn_stage)

	var btn_squad := _make_button("Next Squad", Vector2(1390, 16), Vector2(260, 72), Color(0.42, 0.25, 0.58))
	btn_squad.pressed.connect(func():
		_squad_offset = (_squad_offset + 3) % ALL_HEROINES.size()
		_spawn_squad()
		_update_hud()
	)
	top_bar.add_child(btn_squad)

	_btn_auto = _make_button("Auto: OFF", Vector2(1670, 16), Vector2(220, 72), Color(0.20, 0.46, 0.34))
	_btn_auto.pressed.connect(func():
		_auto_battle = not _auto_battle
		_btn_auto.text = "Auto: ON" if _auto_battle else "Auto: OFF"
	)
	top_bar.add_child(_btn_auto)

	# Bottom command dock
	var bot_bar := ColorRect.new()
	bot_bar.color = Color(0.06, 0.05, 0.13, 0.84)
	bot_bar.set_anchors_preset(Control.PRESET_BOTTOM_WIDE)
	bot_bar.offset_top = -168
	_ui_layer.add_child(bot_bar)

	_status_label = Label.new()
	_status_label.position = Vector2(36, 26)
	_status_label.add_theme_font_size_override("font_size", 30)
	bot_bar.add_child(_status_label)

	var btn_atk := _make_button("ATTACK", Vector2(990, 30), Vector2(270, 108), Color(0.22, 0.46, 0.78))
	btn_atk.pressed.connect(func(): _trigger_action(0))
	bot_bar.add_child(btn_atk)

	var btn_skill := _make_button("SKILL", Vector2(1290, 30), Vector2(270, 108), Color(0.78, 0.36, 0.22))
	btn_skill.pressed.connect(func(): _trigger_action(1))
	bot_bar.add_child(btn_skill)

	_btn_ult = _make_button("ULTIMATE", Vector2(1590, 30), Vector2(290, 108), Color(0.86, 0.66, 0.14))
	_btn_ult.pressed.connect(func(): _trigger_action(2))
	bot_bar.add_child(_btn_ult)


func _make_button(label: String, pos: Vector2, sz: Vector2, bg: Color) -> Button:
	var b := Button.new()
	b.text = label
	b.position = pos
	b.size = sz
	b.add_theme_font_size_override("font_size", 30)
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
		var best := 220.0
		for i in _enemies.size():
			var d := wp.distance_to(_enemies[i]["base_pos"] + Vector2(0, -100))
			if d < best:
				best = d
				_target_enemy_idx = i


func _trigger_action(kind: int) -> void:
	if _heroes.is_empty() or _enemies.is_empty():
		return
	var h: Dictionary = _heroes[_active_hero_idx]
	if h["atk_timer"] > 0.0:
		return
	if kind == 2 and h["super"] < 100.0:
		return

	h["atk_timer"] = 0.64
	h["atb"] = 0.0
	if kind == 2:
		h["super"] = 0.0
	else:
		h["super"] = minf(100.0, h["super"] + (35.0 if kind == 1 else 22.0))

	var dmg := randi_range(260, 340) if kind == 2 else (randi_range(140, 195) if kind == 1 else randi_range(85, 125))
	if kind == 2:
		_zoom_timer = 0.45
		_shake_timer = 0.32
		for e in _enemies:
			_apply_damage(e, dmg, h["color"], "ULTIMATE! -%d" % dmg)
	else:
		_shake_timer = 0.18 if kind == 1 else 0.08
		var target: Dictionary = _enemies[clampi(_target_enemy_idx, 0, _enemies.size() - 1)]
		_apply_damage(target, dmg, h["color"], ("SKILL -%d" if kind == 1 else "-%d") % dmg)

	_active_hero_idx = (_active_hero_idx + 1) % _heroes.size()


func _apply_damage(e: Dictionary, dmg: int, fx_col: Color, msg: String) -> void:
	e["hp"] -= dmg
	e["hit_flash"] = 0.22

	_hit_particles.position = e["base_pos"] + Vector2(0, -120)
	_hit_particles.color = fx_col
	_hit_particles.restart()
	_hit_particles.emitting = true

	_spawn_float_text(e["base_pos"] + Vector2(-90, -240), msg, fx_col)

	if e["hp"] <= 0.0:
		e["hp"] = e["max_hp"]
		_wave += 1
		_spawn_float_text(e["base_pos"] + Vector2(-80, -300), "WAVE %d!" % _wave, Color(1, 0.95, 0.35))


func _spawn_float_text(pos: Vector2, msg: String, col: Color) -> void:
	var lbl := Label.new()
	lbl.text = msg
	lbl.position = pos
	lbl.add_theme_font_size_override("font_size", 42)
	lbl.add_theme_color_override("font_color", col)
	lbl.z_index = 60
	_fx_layer.add_child(lbl)
	_float_texts.append({"label": lbl, "age": 0.0})


func _process(delta: float) -> void:
	_elapsed += delta

	# Camera breathing + zoom + shake
	var target_zoom := Vector2(1.10, 1.10) if _zoom_timer > 0.0 else Vector2(1.0, 1.0)
	if _zoom_timer > 0.0:
		_zoom_timer -= delta
	_cam.zoom = _cam.zoom.lerp(target_zoom, delta * 8.0)
	var cam_pos := Vector2(960 + sin(_elapsed * 0.7) * 10.0, 540 + cos(_elapsed * 0.5) * 6.0)
	if _shake_timer > 0.0:
		_shake_timer -= delta
		cam_pos += Vector2(randf_range(-18, 18), randf_range(-14, 14))
	_cam.position = cam_pos

	# Animate heroines
	for i in _heroes.size():
		var h: Dictionary = _heroes[i]
		h["atb"] = minf(1.0, h["atb"] + delta * 0.28)
		var spr: Sprite2D = h["sprite"]
		var root: Node2D = h["root"]
		if float(h["atk_timer"]) > 0.0:
			h["atk_timer"] = maxf(0.0, float(h["atk_timer"]) - delta)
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
		if ah["atb"] >= 1.0 and ah["atk_timer"] <= 0.0:
			_trigger_action(2 if ah["super"] >= 100.0 else (1 if randf() > 0.55 else 0))

	# Animate enemies
	for i in _enemies.size():
		var e: Dictionary = _enemies[i]
		var frames: Array = e["frames"]
		if frames.size() > 0:
			e["sprite"].texture = frames[(int(_elapsed * 5.2) + i) % frames.size()]
		e["root"].position = e["base_pos"] + Vector2(0, sin(_elapsed * 3.4 + i * 1.4) * 8.0)
		if e["hit_flash"] > 0.0:
			e["hit_flash"] -= delta
			e["sprite"].modulate = Color(1.0, 0.52, 0.52)
		else:
			e["sprite"].modulate = Color.WHITE

	# Rings
	if not _enemies.is_empty():
		var te: Dictionary = _enemies[clampi(_target_enemy_idx, 0, _enemies.size() - 1)]
		var p := 1.0 + 0.08 * sin(_elapsed * 7.0)
		_target_ring.position = te["base_pos"]
		_target_ring.scale = Vector2(1.9 * p, 0.55 * p)
	if not _heroes.is_empty():
		var ah: Dictionary = _heroes[_active_hero_idx]
		var p := 1.0 + 0.08 * sin(_elapsed * 7.0)
		_active_ring.position = ah["root"].position
		_active_ring.scale = Vector2(2.0 * p, 0.58 * p)

	# Floating damage text
	for i in range(_float_texts.size() - 1, -1, -1):
		var item: Dictionary = _float_texts[i]
		item["age"] += delta
		var lbl: Label = item["label"]
		lbl.position.y -= 95.0 * delta
		lbl.modulate.a = clampf(1.0 - item["age"] / 0.95, 0.0, 1.0)
		if item["age"] >= 0.95:
			lbl.queue_free()
			_float_texts.remove_at(i)

	_update_hud()


func _update_hud() -> void:
	if _header_label != null:
		_header_label.text = "Vaiwu Godot 4  |  Wave %d  |  %s" % [_wave, STAGE_NAMES[_stage_idx]]
	if _status_label != null and not _heroes.is_empty():
		var h: Dictionary = _heroes[_active_hero_idx]
		_status_label.text = "Active: %s   ATB %d%%   SUPER %d%%\nSquad: %s / %s / %s" % [
			h["name"], int(h["atb"] * 100), int(h["super"]),
			_heroes[0]["name"], _heroes[1]["name"], _heroes[2]["name"]
		]
		if _btn_ult != null:
			_btn_ult.disabled = h["super"] < 100.0
