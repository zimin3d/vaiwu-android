package su.neit.vaiwu.party

import su.neit.vaiwu.combat.Element
import su.neit.vaiwu.survival.SurvivalEnemyKind

/** Two playable KonoSuba-style ATB battle formats. */
enum class PartyBattleMode {
    /** 3 waves + final boss within 90 seconds, 1..3 star rating. */
    StageWaves,

    /** 60-second Battle Arena: deal maximum total damage to a boss for rank C..SS. */
    DamageArena,
}

/** Playable stages across both [PartyBattleMode.StageWaves] and [PartyBattleMode.DamageArena]. */
enum class PartyStageKind(
    val mode: PartyBattleMode,
    val weakness: Element,
    val resistance: Element,
    val durationSec: Float,
    val floorAsset: String,
    val bossKind: SurvivalEnemyKind,
) {
    RuinsExpedition(
        mode = PartyBattleMode.StageWaves,
        weakness = Element.Water,
        resistance = Element.Earth,
        durationSec = 90f,
        floorAsset = "party_bg_ruins.png",
        bossKind = SurvivalEnemyKind.Golem,
    ),
    ForestAmbush(
        mode = PartyBattleMode.StageWaves,
        weakness = Element.Fire,
        resistance = Element.Wind,
        durationSec = 90f,
        floorAsset = "party_bg_forest.png",
        bossKind = SurvivalEnemyKind.AbyssDragon,
    ),
    DragonLair(
        mode = PartyBattleMode.StageWaves,
        weakness = Element.Light,
        resistance = Element.Dark,
        durationSec = 90f,
        floorAsset = "party_bg_dragon.png",
        bossKind = SurvivalEnemyKind.AbyssDragon,
    ),
    ArenaGolem(
        mode = PartyBattleMode.DamageArena,
        weakness = Element.Wind,
        resistance = Element.Earth,
        durationSec = 60f,
        floorAsset = "party_bg_ruins.png",
        bossKind = SurvivalEnemyKind.Golem,
    ),
    ArenaDragon(
        mode = PartyBattleMode.DamageArena,
        weakness = Element.Light,
        resistance = Element.Dark,
        durationSec = 60f,
        floorAsset = "party_bg_dragon.png",
        bossKind = SurvivalEnemyKind.AbyssDragon,
    ),
}

/** Action button slots for a ready frontline heroine. */
enum class PartyActionSlot {
    Basic,
    Skill1,
    Skill2,
    Ultimate,
}

/** Effect archetype of a heroine's skill or ultimate. */
enum class PartySkillEffect {
    SingleAttack,
    AoeAttack,
    PartyHeal,
    PartyAtkUp,
    PartyDefUp,
    EnemyDefDown,
    EnemySlow,
    SelfFocus,
}

/** Static definition of one skill or ultimate. */
data class PartySkillDef(
    val nameRes: Int,
    val element: Element,
    val powerMultiplier: Float,
    val cooldownSec: Float,
    val effect: PartySkillEffect,
    val secondaryEffect: PartySkillEffect? = null,
    val superGain: Float = 18f,
)

/** Static combat profile of one of the 8 playable heroines in ATB Party Battle. */
data class PartyHeroSpec(
    val characterId: Int,
    val slug: String,
    val element: Element,
    val weaponType: PartyWeaponType,
    val roleLabelRes: Int,
    val baseHp: Int,
    val baseAtk: Int,
    val baseDef: Int,
    val baseAgi: Float,
    val basicAttack: PartySkillDef,
    val skill1: PartySkillDef,
    val skill2: PartySkillDef,
    val ultimate: PartySkillDef,
)

/** Phase of the ATB party battle. */
enum class PartyBattlePhase {
    Running,
    Paused,
    Victory,
    Defeat,
    ArenaComplete,
}

/** Arena damage rank (C -> SS). */
enum class ArenaRank(val label: String) {
    C("C"),
    B("B"),
    A("A"),
    S("S"),
    SS("SS"),
}

