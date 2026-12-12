package su.neit.vaiwu.party

import su.neit.vaiwu.R
import su.neit.vaiwu.combat.Element
import su.neit.vaiwu.survival.SurvivalEnemyKind

/**
 * Static hero skill kits, elemental effectiveness, wave compositions, and
 * reward/rank tables for KonoSuba-style ATB Party Battle.
 */
object PartyBattleCatalog {

    const val FRONTLINE_SIZE = 3
    const val MAX_RESERVE_SIZE = 2
    const val MAX_PARTY_SIZE = FRONTLINE_SIZE + MAX_RESERVE_SIZE
    const val SUPER_MAX = 100f

    /** Elemental multiplier: 1.5x WEAK, 0.75x RESIST, 1.0x neutral. */
    fun elementalMultiplier(attack: Element, weakness: Element, resistance: Element): Float = when {
        attack == Element.None -> 1.0f
        attack == weakness -> 1.5f
        attack == resistance -> 0.75f
        else -> 1.0f
    }

    /** Returns the ATB battle kit for built-in character [characterId] (`0..7`). */
    fun heroSpec(characterId: Int): PartyHeroSpec = heroSpecs.getOrElse(characterId) { heroSpecs.first() }

    /** All 8 playable heroines with distinct KonoFan-inspired elemental roles & ultimates. */
    val heroSpecs: List<PartyHeroSpec> = listOf(
        // 0: Aoi — Water Control Mage
        PartyHeroSpec(
            characterId = 0,
            slug = "aoi",
            element = Element.Water,
            weaponType = PartyWeaponType.Staff,
            roleLabelRes = R.string.party_role_aoi,
            baseHp = 195,
            baseAtk = 34,
            baseDef = 16,
            baseAgi = 1.04f,
            basicAttack = PartySkillDef(R.string.party_skill_aoi_basic, Element.Water, 1.0f, 0f, PartySkillEffect.SingleAttack, superGain = 18f),
            skill1 = PartySkillDef(R.string.party_skill_aoi_s1, Element.Water, 1.55f, 11f, PartySkillEffect.AoeAttack, PartySkillEffect.EnemySlow, superGain = 24f),
            skill2 = PartySkillDef(R.string.party_skill_aoi_s2, Element.Water, 0.45f, 15f, PartySkillEffect.PartyDefUp, PartySkillEffect.PartyHeal, superGain = 22f),
            ultimate = PartySkillDef(R.string.party_skill_aoi_ult, Element.Water, 2.85f, 0f, PartySkillEffect.AoeAttack, PartySkillEffect.EnemySlow, superGain = 0f),
        ),
        // 1: Hina — Wind Speed Striker
        PartyHeroSpec(
            characterId = 1,
            slug = "hina",
            element = Element.Wind,
            weaponType = PartyWeaponType.Sword,
            roleLabelRes = R.string.party_role_hina,
            baseHp = 185,
            baseAtk = 36,
            baseDef = 14,
            baseAgi = 1.24f,
            basicAttack = PartySkillDef(R.string.party_skill_hina_basic, Element.Wind, 1.0f, 0f, PartySkillEffect.SingleAttack, superGain = 20f),
            skill1 = PartySkillDef(R.string.party_skill_hina_s1, Element.Wind, 1.85f, 10f, PartySkillEffect.SingleAttack, superGain = 24f),
            skill2 = PartySkillDef(R.string.party_skill_hina_s2, Element.Wind, 0f, 14f, PartySkillEffect.PartyAtkUp, superGain = 24f),
            ultimate = PartySkillDef(R.string.party_skill_hina_ult, Element.Wind, 2.75f, 0f, PartySkillEffect.AoeAttack, PartySkillEffect.PartyAtkUp, superGain = 0f),
        ),
        // 2: Rin — Fire AoE Nuker (Explosion!)
        PartyHeroSpec(
            characterId = 2,
            slug = "rin",
            element = Element.Fire,
            weaponType = PartyWeaponType.Staff,
            roleLabelRes = R.string.party_role_rin,
            baseHp = 170,
            baseAtk = 44,
            baseDef = 12,
            baseAgi = 0.96f,
            basicAttack = PartySkillDef(R.string.party_skill_rin_basic, Element.Fire, 1.05f, 0f, PartySkillEffect.SingleAttack, superGain = 19f),
            skill1 = PartySkillDef(R.string.party_skill_rin_s1, Element.Fire, 1.75f, 12f, PartySkillEffect.AoeAttack, superGain = 25f),
            skill2 = PartySkillDef(R.string.party_skill_rin_s2, Element.Fire, 0f, 14f, PartySkillEffect.SelfFocus, superGain = 26f),
            ultimate = PartySkillDef(R.string.party_skill_rin_ult, Element.Fire, 3.65f, 0f, PartySkillEffect.AoeAttack, superGain = 0f),
        ),
        // 3: Yuki — Water Healer & Sustain
        PartyHeroSpec(
            characterId = 3,
            slug = "yuki",
            element = Element.Water,
            weaponType = PartyWeaponType.Scepter,
            roleLabelRes = R.string.party_role_yuki,
            baseHp = 210,
            baseAtk = 28,
            baseDef = 18,
            baseAgi = 1.00f,
            basicAttack = PartySkillDef(R.string.party_skill_yuki_basic, Element.Water, 0.95f, 0f, PartySkillEffect.SingleAttack, superGain = 18f),
            skill1 = PartySkillDef(R.string.party_skill_yuki_s1, Element.Water, 1.45f, 11f, PartySkillEffect.SingleAttack, PartySkillEffect.PartyHeal, superGain = 22f),
            skill2 = PartySkillDef(R.string.party_skill_yuki_s2, Element.Water, 0.90f, 14f, PartySkillEffect.PartyHeal, superGain = 24f),
            ultimate = PartySkillDef(R.string.party_skill_yuki_ult, Element.Water, 1.45f, 0f, PartySkillEffect.PartyHeal, PartySkillEffect.PartyAtkUp, superGain = 0f),
        ),
        // 4: Akane — Fire Assassin / Breaker
        PartyHeroSpec(
            characterId = 4,
            slug = "akane",
            element = Element.Fire,
            weaponType = PartyWeaponType.Dagger,
            roleLabelRes = R.string.party_role_akane,
            baseHp = 180,
            baseAtk = 41,
            baseDef = 14,
            baseAgi = 1.20f,
            basicAttack = PartySkillDef(R.string.party_skill_akane_basic, Element.Fire, 1.05f, 0f, PartySkillEffect.SingleAttack, superGain = 20f),
            skill1 = PartySkillDef(R.string.party_skill_akane_s1, Element.Fire, 1.90f, 11f, PartySkillEffect.SingleAttack, PartySkillEffect.EnemyDefDown, superGain = 24f),
            skill2 = PartySkillDef(R.string.party_skill_akane_s2, Element.Wind, 0f, 15f, PartySkillEffect.PartyDefUp, superGain = 22f),
            ultimate = PartySkillDef(R.string.party_skill_akane_ult, Element.Fire, 3.55f, 0f, PartySkillEffect.SingleAttack, PartySkillEffect.EnemyDefDown, superGain = 0f),
        ),
        // 5: Unicorn — Light Support & Cleanse
        PartyHeroSpec(
            characterId = 5,
            slug = "unicorn",
            element = Element.Light,
            weaponType = PartyWeaponType.Scepter,
            roleLabelRes = R.string.party_role_unicorn,
            baseHp = 215,
            baseAtk = 30,
            baseDef = 19,
            baseAgi = 1.06f,
            basicAttack = PartySkillDef(R.string.party_skill_unicorn_basic, Element.Light, 1.0f, 0f, PartySkillEffect.SingleAttack, superGain = 19f),
            skill1 = PartySkillDef(R.string.party_skill_unicorn_s1, Element.Light, 1.55f, 11f, PartySkillEffect.AoeAttack, superGain = 23f),
            skill2 = PartySkillDef(R.string.party_skill_unicorn_s2, Element.Light, 0.95f, 14f, PartySkillEffect.PartyHeal, PartySkillEffect.PartyDefUp, superGain = 24f),
            ultimate = PartySkillDef(R.string.party_skill_unicorn_ult, Element.Light, 1.60f, 0f, PartySkillEffect.PartyHeal, PartySkillEffect.PartyAtkUp, superGain = 0f),
        ),
        // 6: Kolobok — Earth Tank / Bruiser
        PartyHeroSpec(
            characterId = 6,
            slug = "kolobok",
            element = Element.Earth,
            weaponType = PartyWeaponType.ShieldHammer,
            roleLabelRes = R.string.party_role_kolobok,
            baseHp = 255,
            baseAtk = 32,
            baseDef = 24,
            baseAgi = 0.94f,
            basicAttack = PartySkillDef(R.string.party_skill_kolobok_basic, Element.Earth, 1.0f, 0f, PartySkillEffect.SingleAttack, superGain = 18f),
            skill1 = PartySkillDef(R.string.party_skill_kolobok_s1, Element.Earth, 1.60f, 11f, PartySkillEffect.AoeAttack, superGain = 23f),
            skill2 = PartySkillDef(R.string.party_skill_kolobok_s2, Element.Earth, 0.50f, 14f, PartySkillEffect.PartyDefUp, PartySkillEffect.PartyHeal, superGain = 22f),
            ultimate = PartySkillDef(R.string.party_skill_kolobok_ult, Element.Earth, 2.75f, 0f, PartySkillEffect.AoeAttack, PartySkillEffect.EnemySlow, superGain = 0f),
        ),
        // 7: Vesper — Dark Debuffer / DPS
        PartyHeroSpec(
            characterId = 7,
            slug = "vesper",
            element = Element.Dark,
            weaponType = PartyWeaponType.Staff,
            roleLabelRes = R.string.party_role_vesper,
            baseHp = 190,
            baseAtk = 40,
            baseDef = 15,
            baseAgi = 1.10f,
            basicAttack = PartySkillDef(R.string.party_skill_vesper_basic, Element.Dark, 1.05f, 0f, PartySkillEffect.SingleAttack, superGain = 19f),
            skill1 = PartySkillDef(R.string.party_skill_vesper_s1, Element.Dark, 1.75f, 11f, PartySkillEffect.SingleAttack, PartySkillEffect.EnemyDefDown, superGain = 24f),
            skill2 = PartySkillDef(R.string.party_skill_vesper_s2, Element.Dark, 0f, 15f, PartySkillEffect.PartyAtkUp, superGain = 26f),
            ultimate = PartySkillDef(R.string.party_skill_vesper_ult, Element.Dark, 3.15f, 0f, PartySkillEffect.AoeAttack, PartySkillEffect.EnemyDefDown, superGain = 0f),
        ),
    )

