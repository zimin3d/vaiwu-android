package su.neit.vaiwu.party

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import su.neit.vaiwu.combat.Element

class PartyBattleEngineTest {

    @Test
    fun catalogCoversAllEightHeroinesAndBuildsFiveSlotDefaultSquad() {
        assertEquals(8, PartyBattleCatalog.heroSpecs.size)
        assertEquals(8, PartyBattleCatalog.heroSpecs.map { it.characterId }.toSet().size)

        val defaultSquad = PartyBattleCatalog.defaultPartyIds(activeCharacterId = 4)
        assertEquals(PartyBattleCatalog.MAX_PARTY_SIZE, defaultSquad.size)
        assertEquals(5, defaultSquad.toSet().size)
        assertEquals(4, defaultSquad.first())
    }

    @Test
    fun elementalMultiplierAwardsWeaknessAndResistance() {
        assertEquals(
            1.5f,
            PartyBattleCatalog.elementalMultiplier(Element.Fire, weakness = Element.Fire, resistance = Element.Water),
            0.001f,
        )
        assertEquals(
            0.75f,
            PartyBattleCatalog.elementalMultiplier(Element.Water, weakness = Element.Fire, resistance = Element.Water),
            0.001f,
        )
        assertEquals(
            1.0f,
            PartyBattleCatalog.elementalMultiplier(Element.Wind, weakness = Element.Fire, resistance = Element.Water),
            0.001f,
        )
    }

    @Test
    fun manualAtbActionDealsDamageStartsCooldownAndChargesSuperGauge() {
        val engine = PartyBattleEngine(
            stage = PartyStageKind.RuinsExpedition,
            partyCharacterIds = listOf(2, 0, 5, 1, 3),
            heroLevel = 3,
            seed = 42L,
        )

        // Step until a frontline heroine's ATB reaches 100%.
        var readySlot: Int? = null
        repeat(120) {
            engine.step(0.05f)
            readySlot = engine.readyHeroSlot()
            if (readySlot != null) return@repeat
        }
        assertNotNull("Expected a frontline hero to reach full ATB", readySlot)
        val slot = readySlot!!

        val before = engine.snapshot()
        assertTrue(engine.triggerAction(slot, PartyActionSlot.Skill1))

        val after = engine.snapshot()
        val heroAfter = after.frontline.first { it.slotIndex == slot }
        assertTrue("Skill1 should enter cooldown", heroAfter.skill1Cd > 0f)
        assertTrue("Skill1 should charge super gauge", heroAfter.superGauge > 0f)
        assertTrue(
            "Manual Skill1 should either deal damage or apply support",
            after.totalDamageDealt > before.totalDamageDealt ||
                heroAfter.atkBuffSec > 0f ||
                heroAfter.defBuffSec > 0f ||
                heroAfter.hasteBuffSec > 0f,
        )
    }

    @Test
    fun autoBattleClearsRuinsExpeditionWithRewardsAndUltimateCutIn() {
        val engine = PartyBattleEngine(
            stage = PartyStageKind.RuinsExpedition,
            partyCharacterIds = listOf(2, 5, 0, 4, 6), // Rin (Fire) + Uni (Healer) + Aoi + Akane + Kolobok
            heroLevel = 6,
            seed = 101L,
        )
        engine.toggleAutoBattle()
        engine.toggleSpeed() // 2x speed

        var sawCutIn = false
        var steps = 0
        while (!engine.isFinished && steps < 4000) {
            engine.step(0.05f)
            if (engine.snapshot().cutIn != null) {
                sawCutIn = true
            }
            steps++
        }

        assertTrue("Battle should finish within time limit", engine.isFinished)
        val result = engine.buildResult()
        assertEquals(PartyBattleMode.StageWaves, result.mode)
        assertTrue("Squad should defeat Ruins Expedition", result.victory)
        assertTrue("Should earn 1..3 stars", result.stars in 1..3)
        assertTrue("Should earn coins and XP", result.coinsEarned > 0 && result.xpEarned > 0)
        assertTrue("Should trigger at least one anime Ultimate cut-in", sawCutIn)
    }

    @Test
    fun damageArenaCompletesAtSixtySecondsWithRankAndRewards() {
        val engine = PartyBattleEngine(
            stage = PartyStageKind.ArenaGolem,
            partyCharacterIds = listOf(2, 4, 5, 0, 7),
            heroLevel = 5,
            seed = 77L,
        )
        engine.toggleAutoBattle()
        engine.toggleSpeed()

        var steps = 0
        while (!engine.isFinished && steps < 3000) {
            engine.step(0.05f)
            steps++
        }

        assertTrue("Arena should complete at 60s", engine.isFinished)
        val snap = engine.snapshot()
        assertEquals(PartyBattlePhase.ArenaComplete, snap.phase)

        val result = engine.buildResult()
        assertEquals(PartyBattleMode.DamageArena, result.mode)
        assertTrue("Arena completion counts as victory", result.victory)
        assertNotNull("Arena must produce a rank C..SS", result.arenaRank)
        assertTrue("Squad must deal substantial damage in 60s", result.totalDamageDealt > 0)
        assertTrue("Arena must award coins and XP", result.coinsEarned > 0 && result.xpEarned > 0)
    }

