package su.neit.vaiwu.survival

import su.neit.vaiwu.combat.MonsterKind
import su.neit.vaiwu.combat.WeaponId
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Static balance tables, weapon/monster archetypes, wave schedule, and
 * deterministic infinite-chunk obstacle generation for Survival mode.
 */
object SurvivalCatalog {

    const val TARGET_DURATION_SEC = 240f
    const val ELITE_MIMIC_TIME_SEC = 120f
    const val MINIBOSS_AUTOMATON_TIME_SEC = 180f

    const val MAX_WEAPON_SLOTS = 4
    const val MAX_PASSIVE_SLOTS = 4
    const val MAX_UPGRADE_LEVEL = 5

    const val PLAYER_RADIUS = 20f
    const val BASE_PLAYER_SPEED = 175f
    const val BASE_PICKUP_RADIUS = 72f
    const val PLAYER_IFRAMES_SEC = 0.45f
    const val POTION_HEAL_RATIO = 0.5f

    const val MAX_ENEMIES = 140
    const val MAX_PROJECTILES = 120
    const val MAX_PICKUPS = 180

    const val CHUNK_SIZE = 640f
    const val COVER_ASSET_COUNT = 4

    /** Deterministic mapping from `characterId` (0..7) to signature active skill. */
    fun activeSkillForCharacter(characterId: Int): HeroActiveSkillKind = when (characterId) {
        0 -> HeroActiveSkillKind.AoiIceWave
        1 -> HeroActiveSkillKind.HinaWindGust
        2 -> HeroActiveSkillKind.RinFlameBurst
        3 -> HeroActiveSkillKind.YukiDrain
        4 -> HeroActiveSkillKind.AkaneSmokeVeil
        5 -> HeroActiveSkillKind.UniHealLight
        6 -> HeroActiveSkillKind.KolobokEarthTremor
        7 -> HeroActiveSkillKind.VesperShadowStep
        else -> HeroActiveSkillKind.AoiIceWave
    }

    /** Maps equipped RPG weapon to starting auto-weapon in Survival. */
    fun startingWeaponForEquip(weaponId: WeaponId): SurvivalWeaponKind = when (weaponId) {
        WeaponId.Fists -> SurvivalWeaponKind.EnergyPulse
        WeaponId.WoodenSword,
        WeaponId.SteelSword,
        WeaponId.MoonBlade,
        -> SurvivalWeaponKind.BladeSlash
        WeaponId.MagicStaff -> SurvivalWeaponKind.MagicBolt
        WeaponId.WindDagger -> SurvivalWeaponKind.WindDaggers
    }

    /** Bonus damage multiplier granted by higher-tier equipped RPG weapons. */
    fun equipWeaponDamageBonus(weaponId: WeaponId): Float = when (weaponId) {
        WeaponId.Fists -> 1.0f
        WeaponId.WoodenSword -> 1.08f
        WeaponId.WindDagger -> 1.14f
        WeaponId.SteelSword -> 1.18f
        WeaponId.MagicStaff -> 1.22f
        WeaponId.MoonBlade -> 1.30f
    }

    /** XP required to advance from [runLevel] to `runLevel + 1`. */
    fun xpRequiredForLevel(runLevel: Int): Int {
        val lvl = runLevel.coerceAtLeast(1)
        return 10 + (lvl - 1) * 8 + ((lvl - 1) * (lvl - 1)) / 2
    }

    data class MonsterArchetype(
        val kind: MonsterKind,
        val baseHp: Int,
        val baseDamage: Int,
        val speed: Float,
        val radius: Float,
        val xpValue: Int,
        val goldChance: Float,
        val ignoresObstacles: Boolean = false,
        val rangedShooter: Boolean = false,
        val lunger: Boolean = false,
    )