    /** Builds default 5-hero squad (`3 frontline + 2 reserve`) with [activeCharacterId] leading slot 0. */
    fun defaultPartyIds(activeCharacterId: Int): List<Int> {
        val leader = activeCharacterId.coerceIn(0, heroSpecs.lastIndex)
        // Pick a balanced squad: leader + healer/support + striker + nuker + tank/debuffer
        val preferred = listOf(leader, 2, 5, 1, 7, 0, 3, 6, 4)
        return preferred.distinct().take(MAX_PARTY_SIZE)
    }

    /** Recommends an optimal 5-hero squad (`3 frontline + 2 reserve`) countering [stage]'s weakness. */
    fun recommendedPartyForStage(stage: PartyStageKind): List<Int> {
        val ranked = heroSpecs.sortedByDescending { spec ->
            var score = when (spec.element) {
                stage.weakness -> 100
                stage.resistance -> -40
                else -> 20
            }
            if (spec.skill2.effect == PartySkillEffect.PartyHeal) score += 25
            score + spec.baseAtk
        }
        return ranked.map { it.characterId }.take(MAX_PARTY_SIZE)
    }

    /** Wave enemy spawn definition. */
    data class WaveEnemySpec(
        val kind: SurvivalEnemyKind,
        val isBoss: Boolean,
        val hp: Int,
        val atk: Int,
        val def: Int,
        val agi: Float,
    )

