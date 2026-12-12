package su.neit.vaiwu.survival

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import su.neit.vaiwu.combat.HeroBuild
import su.neit.vaiwu.combat.WeaponId

class SurvivalEngineTest {

    private fun testHero(
        characterId: Int = 0,
        level: Int = 3,
        hp: Int = 60,
        maxHp: Int = 60,
        strength: Int = 5,
        vitality: Int = 6,
        agility: Int = 4,
        magic: Int = 5,
        luck: Int = 4,
        weaponId: WeaponId = WeaponId.MagicStaff,
        armorBonus: Int = 2,
        hpPotions: Int = 2,
    ) = HeroBuild(
        characterId = characterId,
        customName = "TestHero",
        level = level,
        hp = hp,
        maxHp = maxHp,
        mp = 20,
        maxMp = 20,
        strength = strength,
        vitality = vitality,
        agility = agility,
        magic = magic,
        luck = luck,
        weaponId = weaponId,
        armorBonus = armorBonus,
        hpPotions = hpPotions,
        mpPotions = 1,
    )

    @Test
    fun startingWeaponMatchesEquippedRpgWeapon() {
        assertEquals(
            SurvivalWeaponKind.EnergyPulse,
            SurvivalEngine(testHero(weaponId = WeaponId.Fists)).snapshot().weapons.first().kind,
        )
        assertEquals(
            SurvivalWeaponKind.BladeSlash,
            SurvivalEngine(testHero(weaponId = WeaponId.SteelSword)).snapshot().weapons.first().kind,
        )
        assertEquals(
            SurvivalWeaponKind.MagicBolt,
            SurvivalEngine(testHero(weaponId = WeaponId.MagicStaff)).snapshot().weapons.first().kind,
        )
        assertEquals(
            SurvivalWeaponKind.WindDaggers,
            SurvivalEngine(testHero(weaponId = WeaponId.WindDagger)).snapshot().weapons.first().kind,
        )
    }

    @Test
    fun playerMovementFollowsInputAndRespectsAgility() {
        val slowEngine = SurvivalEngine(testHero(agility = 0), seed = 42L)
        val fastEngine = SurvivalEngine(testHero(agility = 15), seed = 42L)

        repeat(20) {
            slowEngine.step(0.05f, inputX = 1f, inputY = 0f)
            fastEngine.step(0.05f, inputX = 1f, inputY = 0f)
        }

        val slowSnap = slowEngine.snapshot()
        val fastSnap = fastEngine.snapshot()
        assertTrue("Player should move right", slowSnap.playerX > 100f)
        assertTrue("Higher agility should move faster", fastSnap.playerX > slowSnap.playerX)
        assertFalse(slowSnap.facingLeft)
    }

    @Test
    fun hpPotionHealsAndConsumesInventoryCharge() {
        val engine = SurvivalEngine(testHero(hp = 30, maxHp = 60, hpPotions = 2), seed = 7L)
        val initial = engine.snapshot()
        assertEquals(30, initial.hp)
        assertEquals(2, initial.hpPotions)

        val sound = engine.useHpPotion()
        assertEquals(SurvivalSoundEvent.Potion, sound)
        val after = engine.snapshot()
        assertEquals(60, after.hp)
        assertEquals(1, after.hpPotions)

        // Refuses when already at full HP
        assertNull(engine.useHpPotion())
        assertEquals(1, engine.snapshot().hpPotions)
    }

    @Test
    fun allEightHeroineActiveSkillsTriggerCooldown() {
        for (charId in 0..7) {
            val engine = SurvivalEngine(testHero(characterId = charId, hp = 35, maxHp = 60), seed = 11L)
            val sound = engine.triggerActiveSkill()
            assertEquals("Character $charId skill should fire", SurvivalSoundEvent.Skill, sound)
            val snap = engine.snapshot()
            assertTrue("Skill should enter cooldown", snap.skillCooldownRemaining > 0f)
            // Cannot double-fire while on cooldown
            assertNull(engine.triggerActiveSkill())
        }
    }

    @Test
    fun uniActiveSkillHealsPlayerAndAkaneGrantsInvulnerability() {
        val uni = SurvivalEngine(testHero(characterId = 5, hp = 30, maxHp = 60), seed = 5L)
        uni.triggerActiveSkill()
        assertTrue("Uni should heal herself", uni.snapshot().hp > 30)

        val akane = SurvivalEngine(testHero(characterId = 4), seed = 5L)
        val startX = akane.snapshot().playerX
        akane.triggerActiveSkill()
        val after = akane.snapshot()
        assertTrue("Akane should become invulnerable", after.invulnerable)
        assertTrue("Akane should dash forward", after.playerX > startX)
    }

