package su.neit.vaiwu.survival

import su.neit.vaiwu.combat.Element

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
    val assetIndex: Int,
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
