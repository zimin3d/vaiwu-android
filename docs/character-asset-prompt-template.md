# Универсальный шаблон промптов для генерации нового персонажа (ComfyUI)

Этот документ — единый стандарт промптов и настроек для создания полного комплекта ассетов любого нового персонажа (героини или монстра) на локальном сервере ComfyUI (`http://192.168.0.176:8188/`, RTX 3060 12 GB).

> Связанный документ с техническими деталями 3-Keyframe видео-пайплайна для `Idle` + `Attack`: [battle-animation-generation-template.md](battle-animation-generation-template.md).

---

## 0. Единый блок `<CHARACTER_DNA>` (заполняется 1 раз на персонажа)

Чтобы лицо, причёска, цвета и одежда не «плыли» между портретом, эмоциями, общим видом и боевыми анимациями, сначала фиксируются 6 переменных:

- `<SLUG>`: системный ID, например `rin`, `akane`, `vesper`
- `<SPECIES_GENDER>`: `anime girl` / `anime fox-ear girl` / `cute round bread creature` / `chibi stone golem monster`
- `<HAIR_EYES>`: `short pastel pink bob hair, bright magenta eyes`
- `<OUTFIT>`: `white sailor school blouse with red ribbon, pleated purple skirt, white knee socks, brown loafers`
- `<WEAPON_OR_ELEMENT>`: `glowing crimson fire magic staff` / `blazing orange fox-fire claws`
- `<STYLE_TAG>`: `vibrant cel-shaded anime JRPG game art, clean dark lineart, KonoSuba Fantastic Days / Genshin aesthetic`
- `<NEGATIVE_COMMON>`:
  ```text
  text, watermark, signature, logo, UI, frame, border, multiple characters, extra limbs, extra fingers, deformed face, cross-eyed, blurry, lowres, jpeg artifacts, drop shadow, floor, background clutter
  ```

> **Важно для нечеловеческих персонажей (Колобок, монстры):** всегда использовать `Qwen Image 2.1` (`qwen_image_2.1_int8_convrot.safetensors`) и **пропускать** проход через `animergePonyXL_v60`, иначе PonyXL пытается дорисовать гуманоидные черты.

---

## 1. Общий вид (Full-Body Character Reference)

**Назначение:** эталон внешности в полный рост (для экрана персонажа, превью, и как `image`-референс для всех остальных ассетов).  
**Модель:** `qwen_image_2.1_int8_convrot.safetensors` (`768×1024`, `steps=20`, `cfg=4.0`, `euler` / `simple`).  
**Опциональный аниме-полиш (только для героинь-людей):** `animergePonyXL_v60.safetensors` img2img (`denoise=0.25–0.28`, `steps=22`, `cfg=6.0`, `dpmpp_2m` / `karras`).

**Prompt:**
```text
Full-body standing character illustration of <SPECIES_GENDER>, <HAIR_EYES>, wearing <OUTFIT>, holding <WEAPON_OR_ELEMENT>, confident heroic standing pose, slight 3/4 front-left angle, full shoes and head clearly visible with breathing room at top and bottom, <STYLE_TAG>, isolated on pure solid flat #FFFFFF white background, even studio lighting, no shadow, no floor
```

**Выходной файл:** `assets/characters/<SLUG>_fullbody.png` (прозрачный RGBA после удаления `#FFFFFF`).

---

## 2. Портрет / Голова (Head & Bust Portrait)

**Назначение:** аватарки в экране выбора пати (`Party Setup`), нижние карточки боевого HUD, иконки диалогов.  
**Размер:** генерация `768×768` → ресайз в `256×256` (или `512×512`).  
**Модель:** `qwen_image_2.1_int8_convrot.safetensors` (или кроп верхней 46% области из `<SLUG>_fullbody.png` / `sprite_<SLUG>_battle_idle_00.png` на градиентный фон цвета стихии для 100% совпадения лица).

**Prompt (если генерировать отдельно):**
```text
Square bust-up anime character portrait of <SPECIES_GENDER>, <HAIR_EYES>, wearing <OUTFIT>, head and shoulders centered in frame, looking slightly toward the viewer with a friendly confident smile, <STYLE_TAG>, soft glowing elemental gradient background, sharp crisp eyes, high detail face
```

**Выходной файл:** `assets/portraits/portrait_<SLUG>.png` (`256×256`).

---

## 3. Эмоции (Expressions Pack)

**Назначение:** диалоги, сюжетные вставки, реакция на урон/победу, подводка к ульте.  
**Как делать консистентно:** брать готовый портрет `portrait_<SLUG>.png` как вход в img2img (`denoise=0.35–0.45` на `animergePonyXL_v60` или `Qwen Image 2.1`) и менять **только** блок `<EXPRESSION>`!

**Базовый шаблон:**
```text
Square bust-up anime character portrait of <SPECIES_GENDER>, <HAIR_EYES>, wearing <OUTFIT>, <EXPRESSION>, same character face and outfit, <STYLE_TAG>, isolated on pure solid flat #FFFFFF white background
```

**Таблица подстановок `<EXPRESSION>`:**