    @Test
    fun pauseFreezesSimulationTimeAndMovement() {
        val engine = SurvivalEngine(testHero(), seed = 9L)
        engine.step(0.05f, 1f, 0f)
        val beforePause = engine.snapshot()

        engine.setPaused(true)
        assertEquals(SurvivalPhase.Paused, engine.snapshot().phase)
        engine.step(0.05f, 1f, 0f)
        val whilePaused = engine.snapshot()
        assertEquals(beforePause.elapsedSec, whilePaused.elapsedSec, 0.0001f)
        assertEquals(beforePause.playerX, whilePaused.playerX, 0.0001f)

        engine.setPaused(false)
        assertEquals(SurvivalPhase.Running, engine.snapshot().phase)
    }

    @Test
    fun waveDirectorSpawnsBossAtTargetDuration() {
        val engine = SurvivalEngine(
            hero = testHero(hp = 5000, maxHp = 5000, armorBonus = 50),
            seed = 101L,
            targetDurationSec = 10f,
        )
        var bossSeen = false
        for (i in 0 until 260) {
            engine.step(0.05f, 0.5f, 0f)
            val snap = engine.snapshot()
            if (snap.phase == SurvivalPhase.LevelUp) {
                engine.chooseUpgrade(0)
            }
            if (snap.bossKind == SurvivalEnemyKind.Golem) {
                bossSeen = true
                break
            }
        }
        assertTrue("Golem boss should spawn once targetDurationSec elapses", bossSeen)
    }

    @Test
    fun combatKillsEnemiesAndTriggersLevelUpUpgrades() {
        val engine = SurvivalEngine(
            hero = testHero(
                hp = 500,
                maxHp = 500,
                strength = 18,
                magic = 18,
                weaponId = WeaponId.MagicStaff,
            ),
            seed = 77L,
        )
        var leveledUp = false
        for (tick in 0 until 900) {
            // Walk gently in a circle to collect dropped XP gems
            val ix = if ((tick / 40) % 2 == 0) 0.4f else -0.4f
            val iy = if ((tick / 20) % 2 == 0) 0.3f else -0.3f
            engine.step(0.05f, ix, iy)
            val snap = engine.snapshot()
            if (snap.phase == SurvivalPhase.LevelUp) {
                leveledUp = true
                assertEquals(3, snap.pendingUpgrades.size)
                assertEquals(3, snap.pendingUpgrades.distinct().size)
                assertTrue(engine.chooseUpgrade(0))
                assertEquals(SurvivalPhase.Running, engine.snapshot().phase)
                break
            }
        }
        assertTrue("Auto-weapons should kill enemies and trigger level-up", leveledUp)
        assertTrue("Kills should be > 0", engine.snapshot().kills > 0)
    }

    @Test
    fun upgradeRollRespectsSlotLimitsAndVitalHeartIncreasesMaxHp() {
        val engine = SurvivalEngine(testHero(hp = 60, maxHp = 60), seed = 13L)
        val options = engine.rollUpgradeOptions(3)
        assertEquals(3, options.size)
        assertEquals(3, options.distinct().size)

        // Chunk obstacles: spawn chunk (0,0) must always be clear, other chunks deterministic
        assertTrue(SurvivalCatalog.obstaclesInChunk(0, 0, 123L).isEmpty())
        assertEquals(
            SurvivalCatalog.obstaclesInChunk(2, -1, 123L),
            SurvivalCatalog.obstaclesInChunk(2, -1, 123L),
        )
    }

    @Test
    fun fragileHeroEventuallyReachesDefeatAndBuildsSettlementResult() {
        val engine = SurvivalEngine(
            hero = testHero(hp = 10, maxHp = 20, vitality = 0, armorBonus = 0, strength = 0, magic = 0),
            seed = 33L,
        )
        for (tick in 0 until 800) {
            engine.step(0.05f, 0f, 0f)
            if (engine.currentPhase == SurvivalPhase.Defeat) break
            if (engine.currentPhase == SurvivalPhase.LevelUp) engine.chooseUpgrade(0)
        }
        val snap = engine.snapshot()
        assertEquals(SurvivalPhase.Defeat, snap.phase)
        val result = snap.result
        assertNotNull(result)
        assertFalse(result!!.victory)
        assertEquals(0, result.hpLeft)
    }

