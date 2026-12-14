package su.neit.vaiwu.party

import su.neit.vaiwu.combat.Element
import su.neit.vaiwu.combat.SeededRng
import su.neit.vaiwu.combat.elementColorArgb
import su.neit.vaiwu.survival.SurvivalEnemyKind
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure-Kotlin real-time Active Time Battle (ATB) party combat engine inspired by
 * *KonoSuba: Fantastic Days*.
 *
 * Supports:
 * - 3 active frontline heroines + up to 2 reserve substitutes who rush in on KO.
 * - Real-time ATB gauges, 2 cooldown skills + 0..100% Super Ultimate gauge with anime cut-in.
 * - Auto-battle, Auto-Ult, and 1x / 2x speed toggles.
 * - Both 3-wave stage battles (1..3 stars) and 60-second Damage Arena (C..SS rank).
 */
class PartyBattleEngine(
    val stage: PartyStageKind,
    partyCharacterIds: List<Int>,
    val heroLevel: Int = 1,
    seed: Long = 1L,
    private val weaponLoadout: Map<Int, PartyEquippedWeapon> = emptyMap(),
) {
    private data class HeroState(
        var slotIndex: Int,
        val spec: PartyHeroSpec,
        var hp: Int,
        val maxHp: Int,
        val atk: Int,
        val def: Int,
        val agi: Float,
        val superBonusPct: Float = 0f,
        val healBonusPct: Float = 0f,
        var atb: Float = 0.25f,
        var superGauge: Float = 0f,
        var skill1Cd: Float = 0f,
        var skill2Cd: Float = 0f,
        var atkBuffSec: Float = 0f,
        var defBuffSec: Float = 0f,
        var hasteBuffSec: Float = 0f,
        var hitFlashSec: Float = 0f,
        var attackAnimSec: Float = 0f,
    )

    private data class EnemyState(
        val id: Int,
        val slotIndex: Int,
        val kind: SurvivalEnemyKind,
        val isBoss: Boolean,
        var hp: Int,
        val maxHp: Int,
        val atk: Int,
        val def: Int,
        val agi: Float,
        var atb: Float = 0.20f,
        var bossSuperGauge: Float = 0f,
        var defDownSec: Float = 0f,
        var slowSec: Float = 0f,
        var hitFlashSec: Float = 0f,
        var attackAnimSec: Float = 0f,
    )

    private data class FloatTextState(
        val id: Int,
        val text: String,
        val isHeroSide: Boolean,
        val slotIndex: Int,
        val colorArgb: Long,
        var age: Float = 0f,
        val duration: Float = 0.85f,
        val isBig: Boolean = false,
    )

    private data class VfxState(
        val id: Int,
        val kind: PartyVfxKind,
        val isHeroSide: Boolean,
        val slotIndex: Int,
        val isAoe: Boolean,
        var age: Float = 0f,
        val duration: Float = 0.45f,
        val isUltimate: Boolean = false,
    )

    private data class PendingCutIn(
        val heroSlot: Int,
        val characterId: Int,
        val slug: String,
        val skill: PartySkillDef,
        var elapsed: Float = 0f,
        val duration: Float = CUT_IN_DURATION_SEC,
    )

    private var rng = SeededRng(seed)
    private var nextId = 1

    private val waves = PartyBattleCatalog.wavesForStage(stage, heroLevel)
    private var waveIndex = 0
    private var phase = PartyBattlePhase.Running
    private var timeRemainingSec = stage.durationSec
    private var elapsedSec = 0f
    private var totalDamageDealt = 0
    private var deaths = 0

    private var autoBattle = false
    private var autoUlt = true
    private var speedMultiplier = 1

    private val frontline = Array<HeroState?>(PartyBattleCatalog.FRONTLINE_SIZE) { null }
    private val reserveQueue = ArrayDeque<Int>()
    private val enemies = mutableListOf<EnemyState>()
    private var selectedEnemyId: Int? = null
    private val floatTexts = mutableListOf<FloatTextState>()
    private val vfxStates = mutableListOf<VfxState>()
    private var activeCutIn: PendingCutIn? = null
    private var screenShake = 0f
    private val frameSounds = mutableListOf<PartySoundEvent>()

    val currentPhase: PartyBattlePhase get() = phase
    val isFinished: Boolean get() = phase == PartyBattlePhase.Victory || phase == PartyBattlePhase.Defeat || phase == PartyBattlePhase.ArenaComplete

    init {
        val cleanIds = partyCharacterIds.distinct().take(PartyBattleCatalog.MAX_PARTY_SIZE)
            .ifEmpty { PartyBattleCatalog.defaultPartyIds(0) }
        for (i in 0 until PartyBattleCatalog.FRONTLINE_SIZE) {
            val charId = cleanIds.getOrNull(i) ?: continue
            frontline[i] = createHeroState(slotIndex = i, characterId = charId, initialAtb = 0.25f + i * 0.12f)
        }
        for (i in PartyBattleCatalog.FRONTLINE_SIZE until cleanIds.size) {
            reserveQueue.addLast(cleanIds[i])
        }
        spawnWave(0)
    }

    private fun createHeroState(slotIndex: Int, characterId: Int, initialAtb: Float): HeroState {
        val spec = PartyBattleCatalog.heroSpec(characterId)
        val weaponStats = weaponLoadout[characterId]
            ?.takeIf { it.weapon.type == spec.weaponType }
            ?.stats
        val lvlScale = 1f + (heroLevel.coerceAtLeast(1) - 1) * 0.13f
        val maxHp = (spec.baseHp * lvlScale).roundToInt() + (weaponStats?.hp ?: 0)
        val atk = (spec.baseAtk * lvlScale).roundToInt() + (weaponStats?.atk ?: 0)
        val def = (spec.baseDef * (1f + (heroLevel.coerceAtLeast(1) - 1) * 0.08f)).roundToInt() + (weaponStats?.def ?: 0)
        val agi = spec.baseAgi + (weaponStats?.agi ?: 0f)
        return HeroState(
            slotIndex = slotIndex,
            spec = spec,
            hp = maxHp,
            maxHp = maxHp,
            atk = atk,
            def = def,
            agi = agi,
            superBonusPct = weaponStats?.superBonusPct ?: 0f,
            healBonusPct = weaponStats?.healBonusPct ?: 0f,
            atb = initialAtb,
        )
    }

    private fun spawnWave(index: Int) {
        waveIndex = index
        enemies.clear()
        val wave = waves.getOrElse(index) { return }
        wave.forEachIndexed { slot, spec ->
            enemies.add(
                EnemyState(
                    id = nextId++,
                    slotIndex = slot,
                    kind = spec.kind,
                    isBoss = spec.isBoss,
                    hp = spec.hp,
                    maxHp = spec.hp,
                    atk = spec.atk,
                    def = spec.def,
                    agi = spec.agi,
                    atb = 0.15f + slot * 0.10f,
                ),
            )
        }
        selectedEnemyId = enemies.firstOrNull()?.id
    }

    fun setPaused(paused: Boolean) {
        if (paused && phase == PartyBattlePhase.Running) phase = PartyBattlePhase.Paused
        else if (!paused && phase == PartyBattlePhase.Paused) phase = PartyBattlePhase.Running
    }

    fun toggleAutoBattle() {
        autoBattle = !autoBattle
    }

    fun toggleAutoUlt() {
        autoUlt = !autoUlt
    }

    fun toggleSpeed() {
        speedMultiplier = if (speedMultiplier == 1) 2 else 1
    }

    fun selectEnemy(enemyId: Int) {
        if (enemies.any { it.id == enemyId && it.hp > 0 }) {
            selectedEnemyId = enemyId
        }
    }

    /** Returns the first ready frontline hero slot (`atb >= 1f` and alive) for manual action buttons. */
    fun readyHeroSlot(): Int? =
        frontline.firstOrNull { it != null && it.hp > 0 && it.atb >= 1f }?.slotIndex

    /** Executes [action] for frontline [slotIndex] if ready (or Ultimate whenever Super == 100%). */
    fun triggerAction(slotIndex: Int, action: PartyActionSlot): Boolean {
        if (phase != PartyBattlePhase.Running || activeCutIn != null) return false
        val hero = frontline.getOrNull(slotIndex) ?: return false
        if (hero.hp <= 0) return false
        if (action == PartyActionSlot.Ultimate) {
            if (hero.superGauge < PartyBattleCatalog.SUPER_MAX) return false
            hero.superGauge = 0f
            hero.atb = 0f
            activeCutIn = PendingCutIn(
                heroSlot = slotIndex,
                characterId = hero.spec.characterId,
                slug = hero.spec.slug,
                skill = hero.spec.ultimate,
            )
            frameSounds.add(PartySoundEvent.Ultimate)
            return true
        }
        if (hero.atb < 1f) return false
        val skill = when (action) {
            PartyActionSlot.Basic -> hero.spec.basicAttack
            PartyActionSlot.Skill1 -> {
                if (hero.skill1Cd > 0f) return false
                hero.skill1Cd = hero.spec.skill1.cooldownSec
                hero.spec.skill1
            }
            PartyActionSlot.Skill2 -> {
                if (hero.skill2Cd > 0f) return false
                hero.skill2Cd = hero.spec.skill2.cooldownSec
                hero.spec.skill2
            }
            PartyActionSlot.Ultimate -> return false
        }
        hero.atb = 0f
        executeHeroSkill(hero, skill, isUltimate = false)
        return true
    }

    /** Advances real-time ATB simulation by [rawDtSec] seconds. */
    fun step(rawDtSec: Float): List<PartySoundEvent> {
        frameSounds.clear()
        val baseDt = rawDtSec.coerceIn(0f, MAX_DT_SEC)
        if (baseDt <= 0f || phase != PartyBattlePhase.Running) return emptyList()

        screenShake = max(0f, screenShake - baseDt * 3.2f)
        updateFloatTexts(baseDt)

        // During anime Ultimate cut-in, pause battle timer & enemies so the moment feels dramatic.
        val cutIn = activeCutIn
        if (cutIn != null) {
            cutIn.elapsed += baseDt
            if (cutIn.elapsed >= cutIn.duration) {
                activeCutIn = null
                val caster = frontline.getOrNull(cutIn.heroSlot)
                if (caster != null && caster.hp > 0) {
                    executeHeroSkill(caster, cutIn.skill, isUltimate = true)
                    screenShake = max(screenShake, 0.75f)
                }
                checkWaveOrBattleEnd()
            }
            return frameSounds.toList()
        }

        val dt = baseDt * speedMultiplier
        elapsedSec += dt
        timeRemainingSec = max(0f, timeRemainingSec - dt)

        // Update hero timers & ATB
        for (h in frontline) {
            if (h == null || h.hp <= 0) continue
            h.hitFlashSec = max(0f, h.hitFlashSec - dt)
            h.attackAnimSec = max(0f, h.attackAnimSec - dt)
            h.skill1Cd = max(0f, h.skill1Cd - dt)
            h.skill2Cd = max(0f, h.skill2Cd - dt)
            h.atkBuffSec = max(0f, h.atkBuffSec - dt)
            h.defBuffSec = max(0f, h.defBuffSec - dt)
            h.hasteBuffSec = max(0f, h.hasteBuffSec - dt)
            val hasteMul = if (h.hasteBuffSec > 0f) 1.28f else 1f
            h.atb = (h.atb + dt * BASE_HERO_ATB_RATE * h.agi * hasteMul).coerceAtMost(1f)
        }

        // Auto-battle AI picks optimal skill/ult for ready heroes
        if (autoBattle) {
            runAutoHeroDecisions()
        }

        // Update enemies & enemy ATB attacks
        for (e in enemies) {
            if (e.hp <= 0) continue
            e.hitFlashSec = max(0f, e.hitFlashSec - dt)
            e.attackAnimSec = max(0f, e.attackAnimSec - dt)
            e.defDownSec = max(0f, e.defDownSec - dt)
            e.slowSec = max(0f, e.slowSec - dt)
            val slowMul = if (e.slowSec > 0f) 0.68f else 1f
            e.atb = (e.atb + dt * BASE_ENEMY_ATB_RATE * e.agi * slowMul).coerceAtMost(1f)
            if (e.atb >= 1f) {
                e.atb = 0f
                executeEnemyTurn(e)
            }
        }

        checkWaveOrBattleEnd()
        return frameSounds.toList()
    }

    private fun runAutoHeroDecisions() {
        for (h in frontline) {
            if (h == null || h.hp <= 0) continue
            if (autoUlt && h.superGauge >= PartyBattleCatalog.SUPER_MAX) {
                triggerAction(h.slotIndex, PartyActionSlot.Ultimate)
                return // cut-in started
            }
            if (h.atb >= 1f) {
                val needHeal = frontline.any { it != null && it.hp > 0 && it.hp < it.maxHp * 0.65f }
                val action = when {
                    h.skill2Cd <= 0f && (h.spec.skill2.effect != PartySkillEffect.PartyHeal || needHeal) -> PartyActionSlot.Skill2
                    h.skill1Cd <= 0f -> PartyActionSlot.Skill1
                    else -> PartyActionSlot.Basic
                }
                triggerAction(h.slotIndex, action)
            }
        }
    }

    private fun executeHeroSkill(hero: HeroState, skill: PartySkillDef, isUltimate: Boolean) {
        hero.attackAnimSec = HERO_ATTACK_ANIM_SEC
        if (!isUltimate) {
            val gain = skill.superGain * (1f + hero.superBonusPct / 100f)
            hero.superGauge = (hero.superGauge + gain).coerceAtMost(PartyBattleCatalog.SUPER_MAX)
        }
        applyHeroEffect(hero, skill, skill.effect, isUltimate)
        skill.secondaryEffect?.let { applyHeroEffect(hero, skill, it, isUltimate) }
    }

    private fun applyHeroEffect(
        hero: HeroState,
        skill: PartySkillDef,
        effect: PartySkillEffect,
        isUltimate: Boolean,
    ) {
        val atkMul = if (hero.atkBuffSec > 0f) 1.32f else 1f
        when (effect) {
            PartySkillEffect.SingleAttack -> {
                val target = resolvePrimaryTarget() ?: return
                addVfx(vfxKindForElement(skill.element), isHeroSide = false, slotIndex = target.slotIndex, isAoe = false, isUltimate = isUltimate)
                dealDamageToEnemy(hero, target, skill.element, skill.powerMultiplier * atkMul, isUltimate)
            }
            PartySkillEffect.AoeAttack -> {
                val living = enemies.filter { it.hp > 0 }
                if (living.isNotEmpty()) {
                    addVfx(vfxKindForElement(skill.element), isHeroSide = false, slotIndex = 1, isAoe = true, isUltimate = isUltimate)
                }
                for (target in living) {
                    dealDamageToEnemy(hero, target, skill.element, skill.powerMultiplier * atkMul, isUltimate)
                }
            }
            PartySkillEffect.PartyHeal -> {
                addVfx(PartyVfxKind.Heal, isHeroSide = true, slotIndex = 1, isAoe = true, isUltimate = isUltimate)
                val healMul = 1f + hero.healBonusPct / 100f
                val healAmt = max(18, (hero.atk * skill.powerMultiplier.coerceAtLeast(0.5f) * 2.2f * healMul).roundToInt())
                for (ally in frontline) {
                    if (ally == null || ally.hp <= 0) continue
                    val before = ally.hp
                    ally.hp = (ally.hp + healAmt).coerceAtMost(ally.maxHp)
                    val actual = ally.hp - before
                    if (actual > 0) {
                        addFloatText("+$actual", isHeroSide = true, slotIndex = ally.slotIndex, colorArgb = 0xFF7BE8B4L, isBig = isUltimate)
                    }
                }
                frameSounds.add(PartySoundEvent.Heal)
            }
            PartySkillEffect.PartyAtkUp -> {
                addVfx(PartyVfxKind.Light, isHeroSide = true, slotIndex = 1, isAoe = true, isUltimate = isUltimate)
                for (ally in frontline) {
                    if (ally != null && ally.hp > 0) {
                        ally.atkBuffSec = max(ally.atkBuffSec, 12f)
                        ally.hasteBuffSec = max(ally.hasteBuffSec, 8f)
                        addFloatText("ATK↑", isHeroSide = true, slotIndex = ally.slotIndex, colorArgb = 0xFFFFB86CL)
                    }
                }
                frameSounds.add(PartySoundEvent.Buff)
            }
            PartySkillEffect.PartyDefUp -> {
                addVfx(PartyVfxKind.Ice, isHeroSide = true, slotIndex = 1, isAoe = true, isUltimate = isUltimate)
                for (ally in frontline) {
                    if (ally != null && ally.hp > 0) {
                        ally.defBuffSec = max(ally.defBuffSec, 12f)
                        addFloatText("DEF↑", isHeroSide = true, slotIndex = ally.slotIndex, colorArgb = 0xFF63B8FFL)
                    }
                }
                frameSounds.add(PartySoundEvent.Buff)
            }
            PartySkillEffect.SelfFocus -> {
                hero.atkBuffSec = max(hero.atkBuffSec, 14f)
                hero.hasteBuffSec = max(hero.hasteBuffSec, 10f)
                addFloatText("FOCUS!", isHeroSide = true, slotIndex = hero.slotIndex, colorArgb = 0xFFFF8A3DL)
                frameSounds.add(PartySoundEvent.Buff)
            }
            PartySkillEffect.EnemyDefDown -> {
                val targets = if (skill.effect == PartySkillEffect.AoeAttack) enemies.filter { it.hp > 0 } else listOfNotNull(resolvePrimaryTarget())
                for (t in targets) {
                    t.defDownSec = max(t.defDownSec, 12f)
                    addFloatText("DEF↓", isHeroSide = false, slotIndex = t.slotIndex, colorArgb = 0xFFB975FFL)
                }
            }
            PartySkillEffect.EnemySlow -> {
                val targets = if (skill.effect == PartySkillEffect.AoeAttack) enemies.filter { it.hp > 0 } else listOfNotNull(resolvePrimaryTarget())
                for (t in targets) {
                    t.slowSec = max(t.slowSec, 10f)
                    addFloatText("SLOW", isHeroSide = false, slotIndex = t.slotIndex, colorArgb = 0xFF63B8FFL)
                }
            }
        }
    }

    private fun dealDamageToEnemy(
        hero: HeroState,
        target: EnemyState,
        element: Element,
        multiplier: Float,
        isUltimate: Boolean,
    ) {
        val elemMul = PartyBattleCatalog.elementalMultiplier(element, stage.weakness, stage.resistance)
        val effDef = if (target.defDownSec > 0f) target.def * 0.62f else target.def.toFloat()
        val variance = 0.94f + nextFloat() * 0.12f
        val raw = (hero.atk * multiplier * 1.45f - effDef * 0.55f).coerceAtLeast(hero.atk * 0.35f)
        val dmg = max(4, (raw * elemMul * variance).roundToInt())

        totalDamageDealt += dmg
        target.hitFlashSec = 0.18f
        if (stage.mode == PartyBattleMode.StageWaves) {
            target.hp = max(0, target.hp - dmg)
        } else {
            // Arena boss has effectively endless HP so the player keeps pushing max damage for 60s.
            target.hp = (target.hp - dmg).coerceAtLeast(1)
        }
        val label = when {
            elemMul > 1.2f -> "$dmg WEAK!"
            elemMul < 0.9f -> "$dmg"
            else -> "$dmg"
        }
        val color = if (elemMul > 1.2f) 0xFFFFE66DL else elementColorArgb(element)
        addFloatText(label, isHeroSide = false, slotIndex = target.slotIndex, colorArgb = color, isBig = isUltimate || elemMul > 1.2f)
        frameSounds.add(if (elemMul > 1.2f) PartySoundEvent.WeakHit else PartySoundEvent.Hit)
    }

    private fun executeEnemyTurn(enemy: EnemyState) {
        enemy.attackAnimSec = 0.28f
        val aliveHeroes = frontline.filterNotNull().filter { it.hp > 0 }
        if (aliveHeroes.isEmpty()) return

        val isBossUlt = enemy.isBoss && enemy.bossSuperGauge >= 100f
        if (enemy.isBoss) {
            if (isBossUlt) {
                enemy.bossSuperGauge = 0f
                screenShake = max(screenShake, 0.55f)
            } else {
                enemy.bossSuperGauge = (enemy.bossSuperGauge + 34f).coerceAtMost(100f)
            }
        }

        val targets = if (isBossUlt) aliveHeroes else listOf(aliveHeroes[nextInt(0, aliveHeroes.lastIndex)])
        val atkScale = if (isBossUlt) 1.30f else 1.0f
        for (h in targets) {
            val defMul = if (h.defBuffSec > 0f) 1.38f else 1f
            val raw = (enemy.atk * atkScale * 1.25f - h.def * defMul * 0.55f).coerceAtLeast(enemy.atk * 0.25f)
            val dmg = max(3, (raw * (0.92f + nextFloat() * 0.16f)).roundToInt())
            h.hp = max(0, h.hp - dmg)
            h.hitFlashSec = 0.20f
            h.superGauge = (h.superGauge + 12f).coerceAtMost(PartyBattleCatalog.SUPER_MAX)
            addFloatText("-$dmg", isHeroSide = true, slotIndex = h.slotIndex, colorArgb = 0xFFFF6B81L, isBig = isBossUlt)
            if (h.hp <= 0) {
                deaths += 1
                trySubstituteReserve(h.slotIndex)
            }
        }
        frameSounds.add(PartySoundEvent.Hit)
    }

    private fun trySubstituteReserve(slotIndex: Int) {
        val nextCharId = reserveQueue.removeFirstOrNull() ?: return
        frontline[slotIndex] = createHeroState(slotIndex = slotIndex, characterId = nextCharId, initialAtb = 0.35f)
        addFloatText("SUB IN!", isHeroSide = true, slotIndex = slotIndex, colorArgb = 0xFFA6E3FFL, isBig = true)
        frameSounds.add(PartySoundEvent.HeroSubIn)
    }

    private fun checkWaveOrBattleEnd() {
        val anyHeroAlive = frontline.any { it != null && it.hp > 0 }
        if (!anyHeroAlive) {
            phase = if (stage.mode == PartyBattleMode.DamageArena) PartyBattlePhase.ArenaComplete else PartyBattlePhase.Defeat
            frameSounds.add(if (phase == PartyBattlePhase.ArenaComplete) PartySoundEvent.Victory else PartySoundEvent.Defeat)
            return
        }

        if (stage.mode == PartyBattleMode.DamageArena) {
            if (timeRemainingSec <= 0f) {
                phase = PartyBattlePhase.ArenaComplete
                frameSounds.add(PartySoundEvent.Victory)
            }
            return
        }

        // StageWaves mode
        val anyEnemyAlive = enemies.any { it.hp > 0 }
        if (!anyEnemyAlive) {
            if (waveIndex + 1 < waves.size) {
                spawnWave(waveIndex + 1)
                frameSounds.add(PartySoundEvent.WaveClear)
            } else {
                phase = PartyBattlePhase.Victory
                frameSounds.add(PartySoundEvent.Victory)
            }
            return
        }

        // Re-select living enemy if current target died
        if (enemies.none { it.id == selectedEnemyId && it.hp > 0 }) {
            selectedEnemyId = enemies.firstOrNull { it.hp > 0 }?.id
        }

        if (timeRemainingSec <= 0f) {
            phase = PartyBattlePhase.Defeat
            frameSounds.add(PartySoundEvent.Defeat)
        }
    }

    private fun resolvePrimaryTarget(): EnemyState? {
        val selected = enemies.firstOrNull { it.id == selectedEnemyId && it.hp > 0 }
        if (selected != null) return selected
        val first = enemies.firstOrNull { it.hp > 0 }
        selectedEnemyId = first?.id
        return first
    }

    private fun addFloatText(text: String, isHeroSide: Boolean, slotIndex: Int, colorArgb: Long, isBig: Boolean = false) {
        if (floatTexts.size >= 24) floatTexts.removeAt(0)
        floatTexts.add(
            FloatTextState(
                id = nextId++,
                text = text,
                isHeroSide = isHeroSide,
                slotIndex = slotIndex,
                colorArgb = colorArgb,
                isBig = isBig,
            ),
        )
    }

    private fun vfxKindForElement(element: Element): PartyVfxKind = when (element) {
        Element.Fire -> PartyVfxKind.Fire
        Element.Water -> PartyVfxKind.Ice
        Element.Light -> PartyVfxKind.Light
        Element.Dark -> PartyVfxKind.Dark
        Element.Wind, Element.Earth, Element.None -> PartyVfxKind.Slash
    }

    private fun addVfx(kind: PartyVfxKind, isHeroSide: Boolean, slotIndex: Int, isAoe: Boolean, isUltimate: Boolean) {
        if (vfxStates.size >= 16) vfxStates.removeAt(0)
        vfxStates.add(
            VfxState(
                id = nextId++,
                kind = kind,
                isHeroSide = isHeroSide,
                slotIndex = slotIndex,
                isAoe = isAoe,
                duration = if (isUltimate) 0.72f else 0.44f,
                isUltimate = isUltimate,
            ),
        )
    }

    private fun updateFloatTexts(dt: Float) {
        var i = floatTexts.lastIndex
        while (i >= 0) {
            val ft = floatTexts[i]
            ft.age += dt
            if (ft.age >= ft.duration) floatTexts.removeAt(i)
            i -= 1
        }
        var j = vfxStates.lastIndex
        while (j >= 0) {
            val v = vfxStates[j]
            v.age += dt
            if (v.age >= v.duration) vfxStates.removeAt(j)
            j -= 1
        }
    }

    /** Produces the final reward & rating summary for settlement in [su.neit.vaiwu.PetViewModel]. */
    fun buildResult(): PartyBattleResult {
        if (stage.mode == PartyBattleMode.DamageArena) {
            val rank = PartyBattleCatalog.arenaRankForDamage(totalDamageDealt, heroLevel)
            val rankBonus = when (rank) {
                ArenaRank.C -> 10
                ArenaRank.B -> 18
                ArenaRank.A -> 28
                ArenaRank.S -> 42
                ArenaRank.SS -> 60
            }
            val coins = rankBonus + (totalDamageDealt / 120).coerceAtMost(40)
            val xp = 18 + rank.ordinal * 12 + heroLevel * 3
            return PartyBattleResult(
                stage = stage,
                mode = stage.mode,
                victory = true,
                stars = (rank.ordinal + 1).coerceAtMost(3),
                arenaRank = rank,
                totalDamageDealt = totalDamageDealt,
                coinsEarned = coins,
                xpEarned = xp,
                elapsedSec = elapsedSec,
            )
        }

        val won = phase == PartyBattlePhase.Victory
        val stars = when {
            !won -> 0
            deaths == 0 -> 3
            deaths == 1 -> 2
            else -> 1
        }
        val stageTier = when (stage) {
            PartyStageKind.RuinsExpedition -> 1
            PartyStageKind.ForestAmbush -> 2
            PartyStageKind.DragonLair -> 3
            else -> 1
        }
        val coins = if (won) 18 + stageTier * 12 + stars * 6 else 5
        val xp = if (won) 24 + stageTier * 14 + heroLevel * 4 else 8
        return PartyBattleResult(
            stage = stage,
            mode = stage.mode,
            victory = won,
            stars = stars,
            arenaRank = null,
            totalDamageDealt = totalDamageDealt,
            coinsEarned = coins,
            xpEarned = xp,
            elapsedSec = elapsedSec,
        )
    }

    fun snapshot(): PartyBattleSnapshot = PartyBattleSnapshot(
        stage = stage,
        mode = stage.mode,
        phase = phase,
        timeRemainingSec = timeRemainingSec,
        elapsedSec = elapsedSec,
        waveIndex = waveIndex,
        totalWaves = waves.size,
        totalDamageDealt = totalDamageDealt,
        deaths = deaths,
        frontline = frontline.mapIndexedNotNull { idx, h ->
            h?.let {
                PartyHeroView(
                    slotIndex = idx,
                    characterId = it.spec.characterId,
                    slug = it.spec.slug,
                    element = it.spec.element,
                    hp = it.hp,
                    maxHp = it.maxHp,
                    atb = it.atb,
                    superGauge = it.superGauge,
                    skill1Cd = it.skill1Cd,
                    skill1MaxCd = it.spec.skill1.cooldownSec,
                    skill2Cd = it.skill2Cd,
                    skill2MaxCd = it.spec.skill2.cooldownSec,
                    atkBuffSec = it.atkBuffSec,
                    defBuffSec = it.defBuffSec,
                    hasteBuffSec = it.hasteBuffSec,
                    hitFlash = it.hitFlashSec > 0f,
                    attackAnim = it.attackAnimSec,
                    alive = it.hp > 0,
                )
            }
        },
        reserveIds = reserveQueue.toList(),
        enemies = enemies.filter { it.hp > 0 }.map { e ->
            PartyEnemyView(
                id = e.id,
                slotIndex = e.slotIndex,
                kind = e.kind,
                isBoss = e.isBoss,
                hp = e.hp,
                maxHp = e.maxHp,
                atb = e.atb,
                bossSuperGauge = e.bossSuperGauge,
                weakness = stage.weakness,
                defDownSec = e.defDownSec,
                slowSec = e.slowSec,
                hitFlash = e.hitFlashSec > 0f,
                attackAnim = e.attackAnimSec,
            )
        },
        selectedEnemyId = selectedEnemyId,
        activeHeroSlot = readyHeroSlot(),
        autoBattle = autoBattle,
        autoUlt = autoUlt,
        speedMultiplier = speedMultiplier,
        cutIn = activeCutIn?.let {
            PartyCutInView(
                characterId = it.characterId,
                slug = it.slug,
                skillNameRes = it.skill.nameRes,
                element = it.skill.element,
                progress = (it.elapsed / it.duration).coerceIn(0f, 1f),
            )
        },
        floatTexts = floatTexts.map {
            PartyFloatText(
                id = it.id,
                text = it.text,
                isHeroSide = it.isHeroSide,
                slotIndex = it.slotIndex,
                colorArgb = it.colorArgb,
                progress = (it.age / it.duration).coerceIn(0f, 1f),
                isBig = it.isBig,
            )
        },
        vfxList = vfxStates.map {
            PartyVfxView(
                id = it.id,
                kind = it.kind,
                isHeroSide = it.isHeroSide,
                slotIndex = it.slotIndex,
                isAoe = it.isAoe,
                progress = (it.age / it.duration).coerceIn(0f, 1f),
                isUltimate = it.isUltimate,
            )
        },
        screenShake = screenShake,
    )

    private fun nextFloat(): Float {
        val (u, next) = rng.nextDouble()
        rng = next
        return u.toFloat()
    }

    private fun nextInt(minInclusive: Int, maxInclusive: Int): Int {
        val (v, next) = rng.nextInt(minInclusive, maxInclusive)
        rng = next
        return v
    }

    companion object {
        private const val MAX_DT_SEC = 0.05f
        private const val BASE_HERO_ATB_RATE = 0.28f
        private const val BASE_ENEMY_ATB_RATE = 0.21f
        private const val CUT_IN_DURATION_SEC = 0.90f
        const val HERO_ATTACK_ANIM_SEC = 0.62f
    }
}
