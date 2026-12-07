package su.neit.vaiwu.survival

import su.neit.vaiwu.combat.Element

/** Playable Survival game modes shown in the pre-run lobby (extensible for future modes). */
enum class SurvivalMode(
    val targetDurationSec: Float = SurvivalCatalog.TARGET_DURATION_SEC,
    val enemyHpMultiplier: Float = 1f,
    val enemyDamageMultiplier: Float = 1f,
    val rewardMultiplier: Float = 1f,
    val forceAbyssBoss: Boolean = false,
) {
    Classic(targetDurationSec = SurvivalCatalog.TARGET_DURATION_SEC),
    Nightmare(
        targetDurationSec = SurvivalCatalog.TARGET_DURATION_SEC,
        enemyHpMultiplier = 1.35f,
        enemyDamageMultiplier = 1.25f,
        rewardMultiplier = 1.5f,
        forceAbyssBoss = true,
    ),
}

/** Obstacle archetypes with distinct collision footprints and visual proportions (e.g. tall trees). */
enum class SurvivalObstacleKind(
    val assetFile: String,
    val collisionRadius: Float,
    val visualHeightFactor: Float,
    val anchorYOffsetFactor: Float = 0f,
) {
    Boulder("cover_boulder.png", collisionRadius = 26f, visualHeightFactor = 2.2f),
    Crystal("cover_crystal.png", collisionRadius = 24f, visualHeightFactor = 2.4f),
    Pillar("cover_pillar.png", collisionRadius = 24f, visualHeightFactor = 2.8f, anchorYOffsetFactor = -0.35f),
    Stump("cover_stump.png", collisionRadius = 25f, visualHeightFactor = 2.2f),
    Brazier("survival_obs_brazier.png", collisionRadius = 24f, visualHeightFactor = 2.7f, anchorYOffsetFactor = -0.30f),
    RuinArch("survival_obs_ruin_arch.png", collisionRadius = 30f, visualHeightFactor = 3.0f, anchorYOffsetFactor = -0.35f),
    BerryBush("survival_obs_bush.png", collisionRadius = 24f, visualHeightFactor = 2.3f),
    PineTree("survival_obs_tree_pine.png", collisionRadius = 25f, visualHeightFactor = 3.9f, anchorYOffsetFactor = -0.95f),
    OakTree("survival_obs_tree_oak.png", collisionRadius = 27f, visualHeightFactor = 3.8f, anchorYOffsetFactor = -0.90f),
    SakuraTree("survival_obs_tree_sakura.png", collisionRadius = 26f, visualHeightFactor = 3.8f, anchorYOffsetFactor = -0.90f),
}

/** Selectable Survival arena biomes, each with multiple floor textures and its own obstacle pool. */
enum class SurvivalMapKind(
    val floorTiles: List<String>,
    val previewTile: String,
    val fallbackTileA: Long,
    val fallbackTileB: Long,
    val obstaclePool: List<SurvivalObstacleKind>,
    val minObstaclesPerChunk: Int,
    val maxObstaclesPerChunk: Int,
    val hasRiver: Boolean = false,
    val hasLabyrinthWalls: Boolean = false,
) {
    StoneRuins(
        floorTiles = listOf(
            "survival_floor_tile.png",
            "survival_floor_ruins_moss.png",
            "survival_floor_ruins_rune.png",
        ),
        previewTile = "survival_floor_ruins_rune.png",
        fallbackTileA = 0xFF1A1430L,
        fallbackTileB = 0xFF231B3DL,
        obstaclePool = listOf(
            SurvivalObstacleKind.Pillar,
            SurvivalObstacleKind.Boulder,
            SurvivalObstacleKind.Crystal,
            SurvivalObstacleKind.Brazier,
            SurvivalObstacleKind.RuinArch,
            SurvivalObstacleKind.PineTree,
            SurvivalObstacleKind.Brazier,
        ),
        minObstaclesPerChunk = 1,
        maxObstaclesPerChunk = 3,
    ),
    TwilightForest(
        floorTiles = listOf(
            "survival_floor_forest_grass.png",
            "survival_floor_forest_path.png",
            "survival_floor_forest_clover.png",
        ),
        previewTile = "survival_floor_forest_clover.png",
        fallbackTileA = 0xFF152424L,
        fallbackTileB = 0xFF1D302BL,
        obstaclePool = listOf(
            SurvivalObstacleKind.PineTree,
            SurvivalObstacleKind.OakTree,
            SurvivalObstacleKind.SakuraTree,
            SurvivalObstacleKind.PineTree,
            SurvivalObstacleKind.OakTree,
            SurvivalObstacleKind.Stump,
            SurvivalObstacleKind.Boulder,
            SurvivalObstacleKind.BerryBush,
        ),
        minObstaclesPerChunk = 2,
        maxObstaclesPerChunk = 4,
        hasRiver = true,
    ),
    AncientLabyrinth(
        floorTiles = listOf(
            "survival_floor_tile.png",
            "survival_floor_ruins_rune.png",
            "survival_floor_ruins_moss.png",
        ),
        previewTile = "survival_floor_tile.png",
        fallbackTileA = 0xFF19152AL,
        fallbackTileB = 0xFF231D38L,
        obstaclePool = listOf(
            SurvivalObstacleKind.Brazier,
            SurvivalObstacleKind.Crystal,
            SurvivalObstacleKind.Pillar,
            SurvivalObstacleKind.RuinArch,
        ),
        minObstaclesPerChunk = 1,
        maxObstaclesPerChunk = 2,
        hasLabyrinthWalls = true,
    ),
}