| Ключ | Файл | Подстановка `<EXPRESSION>` |
|---|---|---|
| `neutral` | `expr_<SLUG>_neutral.png` | `calm neutral expression, relaxed eyes, gentle closed mouth` |
| `happy` | `expr_<SLUG>_happy.png` | `bright happy smile, sparkling eyes, cheerful warm expression` |
| `angry` | `expr_<SLUG>_angry.png` | `fierce angry expression, furrowed brows, shouting battle cry, glowing intense eyes` |
| `surprised` | `expr_<SLUG>_surprised.png` | `wide-eyed shocked surprised expression, open mouth, raised eyebrows` |
| `sad` | `expr_<SLUG>_sad.png` | `sad worried expression, slightly teary eyes, downturned mouth` |
| `blush` | `expr_<SLUG>_blush.png` | `shy embarrassed expression, soft pink blush on cheeks, looking slightly away` |
| `determined` | `expr_<SLUG>_determined.png` | `smirk of determination, confident battle-ready gaze, dramatic anime lighting on face` |

---

## 4. Боевая Idle-анимация (8 кадров, `448×448` RGBA)

**Направление:**
- **Героини:** `3/4 side view facing LEFT` (стоят справа, смотрят влево на врагов).
- **Враги / монстры:** `3/4 side view facing RIGHT` (стоят слева, смотрят вправо на героинь).

**Ключевой кадр (Keyframe 0 — `Qwen Image 2.1`, `768×768`):**
```text
Anime JRPG battle sprite of <SPECIES_GENDER>, <HAIR_EYES>, wearing <OUTFIT>, <WEAPON_OR_ELEMENT>, 3/4 side view facing LEFT, dynamic combat ready idle stance, knees slightly bent, feet planted firmly on the ground, full body from head to shoes with small margin, <STYLE_TAG>, isolated on pure solid flat #FFFFFF white background, no shadow, no floor
```

**Видео-анимация (MiniMax H3 Turbo 8-step, `minimax_h3_fl2v_turbo_8step_v1.0_comfyui_bf16.safetensors`, `steps=8`, `cfg=1.0`):**
```text
Smooth looping anime JRPG battle idle animation, character stays in place with feet planted on the ground, gentle rhythmic breathing, subtle hip sway, hair and clothes softly swaying, arms bobbing in combat stance, facing left, pure solid white background, static camera, no camera movement
```

**Постобработка:** извлечь 8 равномерных кадров → удалить фон (прозрачный RGBA) → нормализовать в `448×448` → записать `sprite_<SLUG>_battle_idle_00..07.png` и замерить `foot_y` (нижний непрозрачный пиксель для привязки к 3D-полу `Y = 0`).

---

## 5. Боевая Attack-анимация (8 кадров, `448×448` RGBA, 3-Keyframe пайплайн)

**Схема:** `Keyframe 0 (stance)` → `Keyframe 11 (peak strike, MiniMaxH3AddGuide frame_idx=11)` → `Keyframe 23 (return to stance)`.

**Keyframe 11 — пик удара (`Qwen Image 2.1`, `768×768`):**
```text
Anime JRPG battle attack sprite of <SPECIES_GENDER>, <HAIR_EYES>, wearing <OUTFIT>, 3/4 side view facing LEFT, dynamic forward lunge strike pose, swinging <WEAPON_OR_ELEMENT> forward to the left with motion energy, hair and skirt flowing back from momentum, full body from head to shoes, <STYLE_TAG>, isolated on pure solid flat #FFFFFF white background, no shadow, no floor
```

**Видео-анимация (MiniMax H3 Turbo 8-step + `MiniMaxH3AddGuide` на `frame_idx=11`):**
```text
Crisp anime JRPG melee/magic attack animation facing left: starts from combat stance, quick wind-up, explosive forward strike with weapon/magic to the left at midpoint, then smoothly recovers back to combat stance, pure solid white background, static camera, consistent face and outfit
```

**Выходные файлы:** `sprite_<SLUG>_battle_attack_00..07.png` (`448×448` RGBA).

---

## 6. Подводка к суперудару (Ultimate Cut-In Art)

**Назначение:** полноэкранный динамичный баннер перед ударом `ULTIMATE` в стиле *KonoSuba: Fantastic Days*.  
**Размер:** `1024×576` (16:9) или `768×768` (прозрачный поверх анимированного баннера стихии).

**Prompt:**
```text
Dramatic anime JRPG ultimate skill cut-in illustration of <SPECIES_GENDER>, <HAIR_EYES>, wearing <OUTFIT>, dynamic diagonal action close-up from waist up, fierce determined expression, unleashing <WEAPON_OR_ELEMENT>, glowing elemental aura and anime speed lines, dramatic rim lighting, <STYLE_TAG>, high contrast, vibrant colors
```

**Выходной файл:** `assets/cutins/cutin_<SLUG>.png`.

---

## 7. Быстрый чек-лист при добавлении нового персонажа в проект

1. Заполнить `<CHARACTER_DNA>` (6 строк) и сгенерировать `fullbody` + `portrait`.
2. Сгенерировать 7 эмоций (`expr_<SLUG>_*.png`) через img2img от портрета.
3. Сгенерировать `Idle` (8 кадров) и `Attack` (8 кадров) по 3-Keyframe пайплайну; пакетно разделить по моделям (сначала все `Qwen`, затем `PonyXL` только для героинь-людей, затем `MiniMax H3 Turbo` с `/free` после каждого видео).
4. Сгенерировать `cutin_<SLUG>.png` для суперудара.
5. Замерить `foot_y` по альфа-каналу `idle_00.png` и прописать персонажа в `ALL_HEROINES` (Godot) / `AssetCatalog` (Android).