    @Test
    fun reserveHeroSubstitutesAutomaticallyWhenFrontlineFalls() {
        // Under-leveled frontline against Dragon Lair so at least one heroine falls and triggers a sub-in.
        val engine = PartyBattleEngine(
            stage = PartyStageKind.DragonLair,
            partyCharacterIds = listOf(0, 1, 2, 3, 4),
            heroLevel = 1,
            seed = 13L,
        )
        val initialReserve = engine.snapshot().reserveIds
        assertEquals(listOf(3, 4), initialReserve)

        var sawSubIn = false
        var steps = 0
        while (!engine.isFinished && steps < 4000) {
            val sounds = engine.step(0.05f)
            if (PartySoundEvent.HeroSubIn in sounds) {
                sawSubIn = true
                break
            }
            steps++
        }

        assertTrue("Expected reserve heroine to rush in when a frontline heroine falls", sawSubIn)
        val afterSnap = engine.snapshot()
        assertTrue(
            "Reserve count should shrink after substitution",
            afterSnap.reserveIds.size < initialReserve.size,
        )
        assertTrue(
            "Frontline should now contain first reserve heroine (id=3)",
            afterSnap.frontline.any { it.characterId == 3 },
        )
    }

    @Test
    fun pauseFreezesSimulationUntilResumed() {
        val engine = PartyBattleEngine(
            stage = PartyStageKind.ForestAmbush,
            partyCharacterIds = PartyBattleCatalog.defaultPartyIds(0),
            heroLevel = 2,
            seed = 5L,
        )
        engine.step(0.1f)
        val beforePause = engine.snapshot()

        engine.setPaused(true)
        assertEquals(PartyBattlePhase.Paused, engine.snapshot().phase)
        engine.step(1.0f)
        val whilePaused = engine.snapshot()
        assertEquals(beforePause.elapsedSec, whilePaused.elapsedSec, 0.0001f)

        engine.setPaused(false)
        assertFalse(engine.snapshot().phase == PartyBattlePhase.Paused)
        engine.step(0.1f)
        assertTrue(engine.snapshot().elapsedSec > beforePause.elapsedSec)
    }

    @Test
    fun recommendedPartyPrioritizesStageWeaknessAndSkillSpawnsVfx() {
        val forestSquad = PartyBattleCatalog.recommendedPartyForStage(PartyStageKind.ForestAmbush)
        assertEquals(PartyBattleCatalog.MAX_PARTY_SIZE, forestSquad.size)
        val frontlineElements = forestSquad.take(PartyBattleCatalog.FRONTLINE_SIZE)
            .map { PartyBattleCatalog.heroSpec(it).element }
        assertTrue(
            "ForestAmbush auto-squad should include Fire heroines countering weakness",
            frontlineElements.contains(PartyStageKind.ForestAmbush.weakness),
        )

        val engine = PartyBattleEngine(
            stage = PartyStageKind.ForestAmbush,
            partyCharacterIds = forestSquad,
            heroLevel = 3,
            seed = 7L,
        )
        for (i in 0 until 120) {
            engine.step(0.05f)
            val ready = engine.readyHeroSlot()
            if (ready != null) {
                engine.triggerAction(ready, PartyActionSlot.Skill1)
                break
            }
        }
        assertTrue("Casting a skill should spawn a live VFX animation", engine.snapshot().vfxList.isNotEmpty())
    }

    @Test
    fun stageGeometryGroundsAllUnitsAndScalesBoldlyInPortraitAndLandscape() {
        val portrait = computePartyStageGeometry(canvasW = 1080f, canvasH = 1200f)
        val landscape = computePartyStageGeometry(canvasW = 2200f, canvasH = 720f)
        val tightLandscape = computePartyStageGeometry(canvasW = 2200f, canvasH = 420f)

        // Landscape characters must never shrink to tiny specks
        assertTrue("Landscape unitH (${landscape.unitH}) must be bold (>= 200px)", landscape.unitH >= 200f)
        assertTrue("Portrait unitH (${portrait.unitH}) must be bold (>= 200px)", portrait.unitH >= 200f)

        for ((label, geom, w) in listOf(
            Triple("portrait", portrait, 1080f),
            Triple("landscape", landscape, 2200f),
            Triple("tightLandscape", tightLandscape, 2200f),
        )) {
            val bgFloorTop = geom.bgTop + geom.bgH * 0.65f
            for (slot in 0..2) {
                val hFoot = heroSlotFoot(slot, w, geom)
                assertTrue(
                    "$label hero slot $slot y=${hFoot.y} must stand on backdrop floor (>= $bgFloorTop)",
                    hFoot.y >= bgFloorTop - 1f,
                )
                assertTrue(
                    "$label hero slot $slot y=${hFoot.y} must stay inside floor [${geom.floorBackY}..${geom.floorFrontY}]",
                    hFoot.y in geom.floorBackY..geom.floorFrontY,
                )
                val eFoot = enemySlotFoot(slot, 3, w, geom)
                assertTrue(
                    "$label enemy slot $slot y=${eFoot.y} must stand on backdrop floor (>= $bgFloorTop)",
                    eFoot.y >= bgFloorTop - 1f,
                )
            }
        }
    }
}