/** All enemy archetypes in Survival: the 10 shared RPG monsters plus 6 Survival-exclusive enemies. */
enum class SurvivalEnemyKind(val assetFile: String) {
    Slime("monster_slime.png"),
    Bat("monster_bat.png"),
    Shroom("monster_shroom.png"),
    Fox("monster_fox.png"),
    Ghost("monster_ghost.png"),
    Golem("monster_golem.png"),
    Salamander("monster_salamander.png"),
    Moth("monster_moth.png"),
    Mimic("monster_mimic.png"),
    Automaton("monster_automaton.png"),
    CrystalBeetle("survival_monster_beetle.png"),
    Wisp("survival_monster_wisp.png"),
    SilkSpider("survival_monster_spider.png"),
    Grimoire("survival_monster_grimoire.png"),
    PuffBomb("survival_monster_puff.png"),
    Frostling("survival_monster_frostling.png"),
    SnapPlant("survival_monster_snapplant.png"),
    AbyssDragon("survival_monster_dragon.png"),
}

/** Auto-firing weapons available during a Survival run. */
enum class SurvivalWeaponKind(val element: Element, val isMagic: Boolean) {
    EnergyPulse(Element.Light, isMagic = true),
    BladeSlash(Element.Fire, isMagic = false),
    MagicBolt(Element.Light, isMagic = true),
    OrbitalSpheres(Element.Dark, isMagic = true),
    WindDaggers(Element.Wind, isMagic = false),
    LightningStrike(Element.Light, isMagic = true),
    FireAura(Element.Fire, isMagic = true),
}

/** Passive stat upgrades available during a Survival run. */
enum class SurvivalPassiveKind {
    SwiftBoots,
    SoulMagnet,
    Haste,
    VitalHeart,
    ElementalPower,
    Multishot,
}

/** Evolved super-weapon unlocked by combining a Lv.5 weapon with its paired passive. */
enum class SurvivalEvolutionKind(
    val weapon: SurvivalWeaponKind,
    val passive: SurvivalPassiveKind,
    val element: Element,
) {
    AstralResonance(SurvivalWeaponKind.EnergyPulse, SurvivalPassiveKind.SoulMagnet, Element.Light),
    CrimsonVortex(SurvivalWeaponKind.BladeSlash, SurvivalPassiveKind.Haste, Element.Fire),
    StarBarrage(SurvivalWeaponKind.MagicBolt, SurvivalPassiveKind.Multishot, Element.Light),
    EclipseRing(SurvivalWeaponKind.OrbitalSpheres, SurvivalPassiveKind.SwiftBoots, Element.Dark),
    TempestBlades(SurvivalWeaponKind.WindDaggers, SurvivalPassiveKind.ElementalPower, Element.Wind),
    StormChain(SurvivalWeaponKind.LightningStrike, SurvivalPassiveKind.ElementalPower, Element.Light),
    InfernoShield(SurvivalWeaponKind.FireAura, SurvivalPassiveKind.VitalHeart, Element.Fire),
}

/** Signature active skill tied to the heroine's `characterId` (0..7). */
enum class HeroActiveSkillKind(val element: Element, val cooldownSec: Float) {
    AoiIceWave(Element.Water, 13f),
    HinaWindGust(Element.Wind, 12f),
    RinFlameBurst(Element.Fire, 13f),
    YukiDrain(Element.Water, 15f),
    AkaneSmokeVeil(Element.Wind, 14f),
    UniHealLight(Element.Light, 16f),
    KolobokEarthTremor(Element.Earth, 13f),
    VesperShadowStep(Element.Dark, 12f),
}

enum class SurvivalPhase {
    Running,
    LevelUp,
    Paused,
    Victory,
    Defeat,
}

enum class SurvivalPickupKind {
    XpGem,
    LargeXpGem,
    Coin,
    Heart,
    Magnet,
    Chest,
}

enum class SurvivalEffectKind {
    SlashArc,
    RingWave,
    LightningBolt,
    BossTelegraph,
    FloatingText,
}

enum class SurvivalSoundEvent {
    Hit,
    Crit,
    Magic,
    Hurt,
    Pickup,
    LevelUp,
    BossSpawn,
    Victory,
    Defeat,
    Skill,
    Potion,
}

