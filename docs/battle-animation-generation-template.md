# Шаблон генерации боевых анимаций персонажей (вид сбоку ¾ · ComfyUI)

Этот документ фиксирует проверенный двухэтапный пайплайн для создания покадровых боевых анимаций (**Idle** и **Attack**, 8 кадров `448×448` RGBA с прозрачным фоном, ракурс **профиль ¾ лицом влево**) для новых персонажей на локальном сервере ComfyUI (`http://192.168.0.176:8188/`, RTX 3060 12 GB).

---

## 0. Контракт ассетов и правила перед запуском

- **Файлы в проекте:**
  - `app/src/main/assets/sprite_<slug>_battle_idle_00.png` … `sprite_<slug>_battle_idle_07.png` (8 кадров, ~7.5 FPS)
  - `app/src/main/assets/sprite_<slug>_battle_attack_00.png` … `sprite_<slug>_battle_attack_07.png` (8 кадров, `0.62s` на атаку/скилл)
- **Размер и формат:** `448×448` PNG (32-bit RGBA, прозрачный фон, ~65–80 КБ на кадр).
- **Ориентация:** все боевые спрайты героинь рисуются **лицом влево** (в сторону врагов). В `PartyBattleCanvas.kt` горизонтальное отражение отключено — `PartyBattleCanvas` автоматически подхватывает `sprite_<slug>_battle_{idle,attack}_XX.png`.
- **Проверка ComfyUI:** перед сборкой workflow всегда запрашивать `GET /object_info`, чтобы убедиться в наличии нод и моделей.
- **Выбор цвета хромакея:**
  - Если у персонажа **нет зелёных** волос, глаз или одежды → использовать плоский ярко-зелёный `#00FF00`.
  - Если у персонажа **есть зелёные** элементы → заменить фон на чистый синий `#0000FF` или мадженту `#FF00FF` и поменять целевой канал в скрипте вырезания.
- **Управление VRAM (RTX 3060 12 GB):**
  - При переключении между `Qwen Image 2.1` (`qwen3vl_8b`) и `MiniMax H3` (`qwen3vl_32b`) обязательно отправлять:
    ```http
    POST /free
    {"unload_models": true, "free_memory": true}
    ```
  - Опрос `/history/<prompt_id>` оборачивать в `try/catch` с таймаутом не меньше `45s` (на этапе VAE-декода 22 кадров ComfyUI может кратковременно не отвечать).

---

## 1. Подготовка базового референса на хромакее (`896×896`)

Исходный прозрачный спрайт `app/src/main/assets/sprite_<slug>_idle.png` (`640×640`) помещается на сплошной фон `#00FF00` размером `896×896` (RGB 24-bit):
- **Высокие гуманоидные героини:** `drawSize = 710..740`, `bottomPad = 56..76px`, центрирование по X.
- **Широкие/круглые маскоты (тип Колобка):** `drawSize = 680..720`, `bottomPad = 64..88px`, центрирование по X.
- Загрузить на ComfyUI через `POST /upload/image` как `ref_<slug>_greenscreen_896.png`.

---

## 2. Этап 1 — Генерация референсной позы в профиль ¾ (`Qwen Image 2.1`)

### Ноды и параметры ComfyUI
- `UNETLoader`: `qwen_image_2.1_int8_convrot.safetensors`, `weight_dtype = "default"`
- `CLIPLoader`: `qwen3vl_8b_int8_convrot.safetensors`, `type = "qwen_image"`, `device = "default"`
- `VAELoader`: `qwen_image_2.1_vae_bf16.safetensors`
- `ModelSamplingAuraFlow`: `shift = 3.1`
- `CFGNorm`: `strength = 1.0`
- `LoadImage`: `ref_<slug>_greenscreen_896.png`
- `TextEncodeQwenImage21`:
  - `resolution = 896`
  - `"images.image_1" = LoadImage`
- `EmptySD3LatentImage`: `width = 896, height = 896, batch_size = 1`
- `KSampler`: `steps = 28`, `cfg = 4.0`, `sampler_name = "euler"`, `scheduler = "simple"`, `denoise = 1.0`
- `VAEDecode` → `SaveImage` (`side_ref_<slug>`)