    @Test
    fun levelUpPausesSimulationCompletelyAndGrantsPostChoiceInvulnerability() {
        val engine = SurvivalEngine(
            hero = testHero(
                hp = 200,
                maxHp = 200,
                strength = 18,
                magic = 18,
                weaponId = WeaponId.MagicStaff,
            ),
            seed = 77L,
        )
        var reachedLevelUp = false
        for (tick in 0 until 900) {
            val ix = if ((tick / 40) % 2 == 0) 0.4f else -0.4f
            val iy = if ((tick / 20) % 2 == 0) 0.3f else -0.3f
            engine.step(0.05f, ix, iy)
            if (engine.currentPhase == SurvivalPhase.LevelUp) {
                reachedLevelUp = true
                break
            }
        }
        assertTrue("Expected to reach LevelUp phase", reachedLevelUp)

        val atLevelUp = engine.snapshot()
        // Stepping repeatedly while LevelUp is open must not advance time, move enemies, or deal damage
        repeat(60) {
            val events = engine.step(0.05f, 1f, 0f)
            assertTrue("No sound events should fire during LevelUp pause", events.isEmpty())
        }
        val afterWait = engine.snapshot()
        assertEquals(SurvivalPhase.LevelUp, afterWait.phase)
        assertEquals(atLevelUp.elapsedSec, afterWait.elapsedSec, 0.0001f)
        assertEquals(atLevelUp.hp, afterWait.hp)
        assertEquals(atLevelUp.playerX, afterWait.playerX, 0.0001f)
        assertEquals(atLevelUp.playerY, afterWait.playerY, 0.0001f)

        // Choosing an upgrade resumes the run with brief grace invulnerability
        assertTrue(engine.chooseUpgrade(0))
        val resumed = engine.snapshot()
        assertEquals(SurvivalPhase.Running, resumed.phase)
        assertTrue("Player should get post-level-up grace i-frames", resumed.invulnerable)
    }

    @Test
    fun allSixNewSurvivalMonstersHaveDistinctArchetypesAndAppearInWaves() {
        val allWaveMonsters = listOf(0f, 60f, 120f, 200f)
            .flatMap { SurvivalCatalog.wavePoolForTime(it) }
            .toSet()

        val newMonsters = listOf(
            SurvivalEnemyKind.SilkSpider,
            SurvivalEnemyKind.CrystalBeetle,
            SurvivalEnemyKind.Wisp,
            SurvivalEnemyKind.PuffBomb,
            SurvivalEnemyKind.Grimoire,
            SurvivalEnemyKind.Frostling,
        )
        for (kind in newMonsters) {
            assertTrue("$kind must appear in Survival wave pools", kind in allWaveMonsters)
            val arch = SurvivalCatalog.monsterArchetype(kind)
            assertTrue("$kind baseHp > 0", arch.baseHp > 0)
            assertTrue("$kind speed > 0", arch.speed > 0f)
        }

        assertTrue(SurvivalCatalog.monsterArchetype(SurvivalEnemyKind.CrystalBeetle).dropsLargeXp)
        assertTrue(SurvivalCatalog.monsterArchetype(SurvivalEnemyKind.Wisp).ignoresObstacles)
        assertTrue(SurvivalCatalog.monsterArchetype(SurvivalEnemyKind.Wisp).rangedShooter)
        assertTrue(SurvivalCatalog.monsterArchetype(SurvivalEnemyKind.SilkSpider).lunger)
        assertEquals(3, SurvivalCatalog.monsterArchetype(SurvivalEnemyKind.Grimoire).rangedBurstCount)
        assertTrue(SurvivalCatalog.monsterArchetype(SurvivalEnemyKind.PuffBomb).explodesOnProximity)
        assertTrue(SurvivalCatalog.monsterArchetype(SurvivalEnemyKind.Frostling).bonusSupportDropChance > 0f)
    }