    /** Returns the wave roster (`1..totalWaves`) for [stage] scaled by [heroLevel]. */
    fun wavesForStage(stage: PartyStageKind, heroLevel: Int): List<List<WaveEnemySpec>> {
        val lvlScale = 1f + (heroLevel.coerceAtLeast(1) - 1) * 0.14f
        fun m(kind: SurvivalEnemyKind, hp: Int, atk: Int, def: Int, agi: Float, boss: Boolean = false) =
            WaveEnemySpec(
                kind = kind,
                isBoss = boss,
                hp = (hp * lvlScale).toInt().coerceAtLeast(30),
                atk = (atk * (1f + (heroLevel.coerceAtLeast(1) - 1) * 0.10f)).toInt().coerceAtLeast(6),
                def = def,
                agi = agi,
            )

        return when (stage) {
            PartyStageKind.RuinsExpedition -> listOf(
                listOf(
                    m(SurvivalEnemyKind.Slime, 110, 14, 6, 0.85f),
                    m(SurvivalEnemyKind.Bat, 95, 16, 5, 1.02f),
                    m(SurvivalEnemyKind.Slime, 110, 14, 6, 0.88f),
                ),
                listOf(
                    m(SurvivalEnemyKind.Shroom, 155, 18, 9, 0.82f),
                    m(SurvivalEnemyKind.Fox, 130, 21, 7, 1.05f),
                    m(SurvivalEnemyKind.CrystalBeetle, 175, 19, 12, 0.80f),
                ),
                listOf(
                    m(SurvivalEnemyKind.Wisp, 130, 18, 8, 0.96f),
                    m(SurvivalEnemyKind.Golem, 540, 28, 16, 0.78f, boss = true),
                    m(SurvivalEnemyKind.Wisp, 130, 18, 8, 0.94f),
                ),
            )
            PartyStageKind.ForestAmbush -> listOf(
                listOf(
                    m(SurvivalEnemyKind.SilkSpider, 125, 17, 7, 0.98f),
                    m(SurvivalEnemyKind.SnapPlant, 165, 21, 9, 0.85f),
                    m(SurvivalEnemyKind.Moth, 120, 18, 6, 1.04f),
                ),
                listOf(
                    m(SurvivalEnemyKind.SnapPlant, 185, 23, 10, 0.88f),
                    m(SurvivalEnemyKind.Salamander, 195, 24, 10, 0.92f),
                    m(SurvivalEnemyKind.PuffBomb, 145, 26, 7, 1.00f),
                ),
                listOf(
                    m(SurvivalEnemyKind.SnapPlant, 175, 22, 10, 0.86f),
                    m(SurvivalEnemyKind.AbyssDragon, 690, 32, 16, 0.88f, boss = true),
                    m(SurvivalEnemyKind.Wisp, 155, 21, 8, 0.98f),
                ),
            )
            PartyStageKind.DragonLair -> listOf(
                listOf(
                    m(SurvivalEnemyKind.Grimoire, 180, 24, 10, 0.94f),
                    m(SurvivalEnemyKind.Frostling, 230, 25, 13, 0.84f),
                    m(SurvivalEnemyKind.Grimoire, 180, 24, 10, 0.92f),
                ),
                listOf(
                    m(SurvivalEnemyKind.Automaton, 310, 28, 16, 0.82f),
                    m(SurvivalEnemyKind.Mimic, 290, 30, 14, 0.95f),
                ),
                listOf(
                    m(SurvivalEnemyKind.Grimoire, 195, 26, 11, 0.94f),
                    m(SurvivalEnemyKind.AbyssDragon, 880, 36, 18, 0.94f, boss = true),
                    m(SurvivalEnemyKind.SnapPlant, 200, 25, 11, 0.88f),
                ),
            )
            PartyStageKind.ArenaGolem -> listOf(
                listOf(
                    m(SurvivalEnemyKind.Golem, 999_999, 24, 14, 0.82f, boss = true),
                ),
            )
            PartyStageKind.ArenaDragon -> listOf(
                listOf(
                    m(SurvivalEnemyKind.AbyssDragon, 999_999, 29, 16, 0.92f, boss = true),
                ),
            )
        }
    }

    /** Computes Arena rank (`C..SS`) from total damage dealt during the 60s Damage Arena. */
    fun arenaRankForDamage(totalDamage: Int, heroLevel: Int): ArenaRank {
        val scale = 1f + (heroLevel.coerceAtLeast(1) - 1) * 0.14f
        val norm = totalDamage / scale
        return when {
            norm >= 1800f -> ArenaRank.SS
            norm >= 1250f -> ArenaRank.S
            norm >= 800f -> ArenaRank.A
            norm >= 420f -> ArenaRank.B
            else -> ArenaRank.C
        }
    }
}