/** Immutable view of a frontline heroine for Canvas & HUD rendering. */
data class PartyHeroView(
    val slotIndex: Int,
    val characterId: Int,
    val slug: String,
    val element: Element,
    val hp: Int,
    val maxHp: Int,
    val atb: Float,
    val superGauge: Float,
    val skill1Cd: Float,
    val skill1MaxCd: Float,
    val skill2Cd: Float,
    val skill2MaxCd: Float,
    val atkBuffSec: Float,
    val defBuffSec: Float,
    val hasteBuffSec: Float,
    val hitFlash: Boolean,
    val attackAnim: Float,
    val alive: Boolean,
)

/** Immutable view of an enemy on the left side of the battlefield. */
data class PartyEnemyView(
    val id: Int,
    val slotIndex: Int,
    val kind: SurvivalEnemyKind,
    val isBoss: Boolean,
    val hp: Int,
    val maxHp: Int,
    val atb: Float,
    val bossSuperGauge: Float,
    val weakness: Element,
    val defDownSec: Float,
    val slowSec: Float,
    val hitFlash: Boolean,
    val attackAnim: Float,
)

/** Floating damage / heal / WEAK text particle on the battlefield. */
data class PartyFloatText(
    val id: Int,
    val text: String,
    val isHeroSide: Boolean,
    val slotIndex: Int,
    val colorArgb: Long,
    val progress: Float,
    val isBig: Boolean = false,
)

/** Visual effect type spawned on the battlefield when a skill/attack hits. */
enum class PartyVfxKind(val assetFile: String) {
    Slash("party_vfx_slash.png"),
    Fire("party_vfx_fire.png"),
    Ice("party_vfx_ice.png"),
    Light("party_vfx_light.png"),
    Dark("party_vfx_dark.png"),
    Heal("party_vfx_heal.png"),
}

/** Active animated skill VFX overlay on [PartyBattleCanvas]. */
data class PartyVfxView(
    val id: Int,
    val kind: PartyVfxKind,
    val isHeroSide: Boolean,
    val slotIndex: Int,
    val isAoe: Boolean,
    val progress: Float,
    val isUltimate: Boolean = false,
)

/** Active anime Ultimate cut-in banner overlay. */
data class PartyCutInView(
    val characterId: Int,
    val slug: String,
    val skillNameRes: Int,
    val element: Element,
    val progress: Float,
)

/** Sound events emitted per frame for [su.neit.vaiwu.SoundPlayer]. */
enum class PartySoundEvent {
    Hit,
    WeakHit,
    Heal,
    Buff,
    Ultimate,
    WaveClear,
    HeroSubIn,
    Victory,
    Defeat,
}

/** Immutable 60-FPS snapshot consumed by [PartyBattleCanvas] and [PartyBattleScreen]. */
data class PartyBattleSnapshot(
    val stage: PartyStageKind,
    val mode: PartyBattleMode,
    val phase: PartyBattlePhase,
    val timeRemainingSec: Float,
    val elapsedSec: Float,
    val waveIndex: Int,
    val totalWaves: Int,
    val totalDamageDealt: Int,
    val deaths: Int,
    val frontline: List<PartyHeroView>,
    val reserveIds: List<Int>,
    val enemies: List<PartyEnemyView>,
    val selectedEnemyId: Int?,
    val activeHeroSlot: Int?,
    val autoBattle: Boolean,
    val autoUlt: Boolean,
    val speedMultiplier: Int,
    val cutIn: PartyCutInView?,
    val floatTexts: List<PartyFloatText>,
    val vfxList: List<PartyVfxView> = emptyList(),
    val screenShake: Float,
)

/** Final settled outcome used by [su.neit.vaiwu.PetViewModel] to grant coins & XP. */
data class PartyBattleResult(
    val stage: PartyStageKind,
    val mode: PartyBattleMode,
    val victory: Boolean,
    val stars: Int,
    val arenaRank: ArenaRank?,
    val totalDamageDealt: Int,
    val coinsEarned: Int,
    val xpEarned: Int,
    val elapsedSec: Float,
)