### Шаблон промпта (Этап 1 — референс ¾ влево)
```text
Turn the exact {{CHARACTER_TYPE}} from image 1 into a full-body 3/4 side-profile battle stance facing to the LEFT (her body, head, and gaze angled 60 degrees to the left toward the left edge of the frame, ready for a side-view 2D RPG battle like KonoSuba Fantastic Days). Preserve 100% of her exact character design, proportions, and 2D cel-shaded anime art style from image 1: {{HAIR_AND_ACCESSORIES}}, {{EYES_AND_EXPRESSION}}, {{OUTFIT_AND_SHOES}}{{EXTRA_APPENDAGES}}. Pose: {{STANCE_VIBE}} compact 3/4 left-facing ready stance with left foot slightly ahead of right foot, knees gently relaxed, hands poised slightly bent near waist height. Full body from top of head to bottom of shoes centered inside the frame with generous empty margin on all sides. Solid flat uniform bright chroma-key green background #00FF00, no floor shadow, no props, no particles.
```

### Negative Prompt (Этап 1)
```text
facing right, straight front view, back view, cropped feet, cropped head, cropped wings, cropped tail, extra limbs, distorted eyes, blurry face, background scenery, floor shadow, magic particles, 3D render
```

### Обязательная проверка перед Этапом 2
Визуально проверить `side_ref_<slug>.png` (рендер занимает ~80s):
1. Персонаж смотрит **ровно влево под углом ~60° (¾)**.
2. Стойка **компактная** (ноги не растянуты в широкий бег), есть запас пустого зелёного поля сверху, снизу и по бокам для движений рук, крыльев, хвоста и шага вперёд.
3. Лицо, глаза, костюм и все детали 100% соответствуют `sprite_<slug>_idle.png`, на полу нет тени.
4. Если поза неудачная — перегенерировать с другим `seed` до запуска видео.

---

## 3. Этап 2 — Генерация видео Idle и Attack (`MiniMax H3 FL2V + MiniMaxH3AddGuide + Turbo 8-step`)

> **Важно (стабильность VRAM на RTX 3060 12 GB):** при переключении с `Qwen Image 2.1 + PonyXL` на тяжёлый `MiniMax H3` (`qwen3vl_32b`) лучше батчить работу по моделям (сначала сгенерировать все референсы и пиковые кадры, затем перезапустить ComfyUI на чистой памяти и одним проходом отрендерить все видео). После каждого видео вызывать `POST /free` (`{"unload_models": false, "free_memory": true}`).

### Пиковый средний кадр для Attack (3-кадровый контроль середины движения)
Чтобы в середине атаки не было смаза и «каши» в руках/лице, перед запуском видео создаётся **пиковый кадр середины (`frame_idx = 11`)**:
1. **`Qwen Image 2.1`** (`TextEncodeQwenImage21` по `side_ref_<slug>.png`, `steps = 28`, `cfg = 4.0`) рисует персонажа в пике выпада влево (руки строго ниже подбородка, чёткий профиль ¾, фон `#00FF00`, без частиц и теней).
2. **`animergePonyXL_v60.safetensors`** (`img2img`, `denoise = 0.28`, `steps = 22`, `cfg = 5.5`, `euler_ancestral`, `CLIPSetLastLayer = -2`) полирует аниме-лайн, глаза и кисти (для не-аниме маскотов с уникальной текстурой, как Колобок, шаг PonyXL пропускается и берётся чистый кадр Qwen).

