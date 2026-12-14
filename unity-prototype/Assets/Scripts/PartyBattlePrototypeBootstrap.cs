using System;
using System.Collections.Generic;
using UnityEngine;
using UnityEngine.EventSystems;
using UnityEngine.UI;

public class PartyBattlePrototypeBootstrap : MonoBehaviour
{
    private class HeroUnit
    {
        public string Slug;
        public string DisplayName;
        public Color ElementColor;
        public Sprite[] IdleFrames;
        public Sprite[] AttackFrames;
        public GameObject Root;
        public SpriteRenderer Renderer;
        public Vector3 BasePos;
        public float Hp = 200f;
        public float MaxHp = 200f;
        public float Atb = 0.4f;
        public float Super = 35f;
        public float AttackTimer = 0f;
        public const float AttackDuration = 0.64f;
    }

    private class EnemyUnit
    {
        public string Name;
        public Sprite[] Frames;
        public GameObject Root;
        public SpriteRenderer Renderer;
        public Vector3 BasePos;
        public float Hp = 420f;
        public float MaxHp = 420f;
        public float HitFlash = 0f;
        public int SlotIndex;
    }

    private class FloatingTextItem
    {
        public RectTransform Rect;
        public Text Label;
        public float Age;
        public float Lifetime;
    }

    private static readonly (string slug, string name, Color color)[] AllHeroines =
    {
        ("rin",     "Rin",     new Color(1.00f, 0.42f, 0.32f)),
        ("akane",   "Akane",   new Color(1.00f, 0.56f, 0.22f)),
        ("vesper",  "Vesper",  new Color(0.68f, 0.34f, 0.96f)),
        ("aoi",     "Aoi",     new Color(0.32f, 0.72f, 1.00f)),
        ("hina",    "Hina",    new Color(0.45f, 0.90f, 0.58f)),
        ("yuki",    "Yuki",    new Color(0.76f, 0.58f, 1.00f)),
        ("unicorn", "Unicorn", new Color(1.00f, 0.88f, 0.44f)),
        ("kolobok", "Kolobok", new Color(0.95f, 0.72f, 0.26f)),
    };

    private static readonly string[] StageBgs =
    {
        "Backgrounds/party_bg_ruins",
        "Backgrounds/party_bg_forest",
        "Backgrounds/party_bg_dragon",
    };

    private static readonly string[] StageNames = { "Ruins", "Forest", "Dragon Lair" };

    private readonly List<HeroUnit> _heroes = new List<HeroUnit>();
    private readonly List<EnemyUnit> _enemies = new List<EnemyUnit>();
    private readonly List<FloatingTextItem> _floatTexts = new List<FloatingTextItem>();

    private Camera _cam;
    private SpriteRenderer _bgRenderer;
    private SpriteRenderer _targetRing;
    private SpriteRenderer _activeHeroRing;
    private ParticleSystem _hitParticles;
    private ParticleSystem _ambientParticles;

    private Canvas _canvas;
    private Font _font;
    private Text _headerText;
    private Text _heroStatusText;
    private Button _btnAttack;
    private Button _btnSkill;
    private Button _btnUlt;
    private Text _autoBtnText;

    private int _stageIdx = 0;
    private int _squadOffset = 0;
    private int _targetEnemyIdx = 1;
    private int _activeHeroIdx = 0;
    private bool _autoBattle = false;
    private float _shakeTimer = 0f;
    private float _zoomTimer = 0f;
    private float _elapsed = 0f;
    private int _wave = 1;

