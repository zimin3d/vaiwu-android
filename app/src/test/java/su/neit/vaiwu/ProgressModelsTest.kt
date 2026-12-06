package su.neit.vaiwu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressModelsTest {

    @Test
    fun achievementCatalogHasUniqueIdsAndPositiveTargetsAndRewards() {
        val ids = AchievementCatalog.all.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
        assertTrue("Catalog should include at least 20 achievements", ids.size >= 20)
        for (def in AchievementCatalog.all) {
            assertTrue("${def.id} target must be > 0", def.target > 0)
            assertTrue("${def.id} rewardCoins must be > 0", def.rewardCoins > 0)
        }
    }

    @Test
    fun evaluateUnlocksAchievementsAtThresholdsAndTracksClaimed() {
        val stats = ProfileStats(
            careActions = 5,
            coinsEarned = 150,
            battlesWon = 1,
            dungeonsCleared = 1,
            survivalBestTimeSec = 90,
            survivalTotalEvolutions = 1,
            rpsBestStreak = 3,
            chatMessagesSent = 1,
        )
        val evaluated = AchievementCatalog.evaluate(stats, claimedIds = setOf("care_first_steps"))
        val byId = evaluated.associateBy { it.definition.id }

        assertTrue(byId["care_first_steps"]!!.unlocked)
        assertTrue(byId["care_first_steps"]!!.claimed)
        assertTrue(byId["eco_100"]!!.unlocked)
        assertFalse(byId["eco_100"]!!.claimed)
        assertFalse(byId["eco_1000"]!!.unlocked)
        assertTrue(byId["battle_first"]!!.unlocked)
        assertTrue(byId["battle_dungeon"]!!.unlocked)
        assertTrue(byId["surv_1min"]!!.unlocked)
        assertTrue(byId["surv_evo_1"]!!.unlocked)
        assertTrue(byId["mini_rps_streak"]!!.unlocked)
        assertTrue(byId["chat_first"]!!.unlocked)
    }

    @Test
    fun liveMilestonesDetectPerfectCareDaysAndFullEquipment() {
        val pet = PetSnapshot(
            characterId = 0,
            characterName = "Aoi",
            petName = "Aoi",
            hunger = 95f,
            happiness = 92f,
            energy = 91f,
            discipline = 94f,
            weightKg = 45f,
            ageSeconds = 86_400 * 6, // Day 7
            coins = 200,
            emotionId = Emotion.Happy,
            lifeState = LifeState.Awake,
            isSick = false,
        )
        val inv = InventorySnapshot(
            level = 5,
            xp = 10,
            xpNext = 100,
            hp = 100,
            hpMax = 100,
            mp = 50,
            mpMax = 50,
            potions = 2,
            mpPotions = 2,
            strength = 10,
            vitality = 10,
            agility = 10,
            magic = 10,
            luck = 10,
            statPoints = 0,
            equipment = arrayOf(
                EquipmentSnapshot(0, 0, "Sword", "", true, true, 10),
                EquipmentSnapshot(4, 1, "Vest", "", true, true, 10),
                EquipmentSnapshot(6, 2, "Charm", "", true, true, 10),
            ),
        )
        val updated = ProfileStats().withLiveMilestones(pet, inv)
        assertEquals(7, updated.maxDaysTogether)
        assertTrue(updated.perfectCareReached)
        assertTrue(updated.fullEquipReached)
    }

    @Test
    fun progressStoreRoundTripsJsonCleanly() {
        val original = ProgressStore.StoredProgress(
            stats = ProfileStats(
                careActions = 12,
                feeds = 8,
                coinsEarned = 340,
                potionsBought = 4,
                battlesWon = 3,
                dungeonsCleared = 1,
                survivalRuns = 2,
                survivalWins = 1,
                survivalBestTimeSec = 240,
                survivalTotalKills = 185,
                survivalBestKills = 110,
                survivalTotalEvolutions = 2,
                survivalBestEvolutions = 2,
                rpsBestStreak = 4,
                chatMessagesSent = 9,
            ),
            claimedIds = setOf("care_first_steps", "battle_first"),
            announcedIds = setOf("care_first_steps", "battle_first", "surv_win"),
        )
        val decoded = ProgressStore.decode(ProgressStore.encode(original))
        assertEquals(original, decoded)
    }

    @Test
    fun progressStoreHandlesPartialJsonAndUnknownFields() {
        val raw = """
            {
              "careActions": 7,
              "perfectCareReached": true,
              "maxDaysTogether": 0,
              "futureField": {"nested": [1, 2, null]},
              "claimed": ["care_first_steps", ""]
            }
        """.trimIndent()
        val decoded = ProgressStore.decode(raw)
        assertEquals(7, decoded.stats.careActions)
        assertTrue(decoded.stats.perfectCareReached)
        assertEquals(1, decoded.stats.maxDaysTogether)
        assertEquals(setOf("care_first_steps"), decoded.claimedIds)
        assertEquals(emptySet<String>(), decoded.announcedIds)
    }
}