data class SurvivalWeaponSlot(
    val kind: SurvivalWeaponKind,
    val level: Int,
    val cooldownRemaining: Float = 0f,
    val evolved: Boolean = false,
)

data class SurvivalPassiveSlot(
    val kind: SurvivalPassiveKind,
    val level: Int,
)

sealed interface SurvivalUpgradeOption {
    val nextLevel: Int
    val isNew: Boolean

    data class Weapon(
        val kind: SurvivalWeaponKind,
        override val nextLevel: Int,
        override val isNew: Boolean,
    ) : SurvivalUpgradeOption

    data class Passive(
        val kind: SurvivalPassiveKind,
        override val nextLevel: Int,
        override val isNew: Boolean,
    ) : SurvivalUpgradeOption

    data class Evolution(
        val kind: SurvivalEvolutionKind,
        override val nextLevel: Int = SurvivalCatalog.EVOLVED_LEVEL,
        override val isNew: Boolean = true,
    ) : SurvivalUpgradeOption
}

data class SurvivalEnemyView(
    val id: Int,
    val kind: SurvivalEnemyKind,
    val x: Float,
    val y: Float,
    val facingLeft: Boolean,
    val hp: Int,
    val maxHp: Int,
    val radius: Float,
    val isElite: Boolean,
    val isBoss: Boolean,
    val hitFlash: Boolean,
    val slowed: Boolean,
    val stunned: Boolean,
    val telegraphArmed: Boolean = false,
)

data class SurvivalProjectileView(
    val id: Int,
    val fromPlayer: Boolean,
    val element: Element,
    val x: Float,
    val y: Float,
    val vx: Float,
    val vy: Float,
    val radius: Float,
)

data class SurvivalOrbitalView(
    val x: Float,
    val y: Float,
    val radius: Float,
    val element: Element,
)

data class SurvivalPickupView(
    val id: Int,
    val kind: SurvivalPickupKind,
    val x: Float,
    val y: Float,
    val value: Int,
)

data class SurvivalObstacle(
    val x: Float,
    val y: Float,
    val radius: Float,
    val kind: SurvivalObstacleKind = SurvivalObstacleKind.Boulder,
)

data class SurvivalEffectView(
    val id: Int,
    val kind: SurvivalEffectKind,
    val x: Float,
    val y: Float,
    val targetX: Float,
    val targetY: Float,
    val radius: Float,
    val angleRad: Float,
    val element: Element,
    val value: Int,
    val isCrit: Boolean,
    val progress: Float,
)

/** Final settlement payload returned to [su.neit.vaiwu.PetViewModel]. */
data class SurvivalResult(
    val victory: Boolean,
    val elapsedSec: Float,
    val kills: Int,
    val runLevel: Int,
    val coinsEarned: Int,
    val xpEarned: Int,
    val hpLeft: Int,
    val potionsLeft: Int,
    val evolutionsUnlocked: Int = 0,
)

/** Immutable frame snapshot rendered by [SurvivalCanvas] and HUD composables. */
data class SurvivalSnapshot(
    val phase: SurvivalPhase,
    val mode: SurvivalMode = SurvivalMode.Classic,
    val mapKind: SurvivalMapKind = SurvivalMapKind.StoneRuins,
    val worldSeed: Long = 1L,
    val characterId: Int,
    val petName: String,
    val elapsedSec: Float,
    val targetDurationSec: Float,
    val playerX: Float,
    val playerY: Float,
    val facingLeft: Boolean,
    val isMoving: Boolean,
    val walkCycleSec: Float,
    val hp: Int,
    val maxHp: Int,
    val hpPotions: Int,
    val hurtFlash: Boolean,
    val invulnerable: Boolean,
    val speedBoostActive: Boolean,
    val runLevel: Int,
    val runXp: Int,
    val runXpNext: Int,
    val kills: Int,
    val coinsCollected: Int,
    val activeSkill: HeroActiveSkillKind,
    val skillCooldownRemaining: Float,
    val skillCooldownTotal: Float,
    val weapons: List<SurvivalWeaponSlot>,
    val passives: List<SurvivalPassiveSlot>,
    val activeEvolutions: List<SurvivalEvolutionKind> = emptyList(),
    val pendingUpgrades: List<SurvivalUpgradeOption>,
    val bossHp: Int?,
    val bossMaxHp: Int?,
    val bossKind: SurvivalEnemyKind?,
    val fireAuraRadius: Float,
    val screenShake: Float,
    val enemies: List<SurvivalEnemyView>,
    val projectiles: List<SurvivalProjectileView>,
    val orbitals: List<SurvivalOrbitalView>,
    val pickups: List<SurvivalPickupView>,
    val obstacles: List<SurvivalObstacle>,
    val effects: List<SurvivalEffectView>,
    val result: SurvivalResult?,
)