    fun monsterArchetype(kind: MonsterKind): MonsterArchetype = when (kind) {
        MonsterKind.Slime -> MonsterArchetype(
            kind = kind,
            baseHp = 18,
            baseDamage = 6,
            speed = 68f,
            radius = 18f,
            xpValue = 3,
            goldChance = 0.14f,
        )
        MonsterKind.Bat -> MonsterArchetype(
            kind = kind,
            baseHp = 11,
            baseDamage = 5,
            speed = 118f,
            radius = 15f,
            xpValue = 2,
            goldChance = 0.10f,
        )
        MonsterKind.Shroom -> MonsterArchetype(
            kind = kind,
            baseHp = 34,
            baseDamage = 8,
            speed = 58f,
            radius = 20f,
            xpValue = 5,
            goldChance = 0.20f,
        )
        MonsterKind.Fox -> MonsterArchetype(
            kind = kind,
            baseHp = 22,
            baseDamage = 8,
            speed = 104f,
            radius = 18f,
            xpValue = 4,
            goldChance = 0.18f,
            lunger = true,
        )
        MonsterKind.Moth -> MonsterArchetype(
            kind = kind,
            baseHp = 16,
            baseDamage = 6,
            speed = 108f,
            radius = 16f,
            xpValue = 4,
            goldChance = 0.16f,
        )
        MonsterKind.Ghost -> MonsterArchetype(
            kind = kind,
            baseHp = 28,
            baseDamage = 9,
            speed = 86f,
            radius = 18f,
            xpValue = 6,
            goldChance = 0.22f,
            ignoresObstacles = true,
        )
        MonsterKind.Salamander -> MonsterArchetype(
            kind = kind,
            baseHp = 36,
            baseDamage = 10,
            speed = 74f,
            radius = 20f,
            xpValue = 7,
            goldChance = 0.25f,
            rangedShooter = true,
        )
        MonsterKind.Mimic -> MonsterArchetype(
            kind = kind,
            baseHp = 140,
            baseDamage = 13,
            speed = 82f,
            radius = 26f,
            xpValue = 28,
            goldChance = 1.0f,
        )
        MonsterKind.Automaton -> MonsterArchetype(
            kind = kind,
            baseHp = 260,
            baseDamage = 15,
            speed = 78f,
            radius = 30f,
            xpValue = 45,
            goldChance = 1.0f,
            rangedShooter = true,
        )
        MonsterKind.Golem -> MonsterArchetype(
            kind = kind,
            baseHp = 520,
            baseDamage = 18,
            speed = 66f,
            radius = 36f,
            xpValue = 90,
            goldChance = 1.0f,
        )
    }

    /** Scales a monster's HP by pet RPG level and elapsed run time. */
    fun scaledMonsterHp(baseHp: Int, heroLevel: Int, elapsedSec: Float, eliteMultiplier: Float = 1f): Int {
        val levelFactor = 1f + (heroLevel.coerceAtLeast(1) - 1) * 0.14f
        val timeSteps = floor(elapsedSec.coerceAtLeast(0f) / 30f)
        val timeFactor = 1f + timeSteps * 0.12f
        return max(4, (baseHp * levelFactor * timeFactor * eliteMultiplier).roundToInt())
    }

    /** Scales a monster's contact/projectile damage by pet RPG level and elapsed run time. */
    fun scaledMonsterDamage(baseDamage: Int, heroLevel: Int, elapsedSec: Float): Int {
        val levelFactor = 1f + (heroLevel.coerceAtLeast(1) - 1) * 0.10f
        val timeFactor = 1f + (elapsedSec.coerceAtLeast(0f) / TARGET_DURATION_SEC) * 0.45f
        return max(2, (baseDamage * levelFactor * timeFactor).roundToInt())
    }

    /** Weighted monster pool active at [elapsedSec] into the run. */
    fun wavePoolForTime(elapsedSec: Float): List<MonsterKind> = when {
        elapsedSec < 45f -> listOf(
            MonsterKind.Slime,
            MonsterKind.Slime,
            MonsterKind.Bat,
        )
        elapsedSec < 105f -> listOf(
            MonsterKind.Slime,
            MonsterKind.Bat,
            MonsterKind.Shroom,
            MonsterKind.Fox,
            MonsterKind.Moth,
        )
        elapsedSec < 165f -> listOf(
            MonsterKind.Shroom,
            MonsterKind.Fox,
            MonsterKind.Moth,
            MonsterKind.Ghost,
            MonsterKind.Salamander,
        )
        else -> listOf(
            MonsterKind.Shroom,
            MonsterKind.Fox,
            MonsterKind.Ghost,
            MonsterKind.Salamander,
            MonsterKind.Bat,
            MonsterKind.Moth,
        )
    }

    /** Spawn cadence (seconds between spawn bursts) as the run escalates. */
    fun spawnIntervalSec(elapsedSec: Float, bossActive: Boolean): Float = when {
        bossActive -> 2.4f
        elapsedSec < 45f -> 1.35f
        elapsedSec < 105f -> 1.05f
        elapsedSec < 165f -> 0.85f
        else -> 0.70f
    }