    [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.AfterSceneLoad)]
    private static void Init()
    {
        var go = new GameObject("PartyBattlePrototype");
        go.AddComponent<PartyBattlePrototypeBootstrap>();
    }

    private void Start()
    {
        Application.targetFrameRate = 60;
        _cam = Camera.main;
        if (_cam == null)
        {
            var camGo = new GameObject("Main Camera");
            _cam = camGo.AddComponent<Camera>();
            _cam.orthographic = true;
            _cam.orthographicSize = 5f;
            camGo.transform.position = new Vector3(0f, 0f, -10f);
        }
        _cam.orthographic = true;
        _cam.orthographicSize = 5.0f;
        _cam.backgroundColor = new Color(0.06f, 0.05f, 0.11f);

        _font = Resources.GetBuiltinResource<Font>("LegacyRuntime.ttf");
        if (_font == null) _font = Resources.GetBuiltinResource<Font>("Arial.ttf");

        EnsureEventSystem();
        BuildBackground();
        BuildParticles();
        BuildRings();
        BuildUi();
        SpawnSquad();
        SpawnEnemies();
    }

    private void EnsureEventSystem()
    {
        if (FindObjectOfType<EventSystem>() == null)
        {
            var es = new GameObject("EventSystem");
            es.AddComponent<EventSystem>();
            es.AddComponent<StandaloneInputModule>();
        }
    }

    private static Sprite LoadSpriteFromTex(string resourcePath)
    {
        var tex = Resources.Load<Texture2D>(resourcePath);
        if (tex == null) return null;
        tex.filterMode = FilterMode.Bilinear;
        return Sprite.Create(tex, new Rect(0, 0, tex.width, tex.height), new Vector2(0.5f, 0.08f), 100f);
    }

    private static Sprite CreateCircleSprite(Color col, bool ringOnly)
    {
        int sz = 128;
        var tex = new Texture2D(sz, sz, TextureFormat.RGBA32, false);
        float c = (sz - 1) * 0.5f;
        for (int y = 0; y < sz; y++)
        {
            for (int x = 0; x < sz; x++)
            {
                float dx = (x - c) / c;
                float dy = (y - c) / c;
                float r = Mathf.Sqrt(dx * dx + dy * dy);
                float a = 0f;
                if (ringOnly)
                {
                    if (r <= 1f && r >= 0.78f) a = 1f - Mathf.Abs(r - 0.89f) / 0.11f;
                }
                else
                {
                    if (r <= 1f) a = Mathf.Clamp01(1f - r * r);
                }
                tex.SetPixel(x, y, new Color(col.r, col.g, col.b, col.a * a));
            }
        }
        tex.Apply();
        return Sprite.Create(tex, new Rect(0, 0, sz, sz), new Vector2(0.5f, 0.5f), 100f);
    }

    private void BuildBackground()
    {
        var bgGo = new GameObject("BattleBackground");
        _bgRenderer = bgGo.AddComponent<SpriteRenderer>();
        _bgRenderer.sortingOrder = -50;
        ApplyStageBackground();
    }

    private void ApplyStageBackground()
    {
        var tex = Resources.Load<Texture2D>(StageBgs[_stageIdx]);
        if (tex != null)
        {
            _bgRenderer.sprite = Sprite.Create(tex, new Rect(0, 0, tex.width, tex.height), new Vector2(0.5f, 0.5f), 100f);
            float worldH = 11.2f;
            float worldW = worldH * ((float)Screen.width / Mathf.Max(1, Screen.height));
            float sx = Mathf.Max(worldW / (tex.width / 100f), worldH / (tex.height / 100f)) * 1.08f;
            _bgRenderer.transform.localScale = new Vector3(sx, sx, 1f);
            _bgRenderer.transform.position = new Vector3(0f, 0.25f, 5f);
        }
    }

    private void BuildParticles()
    {
        // Ambient floating fireflies/sparks
        var ambGo = new GameObject("AmbientParticles");
        _ambientParticles = ambGo.AddComponent<ParticleSystem>();
        var main = _ambientParticles.main;
        main.startLifetime = 4.5f;
        main.startSpeed = 0.35f;
        main.startSize = 0.12f;
        main.startColor = new Color(1f, 0.92f, 0.65f, 0.55f);
        main.maxParticles = 40;
        var shape = _ambientParticles.shape;
        shape.shapeType = ParticleSystemShapeType.Box;
        shape.scale = new Vector3(16f, 8f, 1f);
        var rend = ambGo.GetComponent<ParticleSystemRenderer>();
        rend.material = new Material(Shader.Find("Sprites/Default"));
        rend.sortingOrder = -5;

        // Hit burst particle system
        var hitGo = new GameObject("HitBurstParticles");
        _hitParticles = hitGo.AddComponent<ParticleSystem>();
        var hMain = _hitParticles.main;
        hMain.playOnAwake = false;
        hMain.loop = false;
        hMain.duration = 0.4f;
        hMain.startLifetime = 0.45f;
        hMain.startSpeed = new ParticleSystem.MinMaxCurve(2.2f, 6.5f);
        hMain.startSize = new ParticleSystem.MinMaxCurve(0.14f, 0.34f);
        hMain.gravityModifier = 0.4f;
        var hEm = _hitParticles.emission;
        hEm.enabled = false;
        var hShape = _hitParticles.shape;
        hShape.shapeType = ParticleSystemShapeType.Sphere;
        hShape.radius = 0.35f;
        var hRend = hitGo.GetComponent<ParticleSystemRenderer>();
        hRend.material = new Material(Shader.Find("Sprites/Default"));
        hRend.sortingOrder = 40;
    }

    private void BuildRings()
    {
        var tGo = new GameObject("TargetRing");
        _targetRing = tGo.AddComponent<SpriteRenderer>();
        _targetRing.sprite = CreateCircleSprite(new Color(1f, 0.28f, 0.28f, 0.92f), true);
        _targetRing.transform.localScale = new Vector3(2.1f, 0.65f, 1f);
        _targetRing.sortingOrder = -2;

        var hGo = new GameObject("ActiveHeroRing");
        _activeHeroRing = hGo.AddComponent<SpriteRenderer>();
        _activeHeroRing.sprite = CreateCircleSprite(new Color(1f, 0.85f, 0.25f, 0.95f), true);
        _activeHeroRing.transform.localScale = new Vector3(2.2f, 0.65f, 1f);
        _activeHeroRing.sortingOrder = -2;
    }

    private void SpawnSquad()
    {
        foreach (var h in _heroes) if (h.Root != null) Destroy(h.Root);
        _heroes.Clear();

        Vector3[] slots =
        {
            new Vector3(2.55f, -1.15f, 0f),
            new Vector3(4.35f, -2.10f, 0f),
            new Vector3(5.85f, -1.35f, 0f),
        };

        var shadowSprite = CreateCircleSprite(new Color(0f, 0f, 0f, 0.42f), false);

        for (int i = 0; i < 3; i++)
        {
            var spec = AllHeroines[(_squadOffset + i) % AllHeroines.Length];
            var unit = new HeroUnit
            {
                Slug = spec.slug,
                DisplayName = spec.name,
                ElementColor = spec.color,
                BasePos = slots[i],
                IdleFrames = new Sprite[8],
                AttackFrames = new Sprite[8],
                Atb = 0.35f + i * 0.22f,
            };

            for (int f = 0; f < 8; f++)
            {
                unit.IdleFrames[f] = LoadSpriteFromTex($"Sprites/sprite_{spec.slug}_battle_idle_{f:D2}");
                unit.AttackFrames[f] = LoadSpriteFromTex($"Sprites/sprite_{spec.slug}_battle_attack_{f:D2}");
            }

            unit.Root = new GameObject("Hero_" + spec.slug);
            unit.Root.transform.position = slots[i];

            var shGo = new GameObject("Shadow");
            shGo.transform.SetParent(unit.Root.transform, false);
            shGo.transform.localPosition = new Vector3(0f, 0.05f, 0f);
            shGo.transform.localScale = new Vector3(1.8f, 0.52f, 1f);
            var shSr = shGo.AddComponent<SpriteRenderer>();
            shSr.sprite = shadowSprite;
            shSr.sortingOrder = -4;

            unit.Renderer = unit.Root.AddComponent<SpriteRenderer>();
            unit.Renderer.sprite = unit.IdleFrames[0];
            unit.Renderer.sortingOrder = 10 + i * 2;
            float scale = 0.92f + (i == 1 ? 0.08f : 0f);
            unit.Root.transform.localScale = new Vector3(scale, scale, 1f);

            _heroes.Add(unit);
        }
        _activeHeroIdx = 0;
    }

    private void SpawnEnemies()
    {
        foreach (var e in _enemies) if (e.Root != null) Destroy(e.Root);
        _enemies.Clear();

        var shadowSprite = CreateCircleSprite(new Color(0f, 0f, 0f, 0.42f), false);
        (string name, string baseFile, Vector3 pos, float scale, float hp)[] defs =
        {
            ("Slime", "monster_slime", new Vector3(-5.2f, -1.2f, 0f), 0.72f, 360f),
            ("Golem", "monster_golem", new Vector3(-3.2f, -2.0f, 0f), 0.92f, 540f),
            ("Bat",   "monster_bat",   new Vector3(-4.4f, -0.2f, 0f), 0.68f, 320f),
        };

        for (int i = 0; i < defs.Length; i++)
        {
            var d = defs[i];
            var frames = new List<Sprite>();
            var f0 = LoadSpriteFromTex("Sprites/" + d.baseFile);
            if (f0 != null) frames.Add(f0);
            for (int k = 1; k <= 3; k++)
            {
                var fk = LoadSpriteFromTex($"Sprites/{d.baseFile}_{k:D2}");
                if (fk != null) frames.Add(fk);
            }
            if (frames.Count == 0) frames.Add(CreateCircleSprite(new Color(0.85f, 0.3f, 0.4f, 1f), false));

            var enemy = new EnemyUnit
            {
                Name = d.name,
                Frames = frames.ToArray(),
                BasePos = d.pos,
                Hp = d.hp,
                MaxHp = d.hp,
                SlotIndex = i,
            };
            enemy.Root = new GameObject("Enemy_" + d.name);
            enemy.Root.transform.position = d.pos;
            enemy.Root.transform.localScale = new Vector3(-d.scale, d.scale, 1f); // face right

            var shGo = new GameObject("Shadow");
            shGo.transform.SetParent(enemy.Root.transform, false);
            shGo.transform.localPosition = new Vector3(0f, 0.05f, 0f);
            shGo.transform.localScale = new Vector3(1.8f, 0.5f, 1f);
            var shSr = shGo.AddComponent<SpriteRenderer>();
            shSr.sprite = shadowSprite;
            shSr.sortingOrder = -4;

            enemy.Renderer = enemy.Root.AddComponent<SpriteRenderer>();
            enemy.Renderer.sprite = enemy.Frames[0];
            enemy.Renderer.sortingOrder = 10 + i * 2;
            _enemies.Add(enemy);
        }
        _targetEnemyIdx = 1;
    }

    private void BuildUi()
    {
        var canvasGo = new GameObject("BattleCanvas");
        _canvas = canvasGo.AddComponent<Canvas>();
        _canvas.renderMode = RenderMode.ScreenSpaceOverlay;
        var scaler = canvasGo.AddComponent<CanvasScaler>();
        scaler.uiScaleMode = CanvasScaler.ScaleMode.ScaleWithScreenSize;
        scaler.referenceResolution = new Vector2(1920, 1080);
        scaler.matchWidthOrHeight = 0.5f;
        canvasGo.AddComponent<GraphicRaycaster>();

        // Top HUD bar
        var topPanel = CreatePanel(canvasGo.transform, "TopBar", new Vector2(0, 1), new Vector2(1, 1), new Vector2(0, -108), new Vector2(0, 0), new Color(0.07f, 0.06f, 0.14f, 0.78f));
        _headerText = CreateLabel(topPanel.transform, "HeaderText", "Vaiwu Unity 2.5D Prototype  |  Wave 1  |  Ruins", 34, TextAnchor.MiddleLeft, Color.white);
        SetRect(_headerText.rectTransform, new Vector2(0, 0), new Vector2(0.52f, 1), new Vector2(36, 0), new Vector2(0, 0));

        CreateButton(topPanel.transform, "StageBtn", "Stage", new Vector2(0.55f, 0.15f), new Vector2(0.68f, 0.85f), new Color(0.24f, 0.32f, 0.55f), () =>
        {
            _stageIdx = (_stageIdx + 1) % StageBgs.Length;
            ApplyStageBackground();
            UpdateHudText();
        });

        CreateButton(topPanel.transform, "SquadBtn", "Next Squad", new Vector2(0.70f, 0.15f), new Vector2(0.84f, 0.85f), new Color(0.42f, 0.25f, 0.58f), () =>
        {
            _squadOffset = (_squadOffset + 3) % AllHeroines.Length;
            SpawnSquad();
            UpdateHudText();
        });

        var autoBtn = CreateButton(topPanel.transform, "AutoBtn", "Auto: OFF", new Vector2(0.86f, 0.15f), new Vector2(0.98f, 0.85f), new Color(0.20f, 0.45f, 0.34f), () =>
        {
            _autoBattle = !_autoBattle;
            _autoBtnText.text = _autoBattle ? "Auto: ON" : "Auto: OFF";
        });
        _autoBtnText = autoBtn.GetComponentInChildren<Text>();

        // Bottom command dock
        var botPanel = CreatePanel(canvasGo.transform, "BottomDock", new Vector2(0, 0), new Vector2(1, 0), new Vector2(0, 0), new Vector2(0, 170), new Color(0.06f, 0.05f, 0.13f, 0.84f));
        _heroStatusText = CreateLabel(botPanel.transform, "HeroStatus", "", 28, TextAnchor.MiddleLeft, new Color(0.95f, 0.93f, 1f));
        SetRect(_heroStatusText.rectTransform, new Vector2(0, 0), new Vector2(0.48f, 1), new Vector2(36, 12), new Vector2(-12, -12));

        _btnAttack = CreateButton(botPanel.transform, "AttackBtn", "ATTACK", new Vector2(0.50f, 0.16f), new Vector2(0.65f, 0.84f), new Color(0.22f, 0.46f, 0.78f), () => TriggerHeroAction(0));
        _btnSkill = CreateButton(botPanel.transform, "SkillBtn", "SKILL", new Vector2(0.67f, 0.16f), new Vector2(0.82f, 0.84f), new Color(0.78f, 0.36f, 0.22f), () => TriggerHeroAction(1));
        _btnUlt = CreateButton(botPanel.transform, "UltBtn", "ULTIMATE", new Vector2(0.84f, 0.16f), new Vector2(0.98f, 0.84f), new Color(0.85f, 0.65f, 0.14f), () => TriggerHeroAction(2));
    }

    private GameObject CreatePanel(Transform parent, string name, Vector2 anchorMin, Vector2 anchorMax, Vector2 offsetMin, Vector2 offsetMax, Color color)
    {
        var go = new GameObject(name);
        go.transform.SetParent(parent, false);
        var img = go.AddComponent<Image>();
        img.color = color;
        SetRect(go.GetComponent<RectTransform>(), anchorMin, anchorMax, offsetMin, offsetMax);
        return go;
    }

    private Text CreateLabel(Transform parent, string name, string text, int fontSize, TextAnchor align, Color color)
    {
        var go = new GameObject(name);
        go.transform.SetParent(parent, false);
        var txt = go.AddComponent<Text>();
        txt.font = _font;
        txt.text = text;
        txt.fontSize = fontSize;
        txt.alignment = align;
        txt.color = color;
        return txt;
    }

    private Button CreateButton(Transform parent, string name, string label, Vector2 aMin, Vector2 aMax, Color bgColor, Action onClick)
    {
        var go = new GameObject(name);
        go.transform.SetParent(parent, false);
        var img = go.AddComponent<Image>();
        img.color = bgColor;
        SetRect(go.GetComponent<RectTransform>(), aMin, aMax, Vector2.zero, Vector2.zero);
        var btn = go.AddComponent<Button>();
        btn.onClick.AddListener(() => onClick());
        var txt = CreateLabel(go.transform, "Label", label, 30, TextAnchor.MiddleCenter, Color.white);
        SetRect(txt.rectTransform, Vector2.zero, Vector2.one, Vector2.zero, Vector2.zero);
        return btn;
    }

    private static void SetRect(RectTransform rt, Vector2 aMin, Vector2 aMax, Vector2 oMin, Vector2 oMax)
    {
        rt.anchorMin = aMin;
        rt.anchorMax = aMax;
        rt.offsetMin = oMin;
        rt.offsetMax = oMax;
    }

    private void TriggerHeroAction(int actionKind)
    {
        if (_heroes.Count == 0 || _enemies.Count == 0) return;
        var hero = _heroes[_activeHeroIdx];
        if (hero.AttackTimer > 0f) return;
        if (actionKind == 2 && hero.Super < 100f) return;

        hero.AttackTimer = HeroUnit.AttackDuration;
        hero.Atb = 0f;
        if (actionKind == 2) hero.Super = 0f;
        else hero.Super = Mathf.Min(100f, hero.Super + (actionKind == 1 ? 35f : 22f));

        var target = _enemies[Mathf.Clamp(_targetEnemyIdx, 0, _enemies.Count - 1)];
        int dmg = actionKind == 2 ? UnityEngine.Random.Range(260, 340)
            : (actionKind == 1 ? UnityEngine.Random.Range(140, 195) : UnityEngine.Random.Range(85, 125));

        if (actionKind == 2)
        {
            _zoomTimer = 0.45f;
            _shakeTimer = 0.32f;
            foreach (var e in _enemies) ApplyDamage(e, dmg, hero.ElementColor, "ULTIMATE! -" + dmg);
        }
        else
        {
            _shakeTimer = actionKind == 1 ? 0.18f : 0.08f;
            ApplyDamage(target, dmg, hero.ElementColor, (actionKind == 1 ? "SKILL -" : "-") + dmg);
        }

        _activeHeroIdx = (_activeHeroIdx + 1) % _heroes.Count;
    }

    private void ApplyDamage(EnemyUnit enemy, int dmg, Color fxColor, string labelText)
    {
        enemy.Hp -= dmg;
        enemy.HitFlash = 0.22f;

        // Burst Unity particles at enemy position
        _hitParticles.transform.position = enemy.BasePos + new Vector3(0f, 1.3f, -1f);
        var main = _hitParticles.main;
        main.startColor = fxColor;
        _hitParticles.Emit(24);

        SpawnFloatingText(enemy.BasePos + new Vector3(0f, 2.3f, 0f), labelText, fxColor);

        if (enemy.Hp <= 0f)
        {
            enemy.Hp = enemy.MaxHp;
            _wave++;
            SpawnFloatingText(enemy.BasePos + new Vector3(0f, 3.0f, 0f), "WAVE " + _wave + "!", Color.yellow);
        }
    }

    private void SpawnFloatingText(Vector3 worldPos, string msg, Color color)
    {
        var txt = CreateLabel(_canvas.transform, "DmgText", msg, 42, TextAnchor.MiddleCenter, color);
        txt.fontStyle = FontStyle.Bold;
        var screenPos = _cam.WorldToScreenPoint(worldPos);
        var rt = txt.rectTransform;
        rt.sizeDelta = new Vector2(360, 64);
        rt.position = screenPos;
        _floatTexts.Add(new FloatingTextItem { Rect = rt, Label = txt, Age = 0f, Lifetime = 0.95f });
    }

    private void Update()
    {
        float dt = Time.deltaTime;
        _elapsed += dt;

        // Tap enemy to select target
        if (Input.GetMouseButtonDown(0) && !EventSystem.current.IsPointerOverGameObject())
        {
            Vector3 wp = _cam.ScreenToWorldPoint(Input.mousePosition);
            float bestDist = 2.4f;
            for (int i = 0; i < _enemies.Count; i++)
            {
                float d = Vector2.Distance(wp, _enemies[i].BasePos + new Vector3(0f, 1.1f, 0f));
                if (d < bestDist) { bestDist = d; _targetEnemyIdx = i; }
            }
        }

        // Camera breathing + shake + ultimate zoom
        float targetOrtho = _zoomTimer > 0f ? 4.45f : 5.0f;
        if (_zoomTimer > 0f) _zoomTimer -= dt;
        _cam.orthographicSize = Mathf.Lerp(_cam.orthographicSize, targetOrtho, dt * 8f);
        Vector3 camPos = new Vector3(Mathf.Sin(_elapsed * 0.7f) * 0.08f, Mathf.Cos(_elapsed * 0.5f) * 0.05f, -10f);
        if (_shakeTimer > 0f)
        {
            _shakeTimer -= dt;
            camPos += new Vector3(UnityEngine.Random.Range(-0.18f, 0.18f), UnityEngine.Random.Range(-0.14f, 0.14f), 0f);
        }
        _cam.transform.position = camPos;

        // Animate heroines
        for (int i = 0; i < _heroes.Count; i++)
        {
            var h = _heroes[i];
            h.Atb = Mathf.Min(1f, h.Atb + dt * 0.28f);

            if (h.AttackTimer > 0f)
            {
                h.AttackTimer = Mathf.Max(0f, h.AttackTimer - dt);
                float p = 1f - (h.AttackTimer / HeroUnit.AttackDuration);
                int fIdx = Mathf.Clamp((int)(p * h.AttackFrames.Length), 0, h.AttackFrames.Length - 1);
                if (h.AttackFrames[fIdx] != null) h.Renderer.sprite = h.AttackFrames[fIdx];
                float lungeX = -Mathf.Sin(p * Mathf.PI) * 1.45f;
                h.Root.transform.position = h.BasePos + new Vector3(lungeX, 0f, 0f);
            }
            else
            {
                int fIdx = ((int)(_elapsed * 7.5f) + i * 2) % h.IdleFrames.Length;
                if (h.IdleFrames[fIdx] != null) h.Renderer.sprite = h.IdleFrames[fIdx];
                h.Root.transform.position = h.BasePos;
            }
        }

        if (_autoBattle && _heroes.Count > 0)
        {
            var active = _heroes[_activeHeroIdx];
            if (active.Atb >= 1f && active.AttackTimer <= 0f)
            {
                TriggerHeroAction(active.Super >= 100f ? 2 : (UnityEngine.Random.value > 0.55f ? 1 : 0));
            }
        }

        // Animate enemies
        for (int i = 0; i < _enemies.Count; i++)
        {
            var e = _enemies[i];
            int fIdx = ((int)(_elapsed * 5.2f) + i) % e.Frames.Length;
            e.Renderer.sprite = e.Frames[fIdx];
            float bob = Mathf.Sin(_elapsed * 3.4f + i * 1.4f) * 0.08f;
            e.Root.transform.position = e.BasePos + new Vector3(0f, bob, 0f);
            if (e.HitFlash > 0f)
            {
                e.HitFlash -= dt;
                e.Renderer.color = new Color(1f, 0.55f, 0.55f, 1f);
            }
            else
            {
                e.Renderer.color = Color.white;
            }
        }

        // Update rings
        if (_enemies.Count > 0)
        {
            var te = _enemies[Mathf.Clamp(_targetEnemyIdx, 0, _enemies.Count - 1)];
            float pulse = 1f + 0.08f * Mathf.Sin(_elapsed * 7f);
            _targetRing.transform.position = te.BasePos + new Vector3(0f, 0.06f, 0f);
            _targetRing.transform.localScale = new Vector3(2.1f * pulse, 0.62f * pulse, 1f);
        }
        if (_heroes.Count > 0)
        {
            var ah = _heroes[_activeHeroIdx];
            float pulse = 1f + 0.08f * Mathf.Sin(_elapsed * 7f);
            _activeHeroRing.transform.position = ah.Root.transform.position + new Vector3(0f, 0.06f, 0f);
            _activeHeroRing.transform.localScale = new Vector3(2.2f * pulse, 0.64f * pulse, 1f);
        }

        // Update floating damage text
        for (int i = _floatTexts.Count - 1; i >= 0; i--)
        {
            var ft = _floatTexts[i];
            ft.Age += dt;
            ft.Rect.position += new Vector3(0f, 90f * dt, 0f);
            var c = ft.Label.color;
            c.a = Mathf.Clamp01(1f - ft.Age / ft.Lifetime);
            ft.Label.color = c;
            if (ft.Age >= ft.Lifetime)
            {
                Destroy(ft.Label.gameObject);
                _floatTexts.RemoveAt(i);
            }
        }

        UpdateHudText();
    }

    private void UpdateHudText()
    {
        if (_headerText != null)
            _headerText.text = $"Vaiwu Unity 2.5D  |  Wave {_wave}  |  {StageNames[_stageIdx]}";

        if (_heroStatusText != null && _heroes.Count > 0)
        {
            var h = _heroes[_activeHeroIdx];
            _heroStatusText.text = $"Active: {h.DisplayName}   ATB {(int)(h.Atb * 100)}%   SUPER {(int)h.Super}%\nSquad: {_heroes[0].DisplayName} / {_heroes[1].DisplayName} / {_heroes[2].DisplayName}";
            if (_btnUlt != null) _btnUlt.interactable = h.Super >= 100f;
        }
    }
}