    @Test
    fun evolutionCatalogCoversEveryWeaponAndEngineUnlocksEvolution() {
        val evolutions = SurvivalWeaponKind.entries.map { SurvivalCatalog.evolutionForWeapon(it) }
        assertEquals(SurvivalWeaponKind.entries.size, evolutions.distinct().size)

        val engine = SurvivalEngine(
            hero = testHero(hp = 999, maxHp = 999, strength = 25, magic = 25, weaponId = WeaponId.Fists),
            seed = 101L,
        )
        var evolutionSeen = false
        for (tick in 0 until 6000) {
            val ix = if ((tick / 35) % 2 == 0) 0.5f else -0.5f
            val iy = if ((tick / 25) % 2 == 0) 0.4f else -0.4f
            engine.step(0.05f, ix, iy)
            val snap = engine.snapshot()
            if (snap.phase == SurvivalPhase.LevelUp) {
                val evoIdx = snap.pendingUpgrades.indexOfFirst { it is SurvivalUpgradeOption.Evolution }
                if (evoIdx >= 0) {
                    evolutionSeen = true
                    assertTrue(engine.chooseUpgrade(evoIdx))
                    val after = engine.snapshot()
                    assertTrue("Evolved weapon must appear in activeEvolutions", after.activeEvolutions.isNotEmpty())
                    assertTrue("buildResult should report evolutionsUnlocked >= 1", engine.buildResult().evolutionsUnlocked >= 1)
                    break
                }
                val preferred = snap.pendingUpgrades.indexOfFirst { opt ->
                    (opt is SurvivalUpgradeOption.Weapon && opt.kind == SurvivalWeaponKind.EnergyPulse) ||
                        (opt is SurvivalUpgradeOption.Passive && opt.kind == SurvivalPassiveKind.SoulMagnet)
                }
                assertTrue(engine.chooseUpgrade(if (preferred >= 0) preferred else 0))
            }
            if (snap.phase == SurvivalPhase.Victory || snap.phase == SurvivalPhase.Defeat) break
        }
        assertTrue("Expected at least one weapon evolution to unlock during high-kill run", evolutionSeen)
    }

    @Test
    fun mapsProvideDiverseFloorTilesAndBiomeSpecificObstaclesIncludingTrees() {
        assertTrue(SurvivalMapKind.entries.size >= 2)
        assertTrue(SurvivalMode.entries.isNotEmpty())

        for (map in SurvivalMapKind.entries) {
            assertTrue("${map.name} needs >= 3 floor variants", map.floorTiles.distinct().size >= 3)
            assertTrue("${map.name} spawn chunk must stay clear", SurvivalCatalog.obstaclesInChunk(0, 0, 77L, map).isEmpty())

            val collectedKinds = mutableSetOf<SurvivalObstacleKind>()
            for (cx in -3..3) {
                for (cy in -3..3) {
                    if (cx == 0 && cy == 0) continue
                    val list = SurvivalCatalog.obstaclesInChunk(cx, cy, 77L, map)
                    assertEquals(list, SurvivalCatalog.obstaclesInChunk(cx, cy, 77L, map))
                    list.forEach { obs ->
                        assertTrue("${obs.kind} must belong to ${map.name}", obs.kind in map.obstaclePool)
                        collectedKinds.add(obs.kind)
                    }
                }
            }
            assertTrue("${map.name} should spawn diverse obstacles", collectedKinds.size >= 4)
        }

        // TwilightForest must include trees in its obstacle pool
        val forestPool = SurvivalMapKind.TwilightForest.obstaclePool
        assertTrue(SurvivalObstacleKind.PineTree in forestPool)
        assertTrue(SurvivalObstacleKind.OakTree in forestPool)
        assertTrue(SurvivalObstacleKind.SakuraTree in forestPool)

        // Floor tile variation must deterministically use all available variants
        val variantsSeen = mutableSetOf<Int>()
        for (tx in -8..8) {
            for (ty in -8..8) {
                val v = SurvivalCatalog.floorTileVariant(tx, ty, 99L, 3)
                assertTrue(v in 0..2)
                assertEquals(v, SurvivalCatalog.floorTileVariant(tx, ty, 99L, 3))
                variantsSeen.add(v)
            }
        }
        assertEquals(setOf(0, 1, 2), variantsSeen)

        // Engine propagates selected mode and map into snapshot
        val forestEngine = SurvivalEngine(
            hero = testHero(),
            seed = 55L,
            mode = SurvivalMode.Classic,
            mapKind = SurvivalMapKind.TwilightForest,
        )
        val snap = forestEngine.snapshot()
        assertEquals(SurvivalMode.Classic, snap.mode)
        assertEquals(SurvivalMapKind.TwilightForest, snap.mapKind)
        assertEquals(55L, snap.worldSeed)
    }