### Ноды и параметры ComfyUI (Turbo 8-step — ~3 мин на видео вместо 8 мин)
- `UNETLoader`: `minimax_h3_fl2va_pruned_int8_convrot.safetensors`, `weight_dtype = "default"`
- `LoraLoaderModelOnly`: `minimax_h3_fl2v_turbo_8step_v1.0_comfyui_bf16.safetensors`, `strength_model = 1.0`
- `CLIPLoader`: `qwen3vl_32b_minimax_h3_nvfp4_awq.safetensors`, `type = "minimax"`, `device = "default"`
- `VAELoader`: `minimax_h3_video_vae_int8_convrot.safetensors`
- `MiniMaxH3SigmaShift`: `shift_video = 12.0`, `shift_audio = 3.0`
- `LoadImage`: `side_ref_<slug>.png` (`first_frame` и `last_frame`)
- `MiniMaxH3ImageToVideo`: `width = 896`, `height = 896`, `length = 22`, `first_frame = ref`, `last_frame = ref`
- **Для Attack — добавить `MiniMaxH3AddGuide`:** `positive = MiniMaxH3ImageToVideo`, `latent = MiniMaxH3ImageToVideo`, `frame_idx = 11`, `vae = VAELoader`, `image = side_mid_<slug>_pony.png` (жёстко фиксирует пик движения в середине!)
- `ConditioningZeroOut` (negative conditioning)
- `KSampler` (с Turbo LoRA): `steps = 8`, `cfg = 1.0`, `sampler_name = "euler"`, `scheduler = "simple"`, `denoise = 1.0`
- `LTXVSeparateAVLatent` → `VAEDecode` → `SaveImage`

### Шаблон промпта Idle (вид сбоку ¾ + широкая амплитуда бёдер)
```text
2D anime side-view mobile RPG Live2D battle idle loop animation on solid flat bright green screen #00FF00, static locked camera, no zoom, crystal-clear sharp 3/4 profile anime face and {{EYE_COLOR}} eyes staying angled cleanly to the LEFT at all times, zero facial distortion. Standing in her poised 3/4 left-facing stance, the {{CHARACTER_ROLE}} performs a {{IDLE_MOOD}} rhythmic battle idle with generous wide hip sway and springy knee bounce: she shifts her weight and rocks her hips smoothly back and forth from front foot to back foot, breathing gently as {{HANDS_AND_ARMS_IDLE}}, {{HAIR_SKIRT_AND_EXTRAS_IDLE}}, {{EXPRESSION}}, seamless loop returning to starting pose. Crisp 2D cel-shaded anime art, uniform #00FF00 background, no extra particles.
```

### Шаблон промпта Attack (вид сбоку ¾ · защита лица от перекрытия)
> **Критичное правило:** руки должны двигаться **строго ниже уровня плеч и подбородка** (`arms stay strictly below shoulder and chin level`), а шаг вперёд оставаться компактным в центре кадра — иначе поднятая рука перекроет лицо или стопа уедет за левый край кадра (в бою дополнительный выпад вперёд уже делает `PartyBattleCanvas` через `lungeX`).

```text
2D anime side-view mobile RPG Live2D battle attack animation on solid flat bright green screen #00FF00, static locked camera, no zoom, crystal-clear sharp 3/4 profile anime face, mouth, chin, and {{EYE_COLOR}} eyes staying 100% unobstructed and angled cleanly to the LEFT at all times, zero facial distortion, arms stay strictly below shoulder and chin level. Starting from her poised 3/4 left-facing stance near center, the {{CHARACTER_ROLE}} performs a crisp compact {{ATTACK_STYLE}} attack toward the LEFT: she bends her knees slightly drawing her hands back near her waist, steps slightly forward to the LEFT staying centered inside the frame, and {{ATTACK_PEAK_MOTION}} forward to the LEFT at chest height below her chin, {{HAIR_SKIRT_AND_EXTRAS_ATTACK}}, {{ATTACK_EXPRESSION}}, then smoothly returns to her poised 3/4 left-facing standing pose. Crisp 2D cel-shaded anime art, uniform #00FF00 background, no extra particles.
```

---

## 4. Этап 3 — Отбор кадров, хромакей и экспорт (`896×896 → 448×448 RGBA`)

1. **Диагностика всех 22 кадров:** собрать контакт-лист всех 22 кадров (тело целиком + кроп лица крупным планом).
2. **Ручной отбор 8 лучших кадров:**
   - **Idle:** обычно равномерный шаг `00, 03, 06, 09, 12, 15, 18, 20` (если на каком-то кадре полуморгание или смаз — сдвинуть на соседний чёткий кадр, например `08` вместо `06`).
   - **Attack:** выбрать 8 самых чётких и выразительных кадров полной дуги: `стойка (00) → замах → 3–4 кадра пика/удержания удара → 2 кадра возврата` (отбросив смазанные переходные кадры быстрого разгона).
