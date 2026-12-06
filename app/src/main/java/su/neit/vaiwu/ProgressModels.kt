package su.neit.vaiwu

import kotlin.math.max

/** Category tabs for filtering achievements on [ProgressScreen]. */
enum class AchievementCategory {
    Care,
    Economy,
    Battle,
    Survival,
    MiniGames,
}

/**
 * Cumulative lifetime usage and gameplay statistics persisted across sessions.
 * Pure Kotlin data class so all evaluation and serialization logic is unit-testable.
 */
data class ProfileStats(
    val careActions: Int = 0,
    val feeds: Int = 0,
    val hugsAndTalks: Int = 0,
    val cures: Int = 0,
    val maxDaysTogether: Int = 1,
    val perfectCareReached: Boolean = false,
    val coinsEarned: Int = 0,
    val coinsSpent: Int = 0,
    val itemsBought: Int = 0,
    val potionsBought: Int = 0,
    val fullEquipReached: Boolean = false,
    val battlesWon: Int = 0,
    val battlesLost: Int = 0,
    val dungeonsCleared: Int = 0,
    val flawlessBattleWins: Int = 0,
    val survivalRuns: Int = 0,
    val survivalWins: Int = 0,
    val survivalBestTimeSec: Int = 0,
    val survivalTotalKills: Int = 0,
    val survivalBestKills: Int = 0,
    val survivalTotalEvolutions: Int = 0,
    val survivalBestEvolutions: Int = 0,
    val miniGamesWon: Int = 0,
    val rpsCurrentStreak: Int = 0,
    val rpsBestStreak: Int = 0,
    val chatMessagesSent: Int = 0,
) {
    /** Updates snapshot-derived milestones (days together, all 4 stats > 90, full 3-slot equipment). */
    fun withLiveMilestones(pet: PetSnapshot?, inventory: InventorySnapshot?): ProfileStats {
        var next = this
        if (pet != null) {
            val day = (pet.ageSeconds / 86_400 + 1).coerceAtLeast(1)
            val allHigh = pet.hunger >= 90f &&
                pet.happiness >= 90f &&
                pet.energy >= 90f &&
                pet.discipline >= 90f
            next = next.copy(
                maxDaysTogether = max(next.maxDaysTogether, day),
                perfectCareReached = next.perfectCareReached || allHigh,
            )
        }
        if (inventory != null) {
            val equippedSlots = inventory.equipment
                .filter { it.equipped }
                .map { it.slot }
                .toSet()
            if (equippedSlots.size >= 3) {
                next = next.copy(fullEquipReached = true)
            }
        }
        return next
    }
}

/** Static definition of one achievement across any game mode. */
data class AchievementDefinition(
    val id: String,
    val category: AchievementCategory,
    val titleRes: Int,
    val descRes: Int,
    val target: Int,
    val rewardCoins: Int,
    val progressOf: (ProfileStats) -> Int,
)

/** Evaluated live state of one achievement for rendering and reward claiming. */
data class AchievementState(
    val definition: AchievementDefinition,
    val current: Int,
    val unlocked: Boolean,
    val claimed: Boolean,
) {
    val fraction: Float
        get() = if (definition.target <= 0) 1f else (current.toFloat() / definition.target).coerceIn(0f, 1f)
}

/** Combined UI state consumed by [ProgressScreen], [HomeScreen], and [PetScreen]. */
data class ProgressUiState(
    val stats: ProfileStats = ProfileStats(),
    val achievements: List<AchievementState> = AchievementCatalog.evaluate(ProfileStats(), emptySet()),
) {
    val unlockedCount: Int get() = achievements.count { it.unlocked }
    val totalCount: Int get() = achievements.size
    val unclaimedCount: Int get() = achievements.count { it.unlocked && !it.claimed }
}