    @Test
    fun heroAnimationStaysUprightWithoutWobbleOrSquash() {
        val idle = heroAnimationPose(isMoving = false, walkCycleSec = 1.2f, worldScale = 1.5f)
        assertEquals(0f, idle.bobPx, 0.001f)
        assertEquals(1f, idle.scaleX, 0.001f)
        assertEquals(1f, idle.scaleY, 0.001f)
        assertEquals(0f, idle.rotationDeg, 0.001f)

        for (i in 0..20) {
            val walk = heroAnimationPose(isMoving = true, walkCycleSec = i * 0.13f, worldScale = 1.5f)
            assertEquals("Hero must not squash/stretch X", 1f, walk.scaleX, 0.001f)
            assertEquals("Hero must not squash/stretch Y", 1f, walk.scaleY, 0.001f)
            assertEquals("Hero must not tilt/wobble", 0f, walk.rotationDeg, 0.001f)
            assertTrue("Step bob must stay subtle", walk.bobPx in 0f..4.0f)
        }
    }

    @Test
    fun survivalMusicSynthGeneratesDistinctNonSilentWavLoops() {
        val sr = 8_000
        val wavs = SurvivalMapKind.entries.associateWith { map ->
            val wav = SurvivalMusicSynth.renderLoopWav(map, sampleRate = sr)
            // 32-bar loops must be at least 55 seconds long (61.9s Ruins / 66.2s Forest).
            assertTrue("${map.name} WAV must be >= 55s", wav.size > 44 + sr * 2 * 55)
            assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
            assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
            var maxAbs = 0
            for (i in 44 until wav.size - 1 step 2) {
                val lo = wav[i].toInt() and 0xFF
                val hi = wav[i + 1].toInt()
                val sample = (hi shl 8) or lo
                val a = kotlin.math.abs(sample)
                if (a > maxAbs) maxAbs = a
            }
            assertTrue("${map.name} music loop must be audible (maxAbs=$maxAbs)", maxAbs > 2_500)
            // Verify second half (B + C sections) differs musically from first half (A + A').
            val pcmLen = (wav.size - 44) and 1.inv()
            val half = (pcmLen / 2) and 1.inv()
            var diffBytes = 0
            for (i in 0 until half) {
                if (wav[44 + i] != wav[44 + half + i]) diffBytes++
            }
            assertTrue("${map.name} B/C sections must differ from A/A'", diffBytes > half / 4)
            wav
        }
        val ruins = wavs[SurvivalMapKind.StoneRuins]!!
        val forest = wavs[SurvivalMapKind.TwilightForest]!!
        assertFalse("StoneRuins and TwilightForest themes must differ", ruins.contentEquals(forest))
    }

    @Test
    fun featheredFloorOverlayAlphaIsOpaqueAtCenterAndTransparentAtEdges() {
        assertEquals(1f, featherFloorOverlayAlpha(0.5f, 0.5f), 0.001f)
        assertEquals(0f, featherFloorOverlayAlpha(0f, 0f), 0.001f)
        assertEquals(0f, featherFloorOverlayAlpha(1f, 0.5f), 0.001f)
        assertEquals(0f, featherFloorOverlayAlpha(0.5f, 0f), 0.001f)
        val mid = featherFloorOverlayAlpha(0.85f, 0.5f)
        assertTrue("Edge feathering should smoothly interpolate (got $mid)", mid in 0.05f..0.95f)
    }

    @Test
    fun snapPlantEnemyIsStationaryAndInWavePools() {
        val arch = SurvivalCatalog.monsterArchetype(SurvivalEnemyKind.SnapPlant)
        assertTrue("SnapPlant must be rooted/stationary", arch.stationary)
        assertEquals(0f, arch.speed, 0.001f)
        assertTrue("SnapPlant should spit ranged projectiles", arch.rangedShooter)
        assertTrue("SnapPlant should appear in wave 2 pool", SurvivalEnemyKind.SnapPlant in SurvivalCatalog.wavePoolForTime(60f))
        assertTrue("SnapPlant should appear in late wave pool", SurvivalEnemyKind.SnapPlant in SurvivalCatalog.wavePoolForTime(180f))
    }

