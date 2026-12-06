package su.neit.vaiwu

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Progress focus screen hosting lifetime usage statistics and multi-mode
 * achievements with claimable coin rewards.
 */
@Composable
fun ProgressScreen(
    state: ProgressUiState,
    onClaimAchievement: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedCategory by remember { mutableStateOf<AchievementCategory?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(VaiwuSpacing.screenPadding),
        verticalArrangement = Arrangement.spacedBy(VaiwuSpacing.medium),
    ) {
        // Header summary + primary tab switch
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(VaiwuSpacing.small)) {
                FilterChip(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    label = { Text(stringResource(R.string.progress_tab_achievements)) },
                )
                FilterChip(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    label = { Text(stringResource(R.string.progress_tab_stats)) },
                )
            }
            Text(
                text = stringResource(R.string.progress_summary_badge, state.unlockedCount, state.totalCount),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = VaiwuColors.accent,
            )
        }

        if (selectedTab == 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
            ) {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { selectedCategory = null },
                    label = { Text(stringResource(R.string.progress_filter_all)) },
                )
                AchievementCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(stringResource(categoryLabelRes(cat))) },
                    )
                }
            }

            val visible = remember(state.achievements, selectedCategory) {
                val filtered = if (selectedCategory == null) {
                    state.achievements
                } else {
                    state.achievements.filter { it.definition.category == selectedCategory }
                }
                filtered.sortedWith(
                    compareByDescending<AchievementState> { it.unlocked && !it.claimed }
                        .thenByDescending { it.unlocked }
                        .thenByDescending { it.fraction },
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
            ) {
                items(visible, key = { it.definition.id }) { item ->
                    AchievementCard(
                        item = item,
                        onClaim = { onClaimAchievement(item.definition.id) },
                    )
                }
            }
        } else {
            StatsContent(
                stats = state.stats,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun AchievementCard(
    item: AchievementState,
    onClaim: () -> Unit,
) {
    val def = item.definition
    val borderColor = when {
        item.unlocked && !item.claimed -> Color(Palette.Accent)
        item.claimed -> Color(Palette.Secondary).copy(alpha = 0.7f)
        else -> Color(Palette.OutlineMuted)
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(VaiwuRadius.card),
        colors = CardDefaults.cardColors(
            containerColor = if (item.unlocked && !item.claimed) {
                Color(Palette.PrimaryContainer).copy(alpha = 0.55f)
            } else {
                Color(Palette.Surface)
            },
        ),
        border = BorderStroke(if (item.unlocked && !item.claimed) 1.5.dp else 1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(VaiwuSpacing.medium),
            verticalArrangement = Arrangement.spacedBy(VaiwuSpacing.xs),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(def.titleRes),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (item.unlocked) Color(Palette.TextPrimary) else Color(Palette.TextSecondary),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${item.current}/${def.target}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (item.unlocked) Color(Palette.Secondary) else Color(Palette.TextSecondary),
                )
            }
            Text(
                text = stringResource(def.descRes),
                style = MaterialTheme.typography.bodySmall,
                color = Color(Palette.TextSecondary),
            )
            LinearProgressIndicator(
                progress = { item.fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = if (item.unlocked) Color(Palette.Secondary) else Color(Palette.Primary),
                trackColor = Color(Palette.SurfaceVariant),
            )
            Spacer(Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when {
                    item.unlocked && !item.claimed -> {
                        VaiwuPrimaryButton(
                            text = stringResource(R.string.progress_claim_reward, def.rewardCoins),
                            onClick = onClaim,
                            modifier = Modifier.heightIn(min = VaiwuSizes.minTouchTarget),
                        )
                    }
                    item.claimed -> {
                        Surface(
                            shape = RoundedCornerShape(VaiwuRadius.pill),
                            color = Color(Palette.Secondary).copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, Color(Palette.Secondary).copy(alpha = 0.5f)),
                        ) {
                            Text(
                                text = stringResource(R.string.progress_claimed),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(Palette.Secondary),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                    else -> {
                        Text(
                            text = "+${def.rewardCoins}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = VaiwuColors.accent,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatsContent(
    stats: ProfileStats,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(VaiwuSpacing.medium),
    ) {
        item(key = "care") {
            SectionCard(title = stringResource(R.string.stats_section_care)) {
                StatValueRow(stringResource(R.string.stats_days_together), "${stats.maxDaysTogether}")
                StatValueRow(stringResource(R.string.stats_care_total), "${stats.careActions}")
                StatValueRow(stringResource(R.string.stats_feeds), "${stats.feeds}")
                StatValueRow(stringResource(R.string.stats_hugs_talks), "${stats.hugsAndTalks}")
                StatValueRow(stringResource(R.string.stats_cures), "${stats.cures}")
            }
        }
        item(key = "economy") {
            SectionCard(title = stringResource(R.string.stats_section_economy)) {
                StatValueRow(stringResource(R.string.stats_coins_earned), "${stats.coinsEarned}")
                StatValueRow(stringResource(R.string.stats_coins_spent), "${stats.coinsSpent}")
                StatValueRow(stringResource(R.string.stats_items_bought), "${stats.itemsBought}")
                StatValueRow(stringResource(R.string.stats_potions_bought), "${stats.potionsBought}")
            }
        }
        item(key = "battle") {
            SectionCard(title = stringResource(R.string.stats_section_battle)) {
                StatValueRow(stringResource(R.string.stats_battles_won), "${stats.battlesWon}")
                StatValueRow(stringResource(R.string.stats_battles_lost), "${stats.battlesLost}")
                StatValueRow(stringResource(R.string.stats_dungeons_cleared), "${stats.dungeonsCleared}")
                StatValueRow(stringResource(R.string.stats_flawless_wins), "${stats.flawlessBattleWins}")
            }
        }
        item(key = "survival") {
            SectionCard(title = stringResource(R.string.stats_section_survival)) {
                StatValueRow(stringResource(R.string.stats_survival_runs), "${stats.survivalRuns}")
                StatValueRow(stringResource(R.string.stats_survival_wins), "${stats.survivalWins}")
                StatValueRow(stringResource(R.string.stats_survival_best_time), formatDurationSec(stats.survivalBestTimeSec))
                StatValueRow(stringResource(R.string.stats_survival_kills), "${stats.survivalTotalKills}")
                StatValueRow(stringResource(R.string.stats_survival_best_kills), "${stats.survivalBestKills}")
                StatValueRow(stringResource(R.string.stats_survival_evolutions), "${stats.survivalTotalEvolutions}")
            }
        }
        item(key = "minigames") {
            SectionCard(title = stringResource(R.string.stats_section_minigames)) {
                StatValueRow(stringResource(R.string.stats_minigames_won), "${stats.miniGamesWon}")
                StatValueRow(stringResource(R.string.stats_rps_streak), "${stats.rpsBestStreak}")
                StatValueRow(stringResource(R.string.stats_chat_messages), "${stats.chatMessagesSent}")
            }
        }
    }
}

@Composable
private fun StatValueRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = Color(Palette.TextSecondary),
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = Color(Palette.TextPrimary),
        )
    }
}

private fun formatDurationSec(totalSec: Int): String {
    val safe = totalSec.coerceAtLeast(0)
    return "%02d:%02d".format(safe / 60, safe % 60)
}

private fun categoryLabelRes(category: AchievementCategory): Int = when (category) {
    AchievementCategory.Care -> R.string.progress_filter_care
    AchievementCategory.Economy -> R.string.progress_filter_economy
    AchievementCategory.Battle -> R.string.progress_filter_battle
    AchievementCategory.Survival -> R.string.progress_filter_survival
    AchievementCategory.MiniGames -> R.string.progress_filter_minigames
}