/** Single source of truth for all 24 achievements across Care, Economy, Battle, Survival, MiniGames & Chat. */
object AchievementCatalog {
    val all: List<AchievementDefinition> = listOf(
        // Care
        AchievementDefinition(
            id = "care_first_steps",
            category = AchievementCategory.Care,
            titleRes = R.string.ach_care_day1_title,
            descRes = R.string.ach_care_day1_desc,
            target = 5,
            rewardCoins = 15,
            progressOf = { it.careActions },
        ),
        AchievementDefinition(
            id = "care_week",
            category = AchievementCategory.Care,
            titleRes = R.string.ach_care_week_title,
            descRes = R.string.ach_care_week_desc,
            target = 7,
            rewardCoins = 50,
            progressOf = { it.maxDaysTogether },
        ),
        AchievementDefinition(
            id = "care_perfect",
            category = AchievementCategory.Care,
            titleRes = R.string.ach_care_perfect_title,
            descRes = R.string.ach_care_perfect_desc,
            target = 1,
            rewardCoins = 30,
            progressOf = { if (it.perfectCareReached) 1 else 0 },
        ),
        AchievementDefinition(
            id = "care_chef",
            category = AchievementCategory.Care,
            titleRes = R.string.ach_care_gourmet_title,
            descRes = R.string.ach_care_gourmet_desc,
            target = 25,
            rewardCoins = 35,
            progressOf = { it.feeds },
        ),
        AchievementDefinition(
            id = "care_doctor",
            category = AchievementCategory.Care,
            titleRes = R.string.ach_care_doctor_title,
            descRes = R.string.ach_care_doctor_desc,
            target = 5,
            rewardCoins = 30,
            progressOf = { it.cures },
        ),
        // Economy
        AchievementDefinition(
            id = "eco_100",
            category = AchievementCategory.Economy,
            titleRes = R.string.ach_eco_100_title,
            descRes = R.string.ach_eco_100_desc,
            target = 100,
            rewardCoins = 20,
            progressOf = { it.coinsEarned },
        ),
        AchievementDefinition(
            id = "eco_1000",
            category = AchievementCategory.Economy,
            titleRes = R.string.ach_eco_1000_title,
            descRes = R.string.ach_eco_1000_desc,
            target = 1000,
            rewardCoins = 80,
            progressOf = { it.coinsEarned },
        ),
        AchievementDefinition(
            id = "eco_full_equip",
            category = AchievementCategory.Economy,
            titleRes = R.string.ach_eco_equip_title,
            descRes = R.string.ach_eco_equip_desc,
            target = 1,
            rewardCoins = 40,
            progressOf = { if (it.fullEquipReached) 1 else 0 },
        ),
        AchievementDefinition(
            id = "eco_alchemist",
            category = AchievementCategory.Economy,
            titleRes = R.string.ach_eco_alchemist_title,
            descRes = R.string.ach_eco_alchemist_desc,
            target = 10,
            rewardCoins = 35,
            progressOf = { it.potionsBought },
        ),
        // Battle & Dungeon
        AchievementDefinition(
            id = "battle_first",
            category = AchievementCategory.Battle,
            titleRes = R.string.ach_battle_first_title,
            descRes = R.string.ach_battle_first_desc,
            target = 1,
            rewardCoins = 20,
            progressOf = { it.battlesWon },
        ),
        AchievementDefinition(
            id = "battle_ten",
            category = AchievementCategory.Battle,
            titleRes = R.string.ach_battle_ten_title,
            descRes = R.string.ach_battle_ten_desc,
            target = 10,
            rewardCoins = 50,
            progressOf = { it.battlesWon },
        ),
        AchievementDefinition(
            id = "battle_dungeon",
            category = AchievementCategory.Battle,
            titleRes = R.string.ach_battle_dungeon_title,
            descRes = R.string.ach_battle_dungeon_desc,
            target = 1,
            rewardCoins = 45,
            progressOf = { it.dungeonsCleared },
        ),
        AchievementDefinition(
            id = "battle_flawless",
            category = AchievementCategory.Battle,
            titleRes = R.string.ach_battle_flawless_title,
            descRes = R.string.ach_battle_flawless_desc,
            target = 1,
            rewardCoins = 40,
            progressOf = { it.flawlessBattleWins },
        ),
        AchievementDefinition(
            id = "battle_dungeons_5",
            category = AchievementCategory.Battle,
            titleRes = R.string.ach_battle_dungeons5_title,
            descRes = R.string.ach_battle_dungeons5_desc,
            target = 5,
            rewardCoins = 90,
            progressOf = { it.dungeonsCleared },
        ),
        // Survival
        AchievementDefinition(
            id = "surv_1min",
            category = AchievementCategory.Survival,
            titleRes = R.string.ach_surv_1min_title,
            descRes = R.string.ach_surv_1min_desc,
            target = 60,
            rewardCoins = 20,
            progressOf = { it.survivalBestTimeSec },
        ),
        AchievementDefinition(
            id = "surv_win",
            category = AchievementCategory.Survival,
            titleRes = R.string.ach_surv_win_title,
            descRes = R.string.ach_surv_win_desc,
            target = 1,
            rewardCoins = 60,
            progressOf = { it.survivalWins },
        ),
        AchievementDefinition(
            id = "surv_100_run",
            category = AchievementCategory.Survival,
            titleRes = R.string.ach_surv_100_title,
            descRes = R.string.ach_surv_100_desc,
            target = 100,
            rewardCoins = 35,
            progressOf = { it.survivalBestKills },
        ),
        AchievementDefinition(
            id = "surv_1000_total",
            category = AchievementCategory.Survival,
            titleRes = R.string.ach_surv_1000_title,
            descRes = R.string.ach_surv_1000_desc,
            target = 1000,
            rewardCoins = 100,
            progressOf = { it.survivalTotalKills },
        ),
        AchievementDefinition(
            id = "surv_evo_1",
            category = AchievementCategory.Survival,
            titleRes = R.string.ach_surv_evo1_title,
            descRes = R.string.ach_surv_evo1_desc,
            target = 1,
            rewardCoins = 35,
            progressOf = { it.survivalTotalEvolutions },
        ),
        AchievementDefinition(
            id = "surv_evo_3_run",
            category = AchievementCategory.Survival,
            titleRes = R.string.ach_surv_evo3_title,
            descRes = R.string.ach_surv_evo3_desc,
            target = 3,
            rewardCoins = 80,
            progressOf = { it.survivalBestEvolutions },
        ),
        // Mini-games & Chat
        AchievementDefinition(
            id = "mini_rps_streak",
            category = AchievementCategory.MiniGames,
            titleRes = R.string.ach_mini_rps_title,
            descRes = R.string.ach_mini_rps_desc,
            target = 3,
            rewardCoins = 25,
            progressOf = { it.rpsBestStreak },
        ),
        AchievementDefinition(
            id = "mini_10_wins",
            category = AchievementCategory.MiniGames,
            titleRes = R.string.ach_mini_10_title,
            descRes = R.string.ach_mini_10_desc,
            target = 10,
            rewardCoins = 40,
            progressOf = { it.miniGamesWon },
        ),
        AchievementDefinition(
            id = "chat_first",
            category = AchievementCategory.MiniGames,
            titleRes = R.string.ach_chat_first_title,
            descRes = R.string.ach_chat_first_desc,
            target = 1,
            rewardCoins = 10,
            progressOf = { it.chatMessagesSent },
        ),
        AchievementDefinition(
            id = "chat_50",
            category = AchievementCategory.MiniGames,
            titleRes = R.string.ach_chat_50_title,
            descRes = R.string.ach_chat_50_desc,
            target = 50,
            rewardCoins = 45,
            progressOf = { it.chatMessagesSent },
        ),
    )

    fun evaluate(stats: ProfileStats, claimedIds: Set<String>): List<AchievementState> =
        all.map { def ->
            val current = def.progressOf(stats).coerceAtLeast(0).coerceAtMost(def.target)
            AchievementState(
                definition = def,
                current = current,
                unlocked = current >= def.target,
                claimed = def.id in claimedIds,
            )
        }
}