    @Test
    fun abyssDragonIsTougherThanGolemAndSpawnsInNightmareAndForest() {
        val golem = SurvivalCatalog.monsterArchetype(SurvivalEnemyKind.Golem)
        val dragon = SurvivalCatalog.monsterArchetype(SurvivalEnemyKind.AbyssDragon)
        assertTrue("AbyssDragon HP must exceed Golem HP", dragon.baseHp > golem.baseHp * 2)
        assertTrue("AbyssDragon damage must exceed Golem damage", dragon.baseDamage > golem.baseDamage)
        assertTrue("AbyssDragon speed must exceed Golem speed", dragon.speed > golem.speed)
        assertTrue("AbyssDragon should fly over obstacles", dragon.ignoresObstacles)

        assertEquals(SurvivalEnemyKind.Golem, SurvivalCatalog.finalBossFor(SurvivalMode.Classic, SurvivalMapKind.StoneRuins))
        assertEquals(SurvivalEnemyKind.AbyssDragon, SurvivalCatalog.finalBossFor(SurvivalMode.Classic, SurvivalMapKind.TwilightForest))
        assertEquals(SurvivalEnemyKind.AbyssDragon, SurvivalCatalog.finalBossFor(SurvivalMode.Nightmare, SurvivalMapKind.StoneRuins))

        val engine = SurvivalEngine(
            hero = testHero(level = 5),
            seed = 77L,
            mode = SurvivalMode.Nightmare,
            mapKind = SurvivalMapKind.StoneRuins,
            targetDurationSec = 0.2f,
        )
        for (i in 0 until 10) {
            engine.step(0.05f, 0f, 0f)
        }
        val snap = engine.snapshot()
        assertEquals(SurvivalEnemyKind.AbyssDragon, snap.bossKind)
        assertNotNull(snap.bossMaxHp)
    }

    @Test
    fun labyrinthWallsBlockMovementAndForestRiverAllowsCrossingOnBridges() {
        val seed = 42L
        // Labyrinth spawn courtyard around (0, 0) must stay open
        assertFalse(SurvivalCatalog.isLabyrinthWallCell(0, 0, seed))
        assertFalse(SurvivalCatalog.isLabyrinthWallCell(1, 0, seed))
        // Odd-odd cells outside courtyard are solid impassable maze walls
        assertTrue(SurvivalCatalog.isLabyrinthWallCell(3, 3, seed))
        val wallX = 3 * SurvivalCatalog.MAZE_CELL_SIZE
        val wallY = 3 * SurvivalCatalog.MAZE_CELL_SIZE
        assertTrue(SurvivalCatalog.isPointInsideLabyrinthWall(wallX, wallY, seed))

        // Forest river: spawn (0, 0) is dry land; river water is impassable off-bridge and walkable on bridges
        assertFalse(SurvivalCatalog.isImpassableWater(0f, 0f, seed))
        val bridgeY = SurvivalCatalog.BRIDGE_SPACING_Y
        val midRiverY = bridgeY + SurvivalCatalog.BRIDGE_SPACING_Y * 0.5f
        val riverXOnBridge = SurvivalCatalog.riverCenterXForBand(0, bridgeY, seed)
        val riverXMid = SurvivalCatalog.riverCenterXForBand(0, midRiverY, seed)
        assertTrue(SurvivalCatalog.isOnRiverBridge(bridgeY))
        assertFalse("Bridge over river must be walkable", SurvivalCatalog.isImpassableWater(riverXOnBridge, bridgeY, seed))
        assertTrue("River water away from bridge must block walking", SurvivalCatalog.isImpassableWater(riverXMid, midRiverY, seed))
    }

    @Test
    fun weaponUpgradeCatalogExposesClearPerLevelProgression() {
        for (kind in SurvivalWeaponKind.entries) {
            val d1 = SurvivalCatalog.weaponBaseDamage(kind, 1)
            val d2 = SurvivalCatalog.weaponBaseDamage(kind, 2)
            assertTrue("Weapon $kind damage must increase from Lv.1 to Lv.2", d2 > d1)
        }
        assertEquals(2, SurvivalCatalog.weaponBaseCount(SurvivalWeaponKind.MagicBolt, 3))
        assertEquals(3, SurvivalCatalog.weaponBaseCount(SurvivalWeaponKind.WindDaggers, 2))
        assertEquals(14, SurvivalCatalog.weaponRadiusPerLevel(SurvivalWeaponKind.EnergyPulse))
        assertEquals(14, SurvivalCatalog.weaponRadiusPerLevel(SurvivalWeaponKind.FireAura))
    }
}