3. **Нативный хромакей ДО даунскейла (обязательно на `896×896`):**
   - `excess = G - max(R, B)`:
     - `excess >= 50 && G >= 90` → полностью прозрачный (`A = 0`).
     - `excess > 12 && G >= 65` → мягкий край `A = clamp((50 - excess) / 38 * 255)` + подавление зелёного рефлекса `G = min(G, max(R, B))`.
     - Иначе `A = 255`, при `excess > 5` слегка приглушить `G = min(G, max(R, B) + 5)`.
   - **BFS-фильтр связных компонент:** оставить только компоненты размером `>= 2%` от крупнейшей (удаляет случайные зелёно-белые точки в фоне).
   - Если при шаге вперёд стопа опустилась заметно ниже базового кадра `00`, компенсировать сдвигом `shiftY` на `896×896` до даунскейла.
4. **Кратный даунскейл `2:1`:** сжать очищенный `896×896` RGBA в `448×448` (`HighQualityBicubic` + `WrapMode.TileFlipXY`), чтобы избежать мыла и зелёного ореола.
5. **Финальная проверка:** просмотреть 8-кадровый лист и крупный план всех 8 лиц на тёмной шахматке — убедиться в отсутствии зелёного контура и деформации глаз.

---

## 5. Этап 4 — Интеграция и проверка

1. Сохранить 16 PNG в `app/src/main/assets/`:
   - `sprite_<slug>_battle_idle_00.png` … `07.png`
   - `sprite_<slug>_battle_attack_00.png` … `07.png`
2. Тест `AssetCatalogTest.kt` (`everyPartyHeroineHasEightBattleIdleFrames` и `everyPartyHeroineHasEightBattleAttackFrames`) автоматически проверит наличие всех 16 файлов для каждой героини из `PartyBattleCatalog.heroSpecs`.
3. Запушить изменения в `main` и дождаться зелёного прохождения workflow `Android APK` (нативные тесты + art-тесты + lint + unit-тесты + сборка APK).

---

## 6. Примеры заполнения плейсхолдеров (текущий ростер)

| Персонаж | `slug` | Характер Idle (широкие бёдра + фишка) | Характер Attack (ниже подбородка, влево) |
|---|---|---|---|
| **Рин** | `rin` | Пружинистая стойка, покачивание бёдер и сжатых кулаков, волна каре и плиссированной юбки | Шаг влево и каст двумя открытыми ладонями вперёд на уровне груди |
| **Аой** | `aoi` | Текучее покачивание бёдрами как вода, плавные кисти у талии, струящиеся голубые волосы | Грациозный взмах руками и каст водяной волны двумя ладонями влево |
| **Хина** | `hina` | Бодрый пружинистый баунс бёдрами и коленями, широкий разлёт персиковых хвостиков | Быстрый выпад из атлетичного приседа и резкий ветряной удар руками влево |
| **Юки** | `yuki` | Плавное покачивание бёдер в кимоно, парящие широкие рукава с сакурой | Раскрытие широких рукавов и мягкий каст благословения двумя ладонями влево |
| **Аканэ** | `akane` | Игривое покачивание бёдер, подёргивание лисьих ушек, широкий взмах пушистого хвоста | Ловкий лисий выпад влево со взмахом когтей и динамичным рывком хвоста |
| **Юникорн** | `unicorn` | Мечтательное покачивание бёдер с мягким книксеном, раскрытые ладони и лавандовые локоны | Мягкий книксен-замах и лучистый каст двумя ладонями влево |
| **Веспер** | `vesper` | Медленное царственное покачивание бёдер, плавные взмахи тёмных крыльев летучей мыши | Широкий взмах крыльев, разлёт готического платья и жест тёмного проклятия влево |
| **Колобок** | `kolobok` | Боксёрская стойка ¾: перевалочка с ножки на ножку, упругий баунс и подпрыгивающие кулачки | Приплющивание-заряд и весёлый прыжок-таран влево с двойным ударом кулачками |
