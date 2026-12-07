package su.neit.vaiwu.survival

import su.neit.vaiwu.combat.Element
import su.neit.vaiwu.combat.HeroBuild
import su.neit.vaiwu.combat.SeededRng
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure-Kotlin real-time Survival mode simulation engine.
 *
 * Keeps all physics, auto-weapons, wave spawning, pickups, upgrades, and RPG
 * stat scaling decoupled from Android and Compose so it runs at 60 FPS and is
 * fully deterministic under JVM unit tests.
 */
class SurvivalEngine(
    val hero: HeroBuild,
    seed: Long = 1L,
    val mode: SurvivalMode = SurvivalMode.Classic,
    val mapKind: SurvivalMapKind = SurvivalMapKind.StoneRuins,
    val targetDurationSec: Float = mode.targetDurationSec,
) {
    private data class EnemyState(
        val id: Int,
        val kind: SurvivalEnemyKind,
        var x: Float,
        var y: Float,
        var facingLeft: Boolean,
        var hp: Int,
        val maxHp: Int,
        val radius: Float,
        val speed: Float,
        val touchDamage: Int,
        val xpValue: Int,
        val goldChance: Float,
        val ignoresObstacles: Boolean,
        val rangedShooter: Boolean,
        val rangedBurstCount: Int,
        val lunger: Boolean,
        val explodesOnProximity: Boolean,
        val dropsLargeXp: Boolean,
        val bonusSupportDropChance: Float,
        val stationary: Boolean,
        val isElite: Boolean,
        val isBoss: Boolean,
        var hitFlashTimer: Float = 0f,
        var slowTimer: Float = 0f,
        var stunTimer: Float = 0f,
        var attackCooldown: Float = 2.2f,
        var lungeTimer: Float = 0f,
        var lungeVx: Float = 0f,
        var lungeVy: Float = 0f,
        var orbitalHitCooldown: Float = 0f,
        var telegraphActive: Boolean = false,
        var telegraphTimer: Float = 0f,
        var telegraphX: Float = 0f,
        var telegraphY: Float = 0f,
        var telegraphRadius: Float = 0f,
        var bossPatternIndex: Int = 0,
        var bossEnraged: Boolean = false,
    )

    private data class ProjectileState(
        val id: Int,
        val fromPlayer: Boolean,
        val element: Element,
        var x: Float,
        var y: Float,
        val vx: Float,
        val vy: Float,
        val radius: Float,
        val damage: Int,
        val isCrit: Boolean,
        var pierceLeft: Int,
        var lifeLeft: Float,
        val hitEnemyIds: HashSet<Int> = HashSet(4),
    )

    private data class PickupState(
        val id: Int,
        var kind: SurvivalPickupKind,
        var x: Float,
        var y: Float,
        var value: Int,
        var magnetized: Boolean = false,
    )

    private data class EffectState(
        val id: Int,
        val kind: SurvivalEffectKind,
        var x: Float,
        var y: Float,
        val targetX: Float = x,
        val targetY: Float = y,
        val radius: Float = 0f,
        val angleRad: Float = 0f,
        val element: Element = Element.None,
        val value: Int = 0,
        val isCrit: Boolean = false,
        var age: Float = 0f,
        val duration: Float = 0.35f,
    )

    private val worldSeed: Long = seed
    private var rng = SeededRng.fromSeed(seed)
    private var nextEntityId = 1

    private var phase: SurvivalPhase = SurvivalPhase.Running
    private var elapsedSec: Float = 0f

    // Player state
    private var playerX: Float = 0f
    private var playerY: Float = 0f
    private var aimX: Float = 1f
    private var aimY: Float = 0f
    private var facingLeft: Boolean = false
    private var isMoving: Boolean = false
    private var walkCycleSec: Float = 0f

    private var maxHp: Int = hero.maxHp.coerceAtLeast(20)
    private var hp: Int = hero.hp.coerceIn(max(1, maxHp / 2), maxHp)
    private var hpPotions: Int = hero.hpPotions.coerceAtLeast(0)
    private var iFramesTimer: Float = 0f
    private var hurtFlashTimer: Float = 0f
    private var speedBoostTimer: Float = 0f
    private var regenAccumulator: Float = 0f

    // Run progression
    private var runLevel: Int = 1
    private var runXp: Int = 0
    private var runXpNext: Int = SurvivalCatalog.xpRequiredForLevel(1)
    private var kills: Int = 0
    private var coinsCollected: Int = 0
    private var bonusPetXp: Int = 0

    // Active skill
    private val activeSkill: HeroActiveSkillKind = SurvivalCatalog.activeSkillForCharacter(hero.characterId)
    private var skillCooldownRemaining: Float = 0f

    // Weapons & passives
    private val weapons = mutableListOf(
        SurvivalWeaponSlot(
            kind = SurvivalCatalog.startingWeaponForEquip(hero.weaponId),
            level = 1,
            cooldownRemaining = 0.25f,
        ),
    )
    private val passives = mutableListOf<SurvivalPassiveSlot>()
    private var pendingUpgrades: List<SurvivalUpgradeOption> = emptyList()
    private var orbitalAngleRad: Float = 0f
    private var evolutionsUnlocked: Int = 0
    private var infernoHealTick: Int = 0

    // Wave milestones
    private var spawnTimer: Float = 0.4f
    private var mimicSpawned: Boolean = false
    private var automatonSpawned: Boolean = false
    private var bossSpawned: Boolean = false

    // World entities
    private val enemies = ArrayList<EnemyState>(64)
    private val projectiles = ArrayList<ProjectileState>(64)
    private val pickups = ArrayList<PickupState>(96)
    private val effects = ArrayList<EffectState>(48)
    private val spatialGrid = SurvivalSpatialGrid(96f)
    private val chunkObstacleCache = HashMap<Long, List<SurvivalObstacle>>(32)
    private var visibleObstacles: List<SurvivalObstacle> = emptyList()

    private var screenShake: Float = 0f
    private var cachedResult: SurvivalResult? = null
    private val frameSounds = ArrayList<SurvivalSoundEvent>(8)

    val currentPhase: SurvivalPhase get() = phase

    /** Advances the simulation by [rawDtSec] seconds with normalized touch joystick vector. */
    fun step(
        rawDtSec: Float,
        inputX: Float,
        inputY: Float,
        viewHalfWidth: Float = 260f,
        viewHalfHeight: Float = 420f,
    ): List<SurvivalSoundEvent> {
        frameSounds.clear()
        val dt = rawDtSec.coerceIn(0f, MAX_DT_SEC)
        if (dt <= 0f || phase != SurvivalPhase.Running) {
            updateVisibleObstacles(viewHalfWidth, viewHalfHeight)
            return emptyList()
        }

        elapsedSec += dt
        iFramesTimer = max(0f, iFramesTimer - dt)
        hurtFlashTimer = max(0f, hurtFlashTimer - dt)
        speedBoostTimer = max(0f, speedBoostTimer - dt)
        skillCooldownRemaining = max(0f, skillCooldownRemaining - dt)
        screenShake = max(0f, screenShake - dt * 3.5f)

        updateVisibleObstacles(viewHalfWidth, viewHalfHeight)
        updatePlayerMovement(dt, inputX, inputY)
        updatePassiveRegen(dt)
        updateSpawning(dt, viewHalfWidth, viewHalfHeight)
        rebuildSpatialGrid()
        updateWeapons(dt, viewHalfWidth, viewHalfHeight)
        updateProjectiles(dt)
        updateEnemies(dt, viewHalfWidth, viewHalfHeight)
        updatePickups(dt)
        updateEffects(dt)

        if (hp <= 0 && phase == SurvivalPhase.Running) {
            phase = SurvivalPhase.Defeat
            cachedResult = buildResult()
            frameSounds.add(SurvivalSoundEvent.Defeat)
        }

        return frameSounds.toList()
    }

    /** Triggers the heroine's signature active skill if ready. */
    fun triggerActiveSkill(): SurvivalSoundEvent? {
        if (phase != SurvivalPhase.Running || skillCooldownRemaining > 0f) return null
        val cdr = effectiveCooldownMultiplier()
        skillCooldownRemaining = (activeSkill.cooldownSec * cdr).coerceAtLeast(3f)
        val dmgMult = magicDamageMultiplier()

        when (activeSkill) {
            HeroActiveSkillKind.AoiIceWave -> {
                val radius = 190f
                val dmg = (34f * dmgMult).roundToInt()
                addRingEffect(playerX, playerY, radius, Element.Water)
                damageEnemiesInRadius(playerX, playerY, radius, dmg, slowSec = 3.2f, knockback = 60f)
            }
            HeroActiveSkillKind.HinaWindGust -> {
                val radius = 200f
                val dmg = (26f * dmgMult).roundToInt()
                speedBoostTimer = max(speedBoostTimer, 2.8f)
                addRingEffect(playerX, playerY, radius, Element.Wind)
                damageEnemiesInRadius(playerX, playerY, radius, dmg, knockback = 180f)
            }
            HeroActiveSkillKind.RinFlameBurst -> {
                val radius = 175f
                val dmg = (48f * dmgMult).roundToInt()
                addRingEffect(playerX, playerY, radius, Element.Fire)
                damageEnemiesInRadius(playerX, playerY, radius, dmg, knockback = 85f)
                screenShake = max(screenShake, 0.55f)
            }
            HeroActiveSkillKind.YukiDrain -> {
                val radius = 185f
                val dmg = (32f * dmgMult).roundToInt()
                addRingEffect(playerX, playerY, radius, Element.Water)
                val hits = damageEnemiesInRadius(playerX, playerY, radius, dmg, slowSec = 1.5f)
                if (hits > 0) {
                    val heal = max(4, (maxHp * 0.16f).roundToInt())
                    healPlayer(heal)
                }
            }
            HeroActiveSkillKind.AkaneSmokeVeil -> {
                iFramesTimer = max(iFramesTimer, 1.6f)
                speedBoostTimer = max(speedBoostTimer, 2.2f)
                dashPlayer(120f)
                addRingEffect(playerX, playerY, 130f, Element.Wind)
                damageEnemiesInRadius(playerX, playerY, 130f, (24f * dmgMult).roundToInt(), knockback = 70f)
            }
            HeroActiveSkillKind.UniHealLight -> {
                val heal = max(6, (maxHp * 0.28f).roundToInt())
                healPlayer(heal)
                val radius = 165f
                addRingEffect(playerX, playerY, radius, Element.Light)
                damageEnemiesInRadius(playerX, playerY, radius, (24f * dmgMult).roundToInt(), knockback = 130f)
            }
            HeroActiveSkillKind.KolobokEarthTremor -> {
                val radius = 195f
                val dmg = (38f * dmgMult).roundToInt()
                addRingEffect(playerX, playerY, radius, Element.Earth)
                damageEnemiesInRadius(playerX, playerY, radius, dmg, stunSec = 2.0f, knockback = 95f)
                screenShake = max(screenShake, 0.65f)
            }
            HeroActiveSkillKind.VesperShadowStep -> {
                val startX = playerX
                val startY = playerY
                dashPlayer(155f)
                iFramesTimer = max(iFramesTimer, 0.7f)
                val dmg = (40f * dmgMult).roundToInt()
                addRingEffect(startX, startY, 120f, Element.Dark)
                addRingEffect(playerX, playerY, 145f, Element.Dark)
                damageEnemiesInRadius(playerX, playerY, 145f, dmg, knockback = 80f)
            }
        }
        return SurvivalSoundEvent.Skill
    }

    /** Drinks an HP potion from the pet's RPG bag if available and HP is below max. */
    fun useHpPotion(): SurvivalSoundEvent? {
        if (phase != SurvivalPhase.Running || hpPotions <= 0 || hp >= maxHp) return null
        hpPotions -= 1
        val heal = max(6, (maxHp * SurvivalCatalog.POTION_HEAL_RATIO).roundToInt())
        healPlayer(heal)
        addRingEffect(playerX, playerY, 64f, Element.Light)
        return SurvivalSoundEvent.Potion
    }

    /** Applies one of the currently offered level-up choices and resumes the run. */
    fun chooseUpgrade(index: Int): Boolean {
        if (phase != SurvivalPhase.LevelUp) return false
        val option = pendingUpgrades.getOrNull(index) ?: return false
        when (option) {
            is SurvivalUpgradeOption.Weapon -> {
                val existingIdx = weapons.indexOfFirst { it.kind == option.kind }
                if (existingIdx >= 0) {
                    val slot = weapons[existingIdx]
                    weapons[existingIdx] = slot.copy(
                        level = (slot.level + 1).coerceAtMost(SurvivalCatalog.MAX_UPGRADE_LEVEL),
                    )
                } else if (weapons.size < SurvivalCatalog.MAX_WEAPON_SLOTS) {
                    weapons.add(SurvivalWeaponSlot(option.kind, level = 1, cooldownRemaining = 0.2f))
                }
            }
            is SurvivalUpgradeOption.Passive -> {
                val existingIdx = passives.indexOfFirst { it.kind == option.kind }
                if (existingIdx >= 0) {
                    val slot = passives[existingIdx]
                    passives[existingIdx] = slot.copy(
                        level = (slot.level + 1).coerceAtMost(SurvivalCatalog.MAX_UPGRADE_LEVEL),
                    )
                } else if (passives.size < SurvivalCatalog.MAX_PASSIVE_SLOTS) {
                    passives.add(SurvivalPassiveSlot(option.kind, level = 1))
                }
                if (option.kind == SurvivalPassiveKind.VitalHeart) {
                    val bonus = max(4, (hero.maxHp * 0.20f).roundToInt())
                    maxHp += bonus
                    hp = (hp + bonus).coerceAtMost(maxHp)
                }
            }
            is SurvivalUpgradeOption.Evolution -> {
                val existingIdx = weapons.indexOfFirst { it.kind == option.kind.weapon }
                if (existingIdx >= 0 && !weapons[existingIdx].evolved) {
                    val slot = weapons[existingIdx]
                    weapons[existingIdx] = slot.copy(
                        level = SurvivalCatalog.EVOLVED_LEVEL,
                        evolved = true,
                    )
                    evolutionsUnlocked += 1
                    addRingEffect(playerX, playerY, 150f, option.kind.element)
                    screenShake = max(screenShake, 0.4f)
                }
            }
        }
        pendingUpgrades = emptyList()
        iFramesTimer = max(iFramesTimer, POST_LEVELUP_IFRAMES_SEC)
        hurtFlashTimer = 0f
        phase = SurvivalPhase.Running
        return true
    }

    fun setPaused(paused: Boolean) {
        if (paused && phase == SurvivalPhase.Running) {
            phase = SurvivalPhase.Paused
        } else if (!paused && phase == SurvivalPhase.Paused) {
            phase = SurvivalPhase.Running
        }
    }

    /** Builds the final settlement payload for the native pet RPG layer. */
    fun buildResult(): SurvivalResult {
        val victory = phase == SurvivalPhase.Victory
        val survivalMinutes = elapsedSec / 60f
        val timeXp = (survivalMinutes * 14f).roundToInt()
        val killXp = (kills * 0.6f).roundToInt()
        val victoryBonusXp = if (victory) 35 + hero.level * 6 else 0
        val totalPetXp = (max(0, timeXp + killXp + bonusPetXp + victoryBonusXp) * mode.rewardMultiplier).roundToInt()
        val victoryBonusCoins = if (victory) 20 + hero.level * 4 else 0
        val totalCoins = ((coinsCollected + victoryBonusCoins) * mode.rewardMultiplier).roundToInt()
        return SurvivalResult(
            victory = victory,
            elapsedSec = elapsedSec,
            kills = kills,
            runLevel = runLevel,
            coinsEarned = totalCoins,
            xpEarned = totalPetXp,
            hpLeft = if (victory) hp.coerceAtLeast(1) else 0,
            potionsLeft = hpPotions,
            evolutionsUnlocked = evolutionsUnlocked,
        )
    }

    /** Creates an immutable snapshot for Compose rendering and HUD updates. */
    fun snapshot(): SurvivalSnapshot {
        val activeBoss = enemies.firstOrNull { it.isBoss }
        val fireAura = weapons.firstOrNull { it.kind == SurvivalWeaponKind.FireAura }
        val fireAuraRadius = if (fireAura != null) {
            78f + (fireAura.level.coerceAtMost(SurvivalCatalog.MAX_UPGRADE_LEVEL) - 1) * 14f +
                if (fireAura.evolved) 32f else 0f
        } else {
            0f
        }
        val activeEvolutions = weapons.filter { it.evolved }.map { SurvivalCatalog.evolutionForWeapon(it.kind) }
        return SurvivalSnapshot(
            phase = phase,
            mode = mode,
            mapKind = mapKind,
            worldSeed = worldSeed,
            characterId = hero.characterId,
            petName = hero.customName,
            elapsedSec = elapsedSec,
            targetDurationSec = targetDurationSec,
            playerX = playerX,
            playerY = playerY,
            facingLeft = facingLeft,
            isMoving = isMoving,
            walkCycleSec = walkCycleSec,
            hp = hp,
            maxHp = maxHp,
            hpPotions = hpPotions,
            hurtFlash = hurtFlashTimer > 0f,
            invulnerable = iFramesTimer > 0f,
            speedBoostActive = speedBoostTimer > 0f,
            runLevel = runLevel,
            runXp = runXp,
            runXpNext = runXpNext,
            kills = kills,
            coinsCollected = coinsCollected,
            activeSkill = activeSkill,
            skillCooldownRemaining = skillCooldownRemaining,
            skillCooldownTotal = (activeSkill.cooldownSec * effectiveCooldownMultiplier()).coerceAtLeast(3f),
            weapons = weapons.toList(),
            passives = passives.toList(),
            activeEvolutions = activeEvolutions,
            pendingUpgrades = pendingUpgrades,
            bossHp = activeBoss?.hp,
            bossMaxHp = activeBoss?.maxHp,
            bossKind = activeBoss?.kind,
            fireAuraRadius = fireAuraRadius,
            screenShake = screenShake,
            enemies = enemies.map {
                SurvivalEnemyView(
                    id = it.id,
                    kind = it.kind,
                    x = it.x,
                    y = it.y,
                    facingLeft = it.facingLeft,
                    hp = it.hp,
                    maxHp = it.maxHp,
                    radius = it.radius,
                    isElite = it.isElite,
                    isBoss = it.isBoss,
                    hitFlash = it.hitFlashTimer > 0f,
                    slowed = it.slowTimer > 0f,
                    stunned = it.stunTimer > 0f,
                    telegraphArmed = it.telegraphActive,
                )
            },
            projectiles = projectiles.map {
                SurvivalProjectileView(
                    id = it.id,
                    fromPlayer = it.fromPlayer,
                    element = it.element,
                    x = it.x,
                    y = it.y,
                    vx = it.vx,
                    vy = it.vy,
                    radius = it.radius,
                )
            },
            orbitals = currentOrbitals(),
            pickups = pickups.map {
                SurvivalPickupView(
                    id = it.id,
                    kind = it.kind,
                    x = it.x,
                    y = it.y,
                    value = it.value,
                )
            },
            obstacles = visibleObstacles,
            effects = effects.map {
                SurvivalEffectView(
                    id = it.id,
                    kind = it.kind,
                    x = it.x,
                    y = it.y,
                    targetX = it.targetX,
                    targetY = it.targetY,
                    radius = it.radius,
                    angleRad = it.angleRad,
                    element = it.element,
                    value = it.value,
                    isCrit = it.isCrit,
                    progress = (it.age / it.duration).coerceIn(0f, 1f),
                )
            },
            result = cachedResult,
        )
    }

    // --- Derived RPG & passive modifiers ---

    private fun passiveLevel(kind: SurvivalPassiveKind): Int =
        passives.firstOrNull { it.kind == kind }?.level ?: 0

    private fun effectivePlayerSpeed(): Float {
        val agiBonus = (hero.agility * 0.015f).coerceAtMost(0.35f)
        val bootsBonus = passiveLevel(SurvivalPassiveKind.SwiftBoots) * 0.12f
        val boost = if (speedBoostTimer > 0f) 0.35f else 0f
        return SurvivalCatalog.BASE_PLAYER_SPEED * (1f + agiBonus + bootsBonus + boost)
    }

    private fun effectiveCooldownMultiplier(): Float {
        val agiCdr = (hero.agility / 2) * 0.01f
        val hasteCdr = passiveLevel(SurvivalPassiveKind.Haste) * 0.10f
        return (1f - agiCdr - hasteCdr).coerceIn(0.45f, 1f)
    }

    private fun effectivePickupRadius(): Float =
        SurvivalCatalog.BASE_PICKUP_RADIUS * (1f + passiveLevel(SurvivalPassiveKind.SoulMagnet) * 0.35f)

    private fun bonusProjectiles(): Int = passiveLevel(SurvivalPassiveKind.Multishot)

    private fun physicalDamageMultiplier(): Float {
        val strBonus = 1f + hero.strength * 0.04f
        val equipBonus = SurvivalCatalog.equipWeaponDamageBonus(hero.weaponId)
        val powerBonus = 1f + passiveLevel(SurvivalPassiveKind.ElementalPower) * 0.18f
        return strBonus * equipBonus * powerBonus
    }

    private fun magicDamageMultiplier(): Float {
        val magBonus = 1f + hero.magic * 0.04f
        val equipBonus = SurvivalCatalog.equipWeaponDamageBonus(hero.weaponId)
        val powerBonus = 1f + passiveLevel(SurvivalPassiveKind.ElementalPower) * 0.18f
        return magBonus * equipBonus * powerBonus
    }

    private fun critChance(): Float = (0.05f + hero.luck * 0.012f).coerceAtMost(0.45f)

    private fun armorReduction(): Int = hero.armorBonus + hero.vitality / 3

    // --- Simulation subsystems ---

    private fun updatePlayerMovement(dt: Float, inputX: Float, inputY: Float) {
        val len = hypot(inputX, inputY)
        if (len > 0.05f) {
            val nx = inputX / max(1f, len)
            val ny = inputY / max(1f, len)
            val speed = effectivePlayerSpeed()
            playerX += nx * speed * dt
            playerY += ny * speed * dt
            aimX = nx / hypot(nx, ny).coerceAtLeast(0.001f)
            aimY = ny / hypot(nx, ny).coerceAtLeast(0.001f)
            if (nx < -0.1f) facingLeft = true
            if (nx > 0.1f) facingLeft = false
            isMoving = true
            walkCycleSec += dt
        } else {
            isMoving = false
        }
        resolveObstacleCollisions(
            x = playerX,
            y = playerY,
            radius = SurvivalCatalog.PLAYER_RADIUS,
        ) { rx, ry ->
            playerX = rx
            playerY = ry
        }
    }

    private fun dashPlayer(distance: Float) {
        val steps = 4
        val stepDist = distance / steps
        for (i in 0 until steps) {
            playerX += aimX * stepDist
            playerY += aimY * stepDist
            resolveObstacleCollisions(playerX, playerY, SurvivalCatalog.PLAYER_RADIUS) { rx, ry ->
                playerX = rx
                playerY = ry
            }
        }
    }

    private fun updatePassiveRegen(dt: Float) {
        val heartLvl = passiveLevel(SurvivalPassiveKind.VitalHeart)
        if (heartLvl <= 0 || hp >= maxHp) return
        regenAccumulator += dt * heartLvl
        if (regenAccumulator >= 3f) {
            val heal = regenAccumulator.toInt() / 3
            regenAccumulator -= heal * 3f
            hp = (hp + heal).coerceAtMost(maxHp)
        }
    }

    private fun updateVisibleObstacles(viewHalfWidth: Float, viewHalfHeight: Float) {
        val pad = 220f
        val minCx = floor((playerX - viewHalfWidth - pad) / SurvivalCatalog.CHUNK_SIZE).toInt()
        val maxCx = floor((playerX + viewHalfWidth + pad) / SurvivalCatalog.CHUNK_SIZE).toInt()
        val minCy = floor((playerY - viewHalfHeight - pad) / SurvivalCatalog.CHUNK_SIZE).toInt()
        val maxCy = floor((playerY + viewHalfHeight + pad) / SurvivalCatalog.CHUNK_SIZE).toInt()
        val collected = ArrayList<SurvivalObstacle>(16)
        for (cy in minCy..maxCy) {
            for (cx in minCx..maxCx) {
                val key = (cx.toLong() shl 32) or (cy.toLong() and 0xFFFFFFFFL)
                val chunkList = chunkObstacleCache.getOrPut(key) {
                    SurvivalCatalog.obstaclesInChunk(cx, cy, worldSeed, mapKind)
                }
                collected.addAll(chunkList)
            }
        }
        if (chunkObstacleCache.size > 96) {
            chunkObstacleCache.clear()
        }
        visibleObstacles = collected
    }

    private inline fun resolveObstacleCollisions(
        x: Float,
        y: Float,
        radius: Float,
        apply: (Float, Float) -> Unit,
    ) {
        var rx = x
        var ry = y
        for (i in 0 until visibleObstacles.size) {
            val obs = visibleObstacles[i]
            val dx = rx - obs.x
            val dy = ry - obs.y
            val minDist = radius + obs.radius
            val distSq = dx * dx + dy * dy
            if (distSq < minDist * minDist) {
                val dist = hypot(dx, dy).coerceAtLeast(0.001f)
                val push = minDist - dist
                rx += (dx / dist) * push
                ry += (dy / dist) * push
            }
        }
        // Solid labyrinth wall AABB collisions (smooth sliding along stone corridors)
        if (mapKind.hasLabyrinthWalls) {
            val baseCx = (rx / SurvivalCatalog.MAZE_CELL_SIZE).roundToInt()
            val baseCy = (ry / SurvivalCatalog.MAZE_CELL_SIZE).roundToInt()
            val half = SurvivalCatalog.MAZE_WALL_HALF
            for (cy in (baseCy - 1)..(baseCy + 1)) {
                for (cx in (baseCx - 1)..(baseCx + 1)) {
                    if (!SurvivalCatalog.isLabyrinthWallCell(cx, cy, worldSeed)) continue
                    val wx = cx * SurvivalCatalog.MAZE_CELL_SIZE
                    val wy = cy * SurvivalCatalog.MAZE_CELL_SIZE
                    val closestX = rx.coerceIn(wx - half, wx + half)
                    val closestY = ry.coerceIn(wy - half, wy + half)
                    val dx = rx - closestX
                    val dy = ry - closestY
                    val dSq = dx * dx + dy * dy
                    if (dSq < radius * radius) {
                        if (dSq > 0.0001f) {
                            val d = hypot(dx, dy)
                            val push = radius - d
                            rx += (dx / d) * push
                            ry += (dy / d) * push
                        } else {
                            // Inside box center fallback: push along shallowest axis
                            val penX = (half + radius) - kotlin.math.abs(rx - wx)
                            val penY = (half + radius) - kotlin.math.abs(ry - wy)
                            if (penX < penY) {
                                rx += if (rx >= wx) penX else -penX
                            } else {
                                ry += if (ry >= wy) penY else -penY
                            }
                        }
                    }
                }
            }
        }

        // Impassable river water outside wooden bridges (TwilightForest)
        if (mapKind.hasRiver && !SurvivalCatalog.isOnRiverBridge(ry)) {
            val riverX = SurvivalCatalog.nearestRiverCenterX(rx, ry, worldSeed)
            val minClear = SurvivalCatalog.RIVER_HALF_WIDTH + radius
            val dx = rx - riverX
            if (kotlin.math.abs(dx) < minClear) {
                rx = if (dx >= 0f) riverX + minClear else riverX - minClear
            }
        }
        apply(rx, ry)
    }

    private fun updateSpawning(dt: Float, viewHalfWidth: Float, viewHalfHeight: Float) {
        val spawnRingMin = hypot(viewHalfWidth, viewHalfHeight) + 70f
        val spawnRingMax = spawnRingMin + 90f

        // Scheduled milestone spawns
        if (!mimicSpawned && elapsedSec >= SurvivalCatalog.ELITE_MIMIC_TIME_SEC) {
            mimicSpawned = true
            spawnEnemyAtRing(SurvivalEnemyKind.Mimic, spawnRingMin, spawnRingMax, isElite = true, isBoss = false)
            frameSounds.add(SurvivalSoundEvent.BossSpawn)
        }
        if (!automatonSpawned && elapsedSec >= SurvivalCatalog.MINIBOSS_AUTOMATON_TIME_SEC) {
            automatonSpawned = true
            spawnEnemyAtRing(SurvivalEnemyKind.Automaton, spawnRingMin, spawnRingMax, isElite = true, isBoss = false)
            frameSounds.add(SurvivalSoundEvent.BossSpawn)
        }
        if (!bossSpawned && elapsedSec >= targetDurationSec) {
            bossSpawned = true
            val bossKind = SurvivalCatalog.finalBossFor(mode, mapKind)
            spawnEnemyAtRing(bossKind, spawnRingMin, spawnRingMax, isElite = false, isBoss = true)
            frameSounds.add(SurvivalSoundEvent.BossSpawn)
            screenShake = max(screenShake, 0.75f)
        }

        spawnTimer -= dt
        if (spawnTimer > 0f) return
        spawnTimer = SurvivalCatalog.spawnIntervalSec(elapsedSec, bossSpawned)
        if (enemies.size >= SurvivalCatalog.MAX_ENEMIES) return

        val pool = SurvivalCatalog.wavePoolForTime(elapsedSec)
        val count = min(
            SurvivalCatalog.spawnBurstCount(elapsedSec, bossSpawned),
            SurvivalCatalog.MAX_ENEMIES - enemies.size,
        )
        for (i in 0 until count) {
            val kind = pool[nextInt(0, pool.lastIndex)]
            spawnEnemyAtRing(kind, spawnRingMin, spawnRingMax, isElite = false, isBoss = false)
        }
    }

    private fun spawnEnemyAtRing(
        kind: SurvivalEnemyKind,
        minDist: Float,
        maxDist: Float,
        isElite: Boolean,
        isBoss: Boolean,
    ) {
        val arch = SurvivalCatalog.monsterArchetype(kind)
        val angle = nextFloat() * (2f * PI.toFloat())
        val effectiveMin = if (arch.stationary) min(minDist, 230f) else minDist
        val effectiveMax = if (arch.stationary) min(maxDist, 330f).coerceAtLeast(effectiveMin + 40f) else maxDist
        val dist = effectiveMin + nextFloat() * (effectiveMax - effectiveMin)
        var x = playerX + cos(angle) * dist
        var y = playerY + sin(angle) * dist
        if (!arch.ignoresObstacles) {
            resolveObstacleCollisions(x, y, arch.radius) { rx, ry ->
                x = rx
                y = ry
            }
        }
        val mult = when {
            isBoss -> 1.15f
            isElite -> 1.10f
            else -> 1f
        } * mode.enemyHpMultiplier
        val maxEnemyHp = SurvivalCatalog.scaledMonsterHp(arch.baseHp, hero.level, elapsedSec, mult)
        val dmg = max(2, (SurvivalCatalog.scaledMonsterDamage(arch.baseDamage, hero.level, elapsedSec) * mode.enemyDamageMultiplier).roundToInt())
        enemies.add(
            EnemyState(
                id = nextEntityId++,
                kind = kind,
                x = x,
                y = y,
                facingLeft = x > playerX,
                hp = maxEnemyHp,
                maxHp = maxEnemyHp,
                radius = arch.radius,
                speed = arch.speed,
                touchDamage = dmg,
                xpValue = arch.xpValue,
                goldChance = arch.goldChance,
                ignoresObstacles = arch.ignoresObstacles,
                rangedShooter = arch.rangedShooter,
                rangedBurstCount = arch.rangedBurstCount,
                lunger = arch.lunger,
                explodesOnProximity = arch.explodesOnProximity,
                dropsLargeXp = arch.dropsLargeXp,
                bonusSupportDropChance = arch.bonusSupportDropChance,
                stationary = arch.stationary,
                isElite = isElite,
                isBoss = isBoss,
                attackCooldown = if (isBoss) 3.2f else 2.2f + nextFloat(),
            ),
        )
    }

    private fun rebuildSpatialGrid() {
        spatialGrid.clear()
        for (i in 0 until enemies.size) {
            val e = enemies[i]
            spatialGrid.insert(i, e.x, e.y)
        }
    }

    private fun updateWeapons(dt: Float, viewHalfWidth: Float, viewHalfHeight: Float) {
        val cdr = effectiveCooldownMultiplier()
        val extraProj = bonusProjectiles()

        // Continuous orbital spheres
        val orbitalSlot = weapons.firstOrNull { it.kind == SurvivalWeaponKind.OrbitalSpheres }
        if (orbitalSlot != null) {
            val orbitSpeed = (2.6f + orbitalSlot.level.coerceAtMost(SurvivalCatalog.MAX_UPGRADE_LEVEL) * 0.25f) *
                if (orbitalSlot.evolved) 1.45f else 1f
            orbitalAngleRad = (orbitalAngleRad + dt * orbitSpeed) % (2f * PI.toFloat())
            val orbitals = currentOrbitals()
            val baseDmg = SurvivalCatalog.weaponBaseDamage(SurvivalWeaponKind.OrbitalSpheres, orbitalSlot.level) *
                magicDamageMultiplier() * (if (orbitalSlot.evolved) 1.40f else 1f)
            for (orb in orbitals) {
                spatialGrid.queryCircle(orb.x, orb.y, orb.radius + 36f) { idx ->
                    val enemy = enemies.getOrNull(idx) ?: return@queryCircle
                    if (enemy.hp <= 0 || enemy.orbitalHitCooldown > 0f) return@queryCircle
                    val dist = hypot(enemy.x - orb.x, enemy.y - orb.y)
                    if (dist <= enemy.radius + orb.radius) {
                        enemy.orbitalHitCooldown = if (orbitalSlot.evolved) 0.26f else 0.35f
                        if (orbitalSlot.evolved) {
                            enemy.slowTimer = max(enemy.slowTimer, 1.2f)
                        }
                        applyDamageToEnemy(enemy, baseDmg, knockbackFromX = playerX, knockbackFromY = playerY, knockback = 70f)
                    }
                }
            }
        }

        for (i in 0 until weapons.size) {
            val slot = weapons[i]
            if (slot.kind == SurvivalWeaponKind.OrbitalSpheres) continue
            val nextCd = slot.cooldownRemaining - dt
            if (nextCd > 0f) {
                weapons[i] = slot.copy(cooldownRemaining = nextCd)
                continue
            }
            val resetCd = (SurvivalCatalog.weaponBaseCooldown(slot.kind, slot.level) * cdr).coerceAtLeast(0.20f)
            weapons[i] = slot.copy(cooldownRemaining = resetCd)
            fireWeapon(slot, extraProj, viewHalfWidth, viewHalfHeight)
        }
    }

    private fun currentOrbitals(): List<SurvivalOrbitalView> {
        val slot = weapons.firstOrNull { it.kind == SurvivalWeaponKind.OrbitalSpheres } ?: return emptyList()
        val count = if (slot.evolved) {
            6
        } else {
            (2 + (slot.level - 1) / 2 + bonusProjectiles()).coerceAtMost(6)
        }
        val orbitRadius = 74f + (slot.level.coerceAtMost(SurvivalCatalog.MAX_UPGRADE_LEVEL) - 1) * 6f +
            if (slot.evolved) 12f else 0f
        val list = ArrayList<SurvivalOrbitalView>(count)
        for (i in 0 until count) {
            val angle = orbitalAngleRad + (2f * PI.toFloat() * i / count)
            list.add(
                SurvivalOrbitalView(
                    x = playerX + cos(angle) * orbitRadius,
                    y = playerY + sin(angle) * orbitRadius,
                    radius = if (slot.evolved) 14f else 12f,
                    element = Element.Dark,
                ),
            )
        }
        return list
    }

    private fun fireWeapon(
        slot: SurvivalWeaponSlot,
        extraProj: Int,
        viewHalfWidth: Float,
        viewHalfHeight: Float,
    ) {
        val mult = if (slot.kind.isMagic) magicDamageMultiplier() else physicalDamageMultiplier()
        val evoMult = if (slot.evolved) 1.38f else 1f
        val baseDmg = SurvivalCatalog.weaponBaseDamage(slot.kind, slot.level) * mult * evoMult
        val cappedLvl = slot.level.coerceAtMost(SurvivalCatalog.MAX_UPGRADE_LEVEL)

        when (slot.kind) {
            SurvivalWeaponKind.EnergyPulse -> {
                val radius = (92f + (cappedLvl - 1) * 14f + extraProj * 8f) * if (slot.evolved) 1.32f else 1f
                addRingEffect(playerX, playerY, radius, Element.Light)
                damageEnemiesInRadius(playerX, playerY, radius, baseDmg.roundToInt(), knockback = if (slot.evolved) 95f else 65f)
                if (slot.evolved) {
                    addRingEffect(playerX, playerY, radius * 0.65f, Element.Dark)
                    // Astral Resonance magnetizes nearby XP gems on every pulse.
                    val pullRadiusSq = (radius * 1.8f) * (radius * 1.8f)
                    for (p in pickups) {
                        if (p.kind == SurvivalPickupKind.XpGem || p.kind == SurvivalPickupKind.LargeXpGem) {
                            val dx = p.x - playerX
                            val dy = p.y - playerY
                            if (dx * dx + dy * dy <= pullRadiusSq) p.magnetized = true
                        }
                    }
                }
            }
            SurvivalWeaponKind.BladeSlash -> {
                val range = (98f + (cappedLvl - 1) * 12f) * if (slot.evolved) 1.22f else 1f
                val aimAngle = atan2(aimY, aimX)
                if (slot.evolved) {
                    // Crimson Vortex: 360-degree 4-arc whirlwind slash.
                    for (k in 0 until 4) {
                        performSlashArc(aimAngle + k * (PI.toFloat() * 0.5f), range, baseDmg)
                    }
                } else {
                    performSlashArc(aimAngle, range, baseDmg)
                    // Higher levels or Multishot also slash behind the heroine.
                    if (slot.level >= 3 || extraProj > 0) {
                        performSlashArc(aimAngle + PI.toFloat(), range * 0.9f, baseDmg * 0.85f)
                    }
                }
            }
            SurvivalWeaponKind.MagicBolt -> {
                val count = 1 + (cappedLvl - 1) / 2 + extraProj + if (slot.evolved) 3 else 0
                val targets = nearestEnemies(count, maxDist = if (slot.evolved) 500f else 420f)
                if (targets.isEmpty()) return
                val pierce = when {
                    slot.evolved -> 4
                    slot.level >= 4 -> 2
                    else -> 1
                }
                for (i in 0 until count) {
                    val target = targets[i % targets.size]
                    val dx = target.x - playerX
                    val dy = target.y - playerY
                    val len = hypot(dx, dy).coerceAtLeast(0.001f)
                    spawnPlayerProjectile(
                        element = Element.Light,
                        dirX = dx / len,
                        dirY = dy / len,
                        speed = if (slot.evolved) 480f else 390f,
                        radius = if (slot.evolved) 10f else 8f,
                        baseDamage = baseDmg,
                        pierce = pierce,
                        lifeSec = 1.5f,
                    )
                }
                frameSounds.add(SurvivalSoundEvent.Magic)
            }
            SurvivalWeaponKind.WindDaggers -> {
                val count = (2 + (cappedLvl - 1) + extraProj + if (slot.evolved) 3 else 0).coerceAtMost(10)
                val baseAngle = atan2(aimY, aimX)
                val spread = if (slot.evolved) 0.14f else 0.16f
                val startAngle = baseAngle - spread * (count - 1) * 0.5f
                for (i in 0 until count) {
                    val angle = startAngle + i * spread
                    spawnPlayerProjectile(
                        element = Element.Wind,
                        dirX = cos(angle),
                        dirY = sin(angle),
                        speed = if (slot.evolved) 520f else 460f,
                        radius = if (slot.evolved) 8f else 7f,
                        baseDamage = baseDmg,
                        pierce = when {
                            slot.evolved -> 4
                            slot.level >= 5 -> 2
                            else -> 1
                        },
                        lifeSec = 1.2f,
                    )
                }
            }
            SurvivalWeaponKind.LightningStrike -> {
                val strikes = (1 + (cappedLvl - 1) / 2 + extraProj + if (slot.evolved) 2 else 0).coerceAtMost(7)
                val visible = enemies.filter {
                    it.hp > 0 &&
                        kotlin.math.abs(it.x - playerX) <= viewHalfWidth + 40f &&
                        kotlin.math.abs(it.y - playerY) <= viewHalfHeight + 40f
                }
                if (visible.isEmpty()) return
                for (i in 0 until strikes) {
                    val target = visible[nextInt(0, visible.lastIndex)]
                    effects.add(
                        EffectState(
                            id = nextEntityId++,
                            kind = SurvivalEffectKind.LightningBolt,
                            x = target.x,
                            y = target.y - 160f,
                            targetX = target.x,
                            targetY = target.y,
                            radius = if (slot.evolved) 60f else 48f,
                            element = Element.Light,
                            duration = 0.28f,
                        ),
                    )
                    damageEnemiesInRadius(
                        target.x,
                        target.y,
                        if (slot.evolved) 60f else 48f,
                        baseDmg.roundToInt(),
                        stunSec = if (slot.evolved) 0.50f else 0.25f,
                    )
                    if (slot.evolved && visible.size > 1) {
                        val chain = visible.firstOrNull { it.id != target.id && it.hp > 0 }
                        if (chain != null) {
                            effects.add(
                                EffectState(
                                    id = nextEntityId++,
                                    kind = SurvivalEffectKind.LightningBolt,
                                    x = target.x,
                                    y = target.y,
                                    targetX = chain.x,
                                    targetY = chain.y,
                                    radius = 48f,
                                    element = Element.Light,
                                    duration = 0.28f,
                                ),
                            )
                            damageEnemiesInRadius(chain.x, chain.y, 48f, (baseDmg * 0.75f).roundToInt(), stunSec = 0.45f)
                        }
                    }
                }
                frameSounds.add(SurvivalSoundEvent.Magic)
            }
            SurvivalWeaponKind.FireAura -> {
                val radius = 78f + (cappedLvl - 1) * 14f + if (slot.evolved) 32f else 0f
                val hits = damageEnemiesInRadius(playerX, playerY, radius, baseDmg.roundToInt(), knockback = if (slot.evolved) 32f else 18f)
                if (slot.evolved && hits > 0) {
                    infernoHealTick += 1
                    if (infernoHealTick >= 3) {
                        infernoHealTick = 0
                        healPlayer(1)
                    }
                }
            }
            SurvivalWeaponKind.OrbitalSpheres -> Unit
        }
    }

    private fun performSlashArc(angleRad: Float, range: Float, baseDmg: Float) {
        effects.add(
            EffectState(
                id = nextEntityId++,
                kind = SurvivalEffectKind.SlashArc,
                x = playerX,
                y = playerY,
                radius = range,
                angleRad = angleRad,
                element = Element.Fire,
                duration = 0.22f,
            ),
        )
        val halfCone = 0.95f
        spatialGrid.queryCircle(playerX, playerY, range + 32f) { idx ->
            val e = enemies.getOrNull(idx) ?: return@queryCircle
            if (e.hp <= 0) return@queryCircle
            val dx = e.x - playerX
            val dy = e.y - playerY
            val dist = hypot(dx, dy)
            if (dist <= range + e.radius) {
                val diff = normalizeAngle(atan2(dy, dx) - angleRad)
                if (kotlin.math.abs(diff) <= halfCone || dist < 34f) {
                    applyDamageToEnemy(e, baseDmg, playerX, playerY, knockback = 85f)
                }
            }
        }
    }

    private fun spawnPlayerProjectile(
        element: Element,
        dirX: Float,
        dirY: Float,
        speed: Float,
        radius: Float,
        baseDamage: Float,
        pierce: Int,
        lifeSec: Float,
    ) {
        if (projectiles.size >= SurvivalCatalog.MAX_PROJECTILES) return
        val crit = nextFloat() < critChance()
        val dmg = max(1, (baseDamage * if (crit) 1.6f else 1f).roundToInt())
        projectiles.add(
            ProjectileState(
                id = nextEntityId++,
                fromPlayer = true,
                element = element,
                x = playerX + dirX * 16f,
                y = playerY + dirY * 16f,
                vx = dirX * speed,
                vy = dirY * speed,
                radius = radius,
                damage = dmg,
                isCrit = crit,
                pierceLeft = pierce,
                lifeLeft = lifeSec,
            ),
        )
    }

    private fun updateProjectiles(dt: Float) {
        var i = projectiles.lastIndex
        while (i >= 0) {
            val p = projectiles[i]
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.lifeLeft -= dt
            var remove = p.lifeLeft <= 0f
            if (!remove && !p.fromPlayer && mapKind.hasLabyrinthWalls &&
                SurvivalCatalog.isPointInsideLabyrinthWall(p.x, p.y, worldSeed, padding = p.radius * 0.5f)
            ) {
                addRingEffect(p.x, p.y, 16f, p.element)
                remove = true
            }

            if (!remove && p.fromPlayer) {
                spatialGrid.queryCircle(p.x, p.y, p.radius + 38f) { idx ->
                    if (remove) return@queryCircle
                    val e = enemies.getOrNull(idx) ?: return@queryCircle
                    if (e.hp <= 0 || e.id in p.hitEnemyIds) return@queryCircle
                    val dx = e.x - p.x
                    val dy = e.y - p.y
                    val hitDist = e.radius + p.radius
                    if (dx * dx + dy * dy <= hitDist * hitDist) {
                        p.hitEnemyIds.add(e.id)
                        applyDirectDamageToEnemy(e, p.damage, p.isCrit, p.x, p.y, knockback = 35f)
                        p.pierceLeft -= 1
                        if (p.pierceLeft <= 0) remove = true
                    }
                }
            } else if (!remove && !p.fromPlayer) {
                val dx = playerX - p.x
                val dy = playerY - p.y
                val hitDist = SurvivalCatalog.PLAYER_RADIUS + p.radius
                if (dx * dx + dy * dy <= hitDist * hitDist) {
                    damagePlayer(p.damage)
                    remove = true
                }
            }

            if (remove) {
                projectiles.removeAt(i)
            }
            i -= 1
        }
    }

    private fun updateEnemies(dt: Float, viewHalfWidth: Float, viewHalfHeight: Float) {
        val repositionDist = hypot(viewHalfWidth, viewHalfHeight) * 2.15f
        val respawnRadius = hypot(viewHalfWidth, viewHalfHeight) + 90f

        var i = enemies.lastIndex
        while (i >= 0) {
            val e = enemies[i]
            if (e.hp <= 0) {
                handleEnemyDeath(e)
                enemies.removeAt(i)
                i -= 1
                continue
            }

            e.hitFlashTimer = max(0f, e.hitFlashTimer - dt)
            e.slowTimer = max(0f, e.slowTimer - dt)
            e.stunTimer = max(0f, e.stunTimer - dt)
            e.orbitalHitCooldown = max(0f, e.orbitalHitCooldown - dt)

            val dx = playerX - e.x
            val dy = playerY - e.y
            val dist = hypot(dx, dy).coerceAtLeast(0.001f)

            // Wrap far-behind regular enemies ahead of the player to keep action dense.
            if (!e.isBoss && !e.isElite && dist > repositionDist) {
                val forwardAngle = atan2(aimY, aimX) + (nextFloat() - 0.5f) * 1.4f
                e.x = playerX + cos(forwardAngle) * respawnRadius
                e.y = playerY + sin(forwardAngle) * respawnRadius
                i -= 1
                continue
            }

            // Boss shockwave or PuffBomb explosion telegraph
            if (e.telegraphActive) {
                e.telegraphTimer -= dt
                if (e.telegraphTimer <= 0f) {
                    e.telegraphActive = false
                    addRingEffect(
                        e.telegraphX,
                        e.telegraphY,
                        e.telegraphRadius,
                        if (e.isBoss) Element.Earth else Element.Fire,
                    )
                    val pDist = hypot(playerX - e.telegraphX, playerY - e.telegraphY)
                    if (pDist <= e.telegraphRadius + SurvivalCatalog.PLAYER_RADIUS) {
                        damagePlayer((e.touchDamage * 1.35f).roundToInt())
                    }
                    screenShake = max(screenShake, if (e.isBoss) 0.5f else 0.35f)
                    if (e.explodesOnProximity) {
                        enemies.removeAt(i)
                        i -= 1
                        continue
                    }
                } else if (e.explodesOnProximity) {
                    // Armed PuffBomb holds its position while charging explosion
                    i -= 1
                    continue
                }
            }

            // AbyssDragon Phase 2 enrage at <= 50% HP: faster movement/attacks + shockwave + Wisp escorts
            if (e.isBoss && e.kind == SurvivalEnemyKind.AbyssDragon && !e.bossEnraged && e.hp <= e.maxHp / 2) {
                e.bossEnraged = true
                screenShake = max(screenShake, 0.85f)
                addRingEffect(e.x, e.y, 120f, Element.Dark)
                frameSounds.add(SurvivalSoundEvent.BossSpawn)
                if (enemies.size < SurvivalCatalog.MAX_ENEMIES - 2) {
                    spawnEnemyAtRing(SurvivalEnemyKind.Wisp, 160f, 240f, isElite = false, isBoss = false)
                    spawnEnemyAtRing(SurvivalEnemyKind.Wisp, 160f, 240f, isElite = false, isBoss = false)
                }
            }

            if (e.stunTimer <= 0f) {
                val slowFactor = if (e.slowTimer > 0f) 0.45f else 1f
                if (e.lungeTimer > 0f) {
                    e.lungeTimer -= dt
                    e.x += e.lungeVx * dt
                    e.y += e.lungeVy * dt
                } else {
                    val nx = dx / dist
                    val ny = dy / dist
                    if (!e.stationary) {
                        val enrageBoost = if (e.bossEnraged) 1.25f else 1f
                        val moveSpeed = e.speed * slowFactor * enrageBoost
                        e.x += nx * moveSpeed * dt
                        e.y += ny * moveSpeed * dt
                    }
                    if (nx < -0.05f) e.facingLeft = true
                    if (nx > 0.05f) e.facingLeft = false

                    // PuffBomb proximity fuse arming
                    if (e.explodesOnProximity && !e.telegraphActive && dist <= 76f) {
                        e.telegraphActive = true
                        e.telegraphTimer = 0.75f
                        e.telegraphX = e.x
                        e.telegraphY = e.y
                        e.telegraphRadius = 72f
                        effects.add(
                            EffectState(
                                id = nextEntityId++,
                                kind = SurvivalEffectKind.BossTelegraph,
                                x = e.telegraphX,
                                y = e.telegraphY,
                                radius = e.telegraphRadius,
                                element = Element.Fire,
                                duration = 0.75f,
                            ),
                        )
                    }

                    // Special monster behaviors
                    e.attackCooldown -= dt
                    if (e.attackCooldown <= 0f) {
                        when {
                            e.isBoss && e.kind == SurvivalEnemyKind.AbyssDragon -> {
                                val enraged = e.bossEnraged
                                e.attackCooldown = if (enraged) 2.1f else 3.1f
                                when (e.bossPatternIndex % 3) {
                                    0 -> {
                                        // Pattern 0: 360-degree Flame Ring Nova (8 bolts, 12 when enraged)
                                        val ringCount = if (enraged) 12 else 8
                                        val projSpeed = if (enraged) 215f else 185f
                                        val baseAng = atan2(ny, nx)
                                        for (k in 0 until ringCount) {
                                            if (projectiles.size >= SurvivalCatalog.MAX_PROJECTILES) break
                                            val ang = baseAng + (2f * PI.toFloat() * k) / ringCount
                                            projectiles.add(
                                                ProjectileState(
                                                    id = nextEntityId++,
                                                    fromPlayer = false,
                                                    element = if (k % 2 == 0) Element.Dark else Element.Fire,
                                                    x = e.x,
                                                    y = e.y,
                                                    vx = cos(ang) * projSpeed,
                                                    vy = sin(ang) * projSpeed,
                                                    radius = 8f,
                                                    damage = e.touchDamage,
                                                    isCrit = false,
                                                    pierceLeft = 1,
                                                    lifeLeft = 2.4f,
                                                ),
                                            )
                                        }
                                        addRingEffect(e.x, e.y, 70f, Element.Dark)
                                    }
                                    1 -> {
                                        // Pattern 1: Abyssal Meteor Slam (large telegraphed AoE at heroine)
                                        val fuse = if (enraged) 0.85f else 1.05f
                                        e.telegraphActive = true
                                        e.telegraphTimer = fuse
                                        e.telegraphX = playerX
                                        e.telegraphY = playerY
                                        e.telegraphRadius = if (enraged) 114f else 102f
                                        effects.add(
                                            EffectState(
                                                id = nextEntityId++,
                                                kind = SurvivalEffectKind.BossTelegraph,
                                                x = e.telegraphX,
                                                y = e.telegraphY,
                                                radius = e.telegraphRadius,
                                                element = Element.Dark,
                                                duration = fuse,
                                            ),
                                        )
                                    }
                                    else -> {
                                        // Pattern 2: Dragon Swoop Dash toward heroine
                                        e.lungeTimer = 0.42f
                                        val dashSpeed = e.speed * (if (enraged) 3.1f else 2.7f)
                                        e.lungeVx = nx * dashSpeed
                                        e.lungeVy = ny * dashSpeed
                                    }
                                }
                                e.bossPatternIndex += 1
                            }
                            e.isBoss && dist < 240f -> {
                                e.attackCooldown = 4.2f
                                e.telegraphActive = true
                                e.telegraphTimer = 1.05f
                                e.telegraphX = playerX
                                e.telegraphY = playerY
                                e.telegraphRadius = 92f
                                effects.add(
                                    EffectState(
                                        id = nextEntityId++,
                                        kind = SurvivalEffectKind.BossTelegraph,
                                        x = e.telegraphX,
                                        y = e.telegraphY,
                                        radius = e.telegraphRadius,
                                        element = Element.Fire,
                                        duration = 1.05f,
                                    ),
                                )
                            }
                            e.rangedShooter && dist in (if (e.stationary) 48f..360f else 100f..320f) -> {
                                e.attackCooldown = if (e.isElite) 2.2f else if (e.stationary) 2.6f else 3.1f
                                val burst = e.rangedBurstCount.coerceAtLeast(1)
                                val baseAngle = atan2(ny, nx)
                                val spreadStep = 0.24f
                                val projSpeed = if (burst > 1) 175f else if (e.stationary) 195f else 210f
                                for (shot in 0 until burst) {
                                    if (projectiles.size >= SurvivalCatalog.MAX_PROJECTILES) break
                                    val offset = (shot - (burst - 1) * 0.5f) * spreadStep
                                    val ang = baseAngle + offset
                                    projectiles.add(
                                        ProjectileState(
                                            id = nextEntityId++,
                                            fromPlayer = false,
                                            element = when {
                                                e.stationary -> Element.Earth
                                                burst > 1 -> Element.Dark
                                                else -> Element.Fire
                                            },
                                            x = e.x,
                                            y = e.y,
                                            vx = cos(ang) * projSpeed,
                                            vy = sin(ang) * projSpeed,
                                            radius = 7f,
                                            damage = e.touchDamage,
                                            isCrit = false,
                                            pierceLeft = 1,
                                            lifeLeft = 2.0f,
                                        ),
                                    )
                                }
                            }
                            e.lunger && dist in 70f..170f -> {
                                e.attackCooldown = 3.0f
                                e.lungeTimer = 0.28f
                                e.lungeVx = nx * e.speed * 2.4f
                                e.lungeVy = ny * e.speed * 2.4f
                            }
                        }
                    }
                }

                // Soft separation from neighbors so swarms don't collapse into one pixel (rooted plants never move).
                if (!e.stationary) {
                    spatialGrid.queryCircle(e.x, e.y, e.radius * 2f) { otherIdx ->
                        val other = enemies.getOrNull(otherIdx) ?: return@queryCircle
                        if (other.id == e.id) return@queryCircle
                        val sdx = e.x - other.x
                        val sdy = e.y - other.y
                        val minSep = e.radius + other.radius
                        val dSq = sdx * sdx + sdy * sdy
                        if (dSq > 0.01f && dSq < minSep * minSep) {
                            val d = hypot(sdx, sdy)
                            val push = (minSep - d) * 0.28f
                            e.x += (sdx / d) * push
                            e.y += (sdy / d) * push
                        }
                    }

                    if (!e.ignoresObstacles) {
                        resolveObstacleCollisions(e.x, e.y, e.radius) { rx, ry ->
                            e.x = rx
                            e.y = ry
                        }
                    }
                }
            }

            // Player contact damage
            val pdx = playerX - e.x
            val pdy = playerY - e.y
            val hitRadius = SurvivalCatalog.PLAYER_RADIUS + e.radius - 4f
            if (pdx * pdx + pdy * pdy <= hitRadius * hitRadius) {
                damagePlayer(e.touchDamage)
            }

            i -= 1
        }
    }

    private fun handleEnemyDeath(e: EnemyState) {
        kills += 1
        if (e.isBoss) {
            bonusPetXp += 25
            spawnPickup(SurvivalPickupKind.Coin, e.x, e.y, 15)
            phase = SurvivalPhase.Victory
            cachedResult = buildResult()
            frameSounds.add(SurvivalSoundEvent.Victory)
            return
        }

        if (e.isElite) {
            bonusPetXp += 12
            spawnPickup(SurvivalPickupKind.Chest, e.x, e.y, 8 + hero.level)
            return
        }

        spawnPickup(
            if (e.dropsLargeXp) SurvivalPickupKind.LargeXpGem else SurvivalPickupKind.XpGem,
            e.x,
            e.y,
            e.xpValue,
        )
        val luckBonus = hero.luck * 0.008f
        if (e.bonusSupportDropChance > 0f && nextFloat() < e.bonusSupportDropChance) {
            val supportKind = if (nextFloat() < 0.65f) SurvivalPickupKind.Heart else SurvivalPickupKind.Magnet
            val supportVal = if (supportKind == SurvivalPickupKind.Heart) max(5, maxHp / 5) else 1
            spawnPickup(supportKind, e.x - 10f, e.y + 8f, supportVal)
        }
        if (nextFloat() < e.goldChance + luckBonus) {
            spawnPickup(SurvivalPickupKind.Coin, e.x + 10f, e.y - 6f, 1 + if (nextFloat() < 0.2f) 1 else 0)
        } else if (nextFloat() < 0.025f + luckBonus * 0.3f) {
            spawnPickup(SurvivalPickupKind.Heart, e.x - 8f, e.y + 8f, max(5, maxHp / 5))
        } else if (nextFloat() < 0.010f) {
            spawnPickup(SurvivalPickupKind.Magnet, e.x, e.y, 1)
        }
    }

    private fun spawnPickup(kind: SurvivalPickupKind, x: Float, y: Float, value: Int) {
        // Merge old distant XP gems into a single LargeXpGem when pickup cap is reached.
        if (pickups.size >= SurvivalCatalog.MAX_PICKUPS && kind == SurvivalPickupKind.XpGem) {
            val target = pickups.firstOrNull { it.kind == SurvivalPickupKind.LargeXpGem }
                ?: pickups.firstOrNull { it.kind == SurvivalPickupKind.XpGem }
            if (target != null) {
                target.kind = SurvivalPickupKind.LargeXpGem
                target.value += value
                return
            }
        }
        if (pickups.size >= SurvivalCatalog.MAX_PICKUPS) return
        pickups.add(
            PickupState(
                id = nextEntityId++,
                kind = kind,
                x = x,
                y = y,
                value = value,
            ),
        )
    }

    private fun updatePickups(dt: Float) {
        val magnetRadius = effectivePickupRadius()
        val collectRadius = SurvivalCatalog.PLAYER_RADIUS + 14f

        var i = pickups.lastIndex
        while (i >= 0) {
            val p = pickups[i]
            val dx = playerX - p.x
            val dy = playerY - p.y
            val dist = hypot(dx, dy)
            if (dist <= magnetRadius) {
                p.magnetized = true
            }
            if (p.magnetized && dist > 1f) {
                val pullSpeed = 420f
                p.x += (dx / dist) * pullSpeed * dt
                p.y += (dy / dist) * pullSpeed * dt
            }
            if (dist <= collectRadius) {
                pickups.removeAt(i)
                applyPickup(p)
                if (phase != SurvivalPhase.Running) {
                    break
                }
            }
            i -= 1
        }
    }

    private fun applyPickup(p: PickupState) {
        when (p.kind) {
            SurvivalPickupKind.XpGem,
            SurvivalPickupKind.LargeXpGem,
            -> {
                runXp += p.value
                frameSounds.add(SurvivalSoundEvent.Pickup)
                checkLevelUp()
            }
            SurvivalPickupKind.Coin -> {
                coinsCollected += p.value
                frameSounds.add(SurvivalSoundEvent.Pickup)
            }
            SurvivalPickupKind.Heart -> {
                healPlayer(p.value)
                frameSounds.add(SurvivalSoundEvent.Potion)
            }
            SurvivalPickupKind.Magnet -> {
                for (item in pickups) {
                    if (item.kind == SurvivalPickupKind.XpGem ||
                        item.kind == SurvivalPickupKind.LargeXpGem ||
                        item.kind == SurvivalPickupKind.Coin
                    ) {
                        item.magnetized = true
                    }
                }
                addRingEffect(playerX, playerY, 150f, Element.Light)
                frameSounds.add(SurvivalSoundEvent.Magic)
            }
            SurvivalPickupKind.Chest -> {
                coinsCollected += p.value
                triggerUpgradeOffer()
            }
        }
    }

    private fun checkLevelUp() {
        if (runXp >= runXpNext && phase == SurvivalPhase.Running) {
            runXp -= runXpNext
            runLevel += 1
            runXpNext = SurvivalCatalog.xpRequiredForLevel(runLevel)
            triggerUpgradeOffer()
        }
    }

    private fun triggerUpgradeOffer() {
        val options = rollUpgradeOptions(3)
        if (options.isNotEmpty()) {
            pendingUpgrades = options
            hurtFlashTimer = 0f
            screenShake = 0f
            phase = SurvivalPhase.LevelUp
            frameSounds.add(SurvivalSoundEvent.LevelUp)
        } else {
            // All slots maxed: reward bonus heal + coins instead of empty modal.
            healPlayer(max(6, maxHp / 4))
            coinsCollected += 5
            frameSounds.add(SurvivalSoundEvent.LevelUp)
        }
    }

    /** Generates up to [count] distinct valid upgrade cards respecting slot, level, and evolution rules. */
    internal fun rollUpgradeOptions(count: Int): List<SurvivalUpgradeOption> {
        val priorityEvolutions = ArrayList<SurvivalUpgradeOption>(4)
        for (slot in weapons) {
            if (slot.level >= SurvivalCatalog.MAX_UPGRADE_LEVEL && !slot.evolved) {
                val evo = SurvivalCatalog.evolutionForWeapon(slot.kind)
                if (passiveLevel(evo.passive) > 0) {
                    priorityEvolutions.add(SurvivalUpgradeOption.Evolution(evo))
                }
            }
        }

        val candidates = ArrayList<SurvivalUpgradeOption>(16)

        // Weapon candidates
        for (kind in SurvivalWeaponKind.entries) {
            val existing = weapons.firstOrNull { it.kind == kind }
            if (existing != null) {
                if (existing.level < SurvivalCatalog.MAX_UPGRADE_LEVEL && !existing.evolved) {
                    candidates.add(SurvivalUpgradeOption.Weapon(kind, existing.level + 1, isNew = false))
                }
            } else if (weapons.size < SurvivalCatalog.MAX_WEAPON_SLOTS) {
                candidates.add(SurvivalUpgradeOption.Weapon(kind, nextLevel = 1, isNew = true))
            }
        }

        // Passive candidates
        for (kind in SurvivalPassiveKind.entries) {
            val existing = passives.firstOrNull { it.kind == kind }
            if (existing != null) {
                if (existing.level < SurvivalCatalog.MAX_UPGRADE_LEVEL) {
                    candidates.add(SurvivalUpgradeOption.Passive(kind, existing.level + 1, isNew = false))
                }
            } else if (passives.size < SurvivalCatalog.MAX_PASSIVE_SLOTS) {
                candidates.add(SurvivalUpgradeOption.Passive(kind, nextLevel = 1, isNew = true))
            }
        }

        val picked = ArrayList<SurvivalUpgradeOption>(count)
        for (evo in priorityEvolutions) {
            if (picked.size < count) {
                picked.add(evo)
            }
        }
        while (picked.size < count && candidates.isNotEmpty()) {
            val idx = nextInt(0, candidates.lastIndex)
            picked.add(candidates.removeAt(idx))
        }
        return picked
    }

    private fun damageEnemiesInRadius(
        cx: Float,
        cy: Float,
        radius: Float,
        baseDamage: Int,
        slowSec: Float = 0f,
        stunSec: Float = 0f,
        knockback: Float = 0f,
    ): Int {
        var hitCount = 0
        spatialGrid.queryCircle(cx, cy, radius + 38f) { idx ->
            val e = enemies.getOrNull(idx) ?: return@queryCircle
            if (e.hp <= 0) return@queryCircle
            val dx = e.x - cx
            val dy = e.y - cy
            val limit = radius + e.radius
            if (dx * dx + dy * dy <= limit * limit) {
                if (slowSec > 0f) e.slowTimer = max(e.slowTimer, slowSec)
                if (stunSec > 0f && !e.isBoss) e.stunTimer = max(e.stunTimer, stunSec)
                applyDamageToEnemy(e, baseDamage.toFloat(), cx, cy, knockback)
                hitCount += 1
            }
        }
        return hitCount
    }

    private fun applyDamageToEnemy(
        enemy: EnemyState,
        baseDamage: Float,
        knockbackFromX: Float,
        knockbackFromY: Float,
        knockback: Float,
    ) {
        val crit = nextFloat() < critChance()
        val dmg = max(1, (baseDamage * if (crit) 1.6f else 1f).roundToInt())
        applyDirectDamageToEnemy(enemy, dmg, crit, knockbackFromX, knockbackFromY, knockback)
    }

    private fun applyDirectDamageToEnemy(
        enemy: EnemyState,
        damage: Int,
        isCrit: Boolean,
        knockbackFromX: Float,
        knockbackFromY: Float,
        knockback: Float,
    ) {
        enemy.hp -= damage
        enemy.hitFlashTimer = 0.12f
        if (knockback > 0f && !enemy.isBoss && !enemy.stationary) {
            val dx = enemy.x - knockbackFromX
            val dy = enemy.y - knockbackFromY
            val dist = hypot(dx, dy).coerceAtLeast(0.001f)
            val kbScale = if (enemy.isElite) 0.35f else 1f
            enemy.x += (dx / dist) * knockback * kbScale * 0.25f
            enemy.y += (dy / dist) * knockback * kbScale * 0.25f
        }
        if (effects.size < 64) {
            effects.add(
                EffectState(
                    id = nextEntityId++,
                    kind = SurvivalEffectKind.FloatingText,
                    x = enemy.x,
                    y = enemy.y - enemy.radius,
                    value = damage,
                    isCrit = isCrit,
                    duration = 0.55f,
                ),
            )
        }
        frameSounds.add(if (isCrit) SurvivalSoundEvent.Crit else SurvivalSoundEvent.Hit)
    }

    private fun damagePlayer(rawDamage: Int) {
        if (iFramesTimer > 0f || phase != SurvivalPhase.Running) return
        val reduced = max(1, rawDamage - armorReduction())
        hp = (hp - reduced).coerceAtLeast(0)
        iFramesTimer = SurvivalCatalog.PLAYER_IFRAMES_SEC
        hurtFlashTimer = 0.22f
        screenShake = max(screenShake, 0.45f)
        effects.add(
            EffectState(
                id = nextEntityId++,
                kind = SurvivalEffectKind.FloatingText,
                x = playerX,
                y = playerY - SurvivalCatalog.PLAYER_RADIUS - 6f,
                value = -reduced,
                isCrit = false,
                duration = 0.60f,
            ),
        )
        frameSounds.add(SurvivalSoundEvent.Hurt)
    }

    private fun healPlayer(amount: Int) {
        if (amount <= 0) return
        val before = hp
        hp = (hp + amount).coerceAtMost(maxHp)
        val actual = hp - before
        if (actual > 0) {
            effects.add(
                EffectState(
                    id = nextEntityId++,
                    kind = SurvivalEffectKind.FloatingText,
                    x = playerX,
                    y = playerY - SurvivalCatalog.PLAYER_RADIUS - 8f,
                    value = actual,
                    isCrit = false,
                    element = Element.Light,
                    duration = 0.65f,
                ),
            )
        }
    }

    private fun addRingEffect(x: Float, y: Float, radius: Float, element: Element) {
        effects.add(
            EffectState(
                id = nextEntityId++,
                kind = SurvivalEffectKind.RingWave,
                x = x,
                y = y,
                radius = radius,
                element = element,
                duration = 0.34f,
            ),
        )
    }

    private fun updateEffects(dt: Float) {
        var i = effects.lastIndex
        while (i >= 0) {
            val fx = effects[i]
            fx.age += dt
            if (fx.kind == SurvivalEffectKind.FloatingText) {
                fx.y -= 34f * dt
            }
            if (fx.age >= fx.duration) {
                effects.removeAt(i)
            }
            i -= 1
        }
    }

    private fun nearestEnemies(limit: Int, maxDist: Float): List<EnemyState> {
        val maxDistSq = maxDist * maxDist
        val candidates = ArrayList<Pair<Float, EnemyState>>(16)
        spatialGrid.queryCircle(playerX, playerY, maxDist) { idx ->
            val e = enemies.getOrNull(idx) ?: return@queryCircle
            if (e.hp <= 0) return@queryCircle
            val dx = e.x - playerX
            val dy = e.y - playerY
            val dSq = dx * dx + dy * dy
            if (dSq <= maxDistSq) {
                candidates.add(dSq to e)
            }
        }
        candidates.sortBy { it.first }
        return candidates.take(limit).map { it.second }
    }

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

    private fun normalizeAngle(rad: Float): Float {
        var a = rad
        val twoPi = 2f * PI.toFloat()
        while (a > PI.toFloat()) a -= twoPi
        while (a < -PI.toFloat()) a += twoPi
        return a
    }

    companion object {
        private const val MAX_DT_SEC = 0.05f
        private const val POST_LEVELUP_IFRAMES_SEC = 1.0f
    }
}