    /** Number of enemies spawned per burst at [elapsedSec]. */
    fun spawnBurstCount(elapsedSec: Float, bossActive: Boolean): Int = when {
        bossActive -> 2
        elapsedSec < 30f -> 2
        elapsedSec < 90f -> 3
        elapsedSec < 165f -> 4
        else -> 5
    }

    /** Base cooldown (seconds) for an auto-weapon at [level] (1..5). */
    fun weaponBaseCooldown(kind: SurvivalWeaponKind, level: Int): Float {
        val lvl = level.coerceIn(1, MAX_UPGRADE_LEVEL)
        return when (kind) {
            SurvivalWeaponKind.EnergyPulse -> 1.45f - (lvl - 1) * 0.11f
            SurvivalWeaponKind.BladeSlash -> 1.25f - (lvl - 1) * 0.10f
            SurvivalWeaponKind.MagicBolt -> 1.05f - (lvl - 1) * 0.08f
            SurvivalWeaponKind.OrbitalSpheres -> 0.0f // Continuous orbit
            SurvivalWeaponKind.WindDaggers -> 0.90f - (lvl - 1) * 0.08f
            SurvivalWeaponKind.LightningStrike -> 1.95f - (lvl - 1) * 0.15f
            SurvivalWeaponKind.FireAura -> 0.55f - (lvl - 1) * 0.04f
        }
    }

    /** Base damage for an auto-weapon at [level] (1..5) before RPG/passive multipliers. */
    fun weaponBaseDamage(kind: SurvivalWeaponKind, level: Int): Float {
        val lvl = level.coerceIn(1, MAX_UPGRADE_LEVEL)
        return when (kind) {
            SurvivalWeaponKind.EnergyPulse -> 14f + (lvl - 1) * 5f
            SurvivalWeaponKind.BladeSlash -> 18f + (lvl - 1) * 6f
            SurvivalWeaponKind.MagicBolt -> 15f + (lvl - 1) * 5f
            SurvivalWeaponKind.OrbitalSpheres -> 11f + (lvl - 1) * 4f
            SurvivalWeaponKind.WindDaggers -> 10f + (lvl - 1) * 3.5f
            SurvivalWeaponKind.LightningStrike -> 24f + (lvl - 1) * 8f
            SurvivalWeaponKind.FireAura -> 7f + (lvl - 1) * 2.5f
        }
    }

    /** Deterministic obstacle list for infinite chunk `(chunkX, chunkY)`. */
    fun obstaclesInChunk(chunkX: Int, chunkY: Int, worldSeed: Long): List<SurvivalObstacle> {
        // Keep the initial spawn chunk clear so the player never starts inside a rock.
        if (chunkX == 0 && chunkY == 0) return emptyList()
        var h = (chunkX.toLong() * 73856093L) xor (chunkY.toLong() * 19349663L) xor (worldSeed * 83492791L)
        h = mix64(h)
        val count = ((h and 3L).toInt()).coerceAtMost(2)
        if (count == 0) return emptyList()
        val result = ArrayList<SurvivalObstacle>(count)
        val margin = 96f
        val usable = CHUNK_SIZE - margin * 2f
        for (i in 0 until count) {
            h = mix64(h + i * 0x9E3779B97F4A7C15UL.toLong())
            val u = ((h ushr 8) and 0xFFFFL).toFloat() / 65536f
            val v = ((h ushr 24) and 0xFFFFL).toFloat() / 65536f
            val assetIndex = ((h ushr 40) and 0x3L).toInt() % COVER_ASSET_COUNT
            val x = chunkX * CHUNK_SIZE + margin + u * usable
            val y = chunkY * CHUNK_SIZE + margin + v * usable
            // Avoid overlapping obstacles in the same chunk.
            val tooClose = result.any { existing ->
                val dx = existing.x - x
                val dy = existing.y - y
                dx * dx + dy * dy < 140f * 140f
            }
            if (!tooClose) {
                result.add(SurvivalObstacle(x = x, y = y, radius = 26f, assetIndex = assetIndex))
            }
        }
        return result
    }

    private fun mix64(value: Long): Long {
        var z = value + 0x9E3779B97F4A7C15UL.toLong()
        z = (z xor (z ushr 30)) * -4658895280553007687L
        z = (z xor (z ushr 27)) * -7723592293110705685L
        return z xor (z ushr 31)
    }
}
