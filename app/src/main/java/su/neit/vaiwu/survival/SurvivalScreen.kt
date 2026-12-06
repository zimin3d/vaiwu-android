package su.neit.vaiwu.survival

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import su.neit.vaiwu.Palette
import su.neit.vaiwu.R
import su.neit.vaiwu.VaiwuColors
import su.neit.vaiwu.VaiwuPrimaryButton
import su.neit.vaiwu.VaiwuRadius
import su.neit.vaiwu.VaiwuSecondaryButton
import su.neit.vaiwu.VaiwuSpacing
import su.neit.vaiwu.combat.elementColorArgb
import kotlin.math.ceil
import kotlin.math.max

private const val NANOS_PER_SECOND = 1_000_000_000f
private const val HIT_SFX_THROTTLE_NS = 90_000_000L

/**
 * Real-time Survival mode screen hosting the 60 FPS frame loop, floating
 * joystick canvas, HUD, level-up upgrade picker, pause menu, and results card.
 */
@Composable
fun SurvivalScreen(
    engine: SurvivalEngine,
    onSoundEvent: (SurvivalSoundEvent) -> Unit,
    onFinished: (SurvivalResult) -> Unit,
    onPlayAgain: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var snapshot by remember(engine) { mutableStateOf(engine.snapshot()) }
    var settled by remember(engine) { mutableStateOf(false) }

    var inputX by remember(engine) { mutableFloatStateOf(0f) }
    var inputY by remember(engine) { mutableFloatStateOf(0f) }
    var viewHalfW by remember(engine) { mutableFloatStateOf(260f) }
    var viewHalfH by remember(engine) { mutableFloatStateOf(420f) }
    var lastHitSoundNs by remember(engine) { mutableLongStateOf(0L) }

    val currentOnSound by rememberUpdatedState(onSoundEvent)
    val currentOnFinished by rememberUpdatedState(onFinished)

    LaunchedEffect(engine) {
        var lastFrameNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                if (engine.currentPhase != SurvivalPhase.Running) {
                    lastFrameNs = 0L
                    inputX = 0f
                    inputY = 0f
                    return@withFrameNanos
                }
                if (lastFrameNs != 0L) {
                    val dt = (frameNs - lastFrameNs) / NANOS_PER_SECOND
                    val events = engine.step(dt, inputX, inputY, viewHalfW, viewHalfH)
                    if (events.isNotEmpty()) {
                        for (ev in events) {
                            if (ev == SurvivalSoundEvent.Hit || ev == SurvivalSoundEvent.Pickup) {
                                if (frameNs - lastHitSoundNs >= HIT_SFX_THROTTLE_NS) {
                                    lastHitSoundNs = frameNs
                                    currentOnSound(ev)
                                }
                            } else {
                                currentOnSound(ev)
                            }
                        }
                    }
                    val nextSnap = engine.snapshot()
                    snapshot = nextSnap
                    val res = nextSnap.result
                    if (res != null && !settled) {
                        settled = true
                        currentOnFinished(res)
                    }
                }
                lastFrameNs = frameNs
            }
        }
    }

    Box(modifier = modifier.fillMaxSize().background(Color(Palette.Background))) {
        // 1. Playfield + floating joystick
        SurvivalCanvas(
            snapshot = snapshot,
            onJoystickInput = { x, y ->
                inputX = x
                inputY = y
            },
            onViewportChanged = { hw, hh ->
                viewHalfW = hw
                viewHalfH = hh
            },
            modifier = Modifier.fillMaxSize(),
        )

        // 2. Top HUD (XP bar, timer, kills, coins, pause, boss HP)
        SurvivalTopHud(
            snapshot = snapshot,
            onPause = {
                engine.setPaused(true)
                snapshot = engine.snapshot()
            },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(),
        )

        // 3. Bottom HUD (HP + weapons/passives on left; Potion + Active Skill on right)
        if (snapshot.phase == SurvivalPhase.Running) {
            SurvivalBottomHud(
                snapshot = snapshot,
                onTriggerSkill = {
                    val ev = engine.triggerActiveSkill()
                    if (ev != null) {
                        currentOnSound(ev)
                        snapshot = engine.snapshot()
                    }
                },
                onUsePotion = {
                    val ev = engine.useHpPotion()
                    if (ev != null) {
                        currentOnSound(ev)
                        snapshot = engine.snapshot()
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(VaiwuSpacing.medium),
            )
        }

        // 4. Overlays: LevelUp, Paused, Victory / Defeat
        when (snapshot.phase) {
            SurvivalPhase.LevelUp -> LevelUpOverlay(
                runLevel = snapshot.runLevel,
                options = snapshot.pendingUpgrades,
                onSelect = { idx ->
                    if (engine.chooseUpgrade(idx)) {
                        snapshot = engine.snapshot()
                    }
                },
            )
            SurvivalPhase.Paused -> PauseOverlay(
                snapshot = snapshot,
                onResume = {
                    engine.setPaused(false)
                    snapshot = engine.snapshot()
                },
                onExit = onExit,
            )
            SurvivalPhase.Victory,
            SurvivalPhase.Defeat,
            -> {
                val res = snapshot.result ?: engine.buildResult()
                ResultOverlay(
                    result = res,
                    onPlayAgain = onPlayAgain,
                    onExit = onExit,
                )
            }
            SurvivalPhase.Running -> Unit
        }
    }
}

@Composable
private fun SurvivalTopHud(
    snapshot: SurvivalSnapshot,
    onPause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val xpFrac = (snapshot.runXp.toFloat() / max(1, snapshot.runXpNext)).coerceIn(0f, 1f)
    Column(modifier = modifier) {
        LinearProgressIndicator(
            progress = { xpFrac },
            modifier = Modifier.fillMaxWidth().height(6.dp),
            color = Color(Palette.Info),
            trackColor = Color(Palette.Surface),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(Palette.Background).copy(alpha = 0.72f))
                .padding(horizontal = VaiwuSpacing.medium, vertical = VaiwuSpacing.small),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.survival_hud_level, snapshot.runLevel),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = Color(Palette.Info),
            )
            Text(
                text = formatTimer(snapshot.elapsedSec),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color(Palette.TextPrimary),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
            ) {
                Text(
                    text = stringResource(R.string.survival_hud_kills, snapshot.kills),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(Palette.TextSecondary),
                )
                Text(
                    text = stringResource(R.string.survival_hud_coins, snapshot.coinsCollected),
                    style = MaterialTheme.typography.labelMedium,
                    color = VaiwuColors.accent,
                )
                Surface(
                    shape = RoundedCornerShape(VaiwuRadius.chip),
                    color = Color(Palette.SurfaceElevated),
                    border = BorderStroke(1.dp, Color(Palette.Outline)),
                    modifier = Modifier.clickable(onClick = onPause),
                ) {
                    Text(
                        text = stringResource(R.string.survival_pause_short),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(Palette.TextPrimary),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
        val bossHp = snapshot.bossHp
        val bossMaxHp = snapshot.bossMaxHp
        if (bossHp != null && bossMaxHp != null && bossMaxHp > 0) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(Palette.Background).copy(alpha = 0.75f))
                    .padding(horizontal = VaiwuSpacing.medium, vertical = 4.dp),
            ) {
                Text(
                    text = stringResource(R.string.survival_boss_bar, bossHp, bossMaxHp),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(Palette.Danger),
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(2.dp))
                LinearProgressIndicator(
                    progress = { (bossHp.toFloat() / bossMaxHp).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                    color = Color(Palette.Danger),
                    trackColor = Color(Palette.Surface),
                )
            }
        }
    }
}

@Composable
private fun SurvivalBottomHud(
    snapshot: SurvivalSnapshot,
    onTriggerSkill: () -> Unit,
    onUsePotion: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        // Left: HP + compact build summary
        Surface(
            shape = RoundedCornerShape(VaiwuRadius.card),
            color = Color(Palette.Surface).copy(alpha = 0.84f),
            border = BorderStroke(1.dp, Color(Palette.OutlineMuted)),
            modifier = Modifier.width(176.dp),
        ) {
            Column(
                modifier = Modifier.padding(VaiwuSpacing.small),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val hpFrac = (snapshot.hp.toFloat() / max(1, snapshot.maxHp)).coerceIn(0f, 1f)
                Text(
                    text = stringResource(R.string.survival_hud_hp, snapshot.hp, snapshot.maxHp),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (hpFrac < 0.30f) Color(Palette.Danger) else Color(Palette.TextPrimary),
                )
                LinearProgressIndicator(
                    progress = { hpFrac },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = if (hpFrac < 0.30f) Color(Palette.Danger) else Color(Palette.Secondary),
                    trackColor = Color(Palette.Background),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (slot in snapshot.weapons) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(elementColorArgb(slot.kind.element)).copy(alpha = 0.25f))
                                .border(1.5.dp, Color(elementColorArgb(slot.kind.element)), RoundedCornerShape(6.dp)),
                        ) {
                            Image(
                                painter = painterResource(weaponIconRes(slot.kind)),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Text(
                                text = "${slot.level}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(Palette.TextPrimary),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .background(Color(Palette.Background).copy(alpha = 0.78f), RoundedCornerShape(topStart = 4.dp))
                                    .padding(horizontal = 3.dp),
                            )
                        }
                    }
                }
            }
        }

        // Right: HP Potion button + Hero Active Skill button
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
        ) {
            val canPotion = snapshot.hpPotions > 0 && snapshot.hp < snapshot.maxHp
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(Color(Palette.Surface))
                    .border(
                        2.dp,
                        if (canPotion) Color(Palette.Secondary) else Color(Palette.OutlineMuted),
                        CircleShape,
                    )
                    .clickable(enabled = canPotion, onClick = onUsePotion),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.shop_hp_potion),
                    contentDescription = stringResource(R.string.survival_potion_short),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(if (canPotion) 1f else 0.35f),
                )
                Text(
                    text = "${snapshot.hpPotions}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (canPotion) Color(Palette.TextPrimary) else Color(Palette.TextSecondary),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .background(Color(Palette.Background).copy(alpha = 0.78f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }

            val skillReady = snapshot.skillCooldownRemaining <= 0f
            val skillColor = Color(elementColorArgb(snapshot.activeSkill.element))
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(Color(Palette.Surface))
                    .border(
                        2.5.dp,
                        if (skillReady) skillColor else skillColor.copy(alpha = 0.45f),
                        CircleShape,
                    )
                    .clickable(enabled = skillReady, onClick = onTriggerSkill),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(activeSkillIconRes(snapshot.activeSkill)),
                    contentDescription = stringResource(R.string.survival_skill_short),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(if (skillReady) 1f else 0.32f),
                )
                if (!skillReady) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(Palette.Background).copy(alpha = 0.52f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "${ceil(snapshot.skillCooldownRemaining).toInt()}s",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(Palette.TextPrimary),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LevelUpOverlay(
    runLevel: Int,
    options: List<SurvivalUpgradeOption>,
    onSelect: (Int) -> Unit,
) {
    // Brief grace delay prevents an accidental tap from the active thumb
    // immediately dismissing the level-up picker before the player can read it.
    var inputEnabled by remember(runLevel) { mutableStateOf(false) }
    LaunchedEffect(runLevel) {
        delay(350L)
        inputEnabled = true
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(Palette.Background).copy(alpha = 0.86f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            .padding(VaiwuSpacing.screenPadding),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
        ) {
            Text(
                text = stringResource(R.string.survival_levelup_title, runLevel),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = VaiwuColors.accent,
            )
            Text(
                text = stringResource(R.string.survival_levelup_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = Color(Palette.TextSecondary),
            )
            Spacer(Modifier.height(VaiwuSpacing.small))
            options.forEachIndexed { idx, option ->
                val accentColor = when (option) {
                    is SurvivalUpgradeOption.Weapon -> Color(elementColorArgb(option.kind.element))
                    is SurvivalUpgradeOption.Passive -> Color(Palette.Secondary)
                }
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = inputEnabled) { onSelect(idx) },
                    shape = RoundedCornerShape(VaiwuRadius.card),
                    colors = CardDefaults.cardColors(containerColor = Color(Palette.SurfaceElevated)),
                    border = BorderStroke(1.5.dp, accentColor),
                ) {
                    Row(
                        modifier = Modifier.padding(VaiwuSpacing.medium),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(VaiwuSpacing.medium),
                    ) {
                        Image(
                            painter = painterResource(upgradeIconRes(option)),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(1.dp, accentColor.copy(alpha = 0.7f), RoundedCornerShape(10.dp)),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(upgradeTitleRes(option)),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(Palette.TextPrimary),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(VaiwuSpacing.small))
                                Text(
                                    text = if (option.isNew) {
                                        stringResource(R.string.survival_upgrade_new)
                                    } else {
                                        stringResource(R.string.survival_upgrade_level, option.nextLevel)
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = accentColor,
                                )
                            }
                            Text(
                                text = stringResource(upgradeDescRes(option)),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(Palette.TextSecondary),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PauseOverlay(
    snapshot: SurvivalSnapshot,
    onResume: () -> Unit,
    onExit: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(Palette.Background).copy(alpha = 0.82f))
            .padding(VaiwuSpacing.screenPadding),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(VaiwuRadius.card),
            colors = CardDefaults.cardColors(containerColor = Color(Palette.Surface)),
            border = BorderStroke(1.dp, Color(Palette.Outline)),
        ) {
            Column(
                modifier = Modifier.padding(VaiwuSpacing.large),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(VaiwuSpacing.medium),
            ) {
                Text(
                    text = stringResource(R.string.survival_paused_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color(Palette.TextPrimary),
                )
                Text(
                    text = stringResource(
                        R.string.survival_paused_stats,
                        formatTimer(snapshot.elapsedSec),
                        snapshot.kills,
                        snapshot.coinsCollected,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(Palette.TextSecondary),
                    textAlign = TextAlign.Center,
                )
                VaiwuPrimaryButton(
                    text = stringResource(R.string.survival_resume),
                    onClick = onResume,
                    modifier = Modifier.fillMaxWidth(),
                )
                VaiwuSecondaryButton(
                    text = stringResource(R.string.survival_leave),
                    onClick = onExit,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun ResultOverlay(
    result: SurvivalResult,
    onPlayAgain: () -> Unit,
    onExit: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(Palette.Background).copy(alpha = 0.86f))
            .padding(VaiwuSpacing.screenPadding),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(VaiwuRadius.card),
            colors = CardDefaults.cardColors(containerColor = Color(Palette.Surface)),
            border = BorderStroke(
                1.5.dp,
                Color(if (result.victory) Palette.Secondary else Palette.Danger),
            ),
        ) {
            Column(
                modifier = Modifier.padding(VaiwuSpacing.large),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
            ) {
                Text(
                    text = stringResource(
                        if (result.victory) R.string.survival_result_victory else R.string.survival_result_defeat,
                    ),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color(if (result.victory) Palette.Secondary else Palette.Danger),
                )
                Spacer(Modifier.height(VaiwuSpacing.small))
                Text(
                    text = stringResource(
                        R.string.survival_result_summary,
                        formatTimer(result.elapsedSec),
                        result.kills,
                        result.runLevel,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(Palette.TextPrimary),
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(
                        R.string.survival_result_rewards,
                        result.coinsEarned,
                        result.xpEarned,
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VaiwuColors.accent,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(VaiwuSpacing.medium))
                VaiwuPrimaryButton(
                    text = stringResource(R.string.survival_play_again),
                    onClick = onPlayAgain,
                    modifier = Modifier.fillMaxWidth(),
                )
                VaiwuSecondaryButton(
                    text = stringResource(R.string.survival_return_home),
                    onClick = onExit,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private fun formatTimer(elapsedSec: Float): String {
    val total = elapsedSec.toInt().coerceAtLeast(0)
    val min = total / 60
    val sec = total % 60
    return "%02d:%02d".format(min, sec)
}

private fun upgradeTitleRes(option: SurvivalUpgradeOption): Int = when (option) {
    is SurvivalUpgradeOption.Weapon -> when (option.kind) {
        SurvivalWeaponKind.EnergyPulse -> R.string.survival_w_pulse
        SurvivalWeaponKind.BladeSlash -> R.string.survival_w_blade
        SurvivalWeaponKind.MagicBolt -> R.string.survival_w_bolt
        SurvivalWeaponKind.OrbitalSpheres -> R.string.survival_w_orbitals
        SurvivalWeaponKind.WindDaggers -> R.string.survival_w_daggers
        SurvivalWeaponKind.LightningStrike -> R.string.survival_w_lightning
        SurvivalWeaponKind.FireAura -> R.string.survival_w_aura
    }
    is SurvivalUpgradeOption.Passive -> when (option.kind) {
        SurvivalPassiveKind.SwiftBoots -> R.string.survival_p_boots
        SurvivalPassiveKind.SoulMagnet -> R.string.survival_p_magnet
        SurvivalPassiveKind.Haste -> R.string.survival_p_haste
        SurvivalPassiveKind.VitalHeart -> R.string.survival_p_heart
        SurvivalPassiveKind.ElementalPower -> R.string.survival_p_power
        SurvivalPassiveKind.Multishot -> R.string.survival_p_multishot
    }
}

private fun upgradeDescRes(option: SurvivalUpgradeOption): Int = when (option) {
    is SurvivalUpgradeOption.Weapon -> when (option.kind) {
        SurvivalWeaponKind.EnergyPulse -> R.string.survival_w_pulse_desc
        SurvivalWeaponKind.BladeSlash -> R.string.survival_w_blade_desc
        SurvivalWeaponKind.MagicBolt -> R.string.survival_w_bolt_desc
        SurvivalWeaponKind.OrbitalSpheres -> R.string.survival_w_orbitals_desc
        SurvivalWeaponKind.WindDaggers -> R.string.survival_w_daggers_desc
        SurvivalWeaponKind.LightningStrike -> R.string.survival_w_lightning_desc
        SurvivalWeaponKind.FireAura -> R.string.survival_w_aura_desc
    }
    is SurvivalUpgradeOption.Passive -> when (option.kind) {
        SurvivalPassiveKind.SwiftBoots -> R.string.survival_p_boots_desc
        SurvivalPassiveKind.SoulMagnet -> R.string.survival_p_magnet_desc
        SurvivalPassiveKind.Haste -> R.string.survival_p_haste_desc
        SurvivalPassiveKind.VitalHeart -> R.string.survival_p_heart_desc
        SurvivalPassiveKind.ElementalPower -> R.string.survival_p_power_desc
        SurvivalPassiveKind.Multishot -> R.string.survival_p_multishot_desc
    }
}

private fun weaponIconRes(kind: SurvivalWeaponKind): Int = when (kind) {
    SurvivalWeaponKind.EnergyPulse -> R.drawable.survival_icon_w_pulse
    SurvivalWeaponKind.BladeSlash -> R.drawable.survival_icon_w_blade
    SurvivalWeaponKind.MagicBolt -> R.drawable.survival_icon_w_bolt
    SurvivalWeaponKind.OrbitalSpheres -> R.drawable.survival_icon_w_orbitals
    SurvivalWeaponKind.WindDaggers -> R.drawable.survival_icon_w_daggers
    SurvivalWeaponKind.LightningStrike -> R.drawable.survival_icon_w_lightning
    SurvivalWeaponKind.FireAura -> R.drawable.survival_icon_w_aura
}

private fun upgradeIconRes(option: SurvivalUpgradeOption): Int = when (option) {
    is SurvivalUpgradeOption.Weapon -> weaponIconRes(option.kind)
    is SurvivalUpgradeOption.Passive -> when (option.kind) {
        SurvivalPassiveKind.SwiftBoots -> R.drawable.survival_icon_p_boots
        SurvivalPassiveKind.SoulMagnet -> R.drawable.survival_icon_p_magnet
        SurvivalPassiveKind.Haste -> R.drawable.survival_icon_p_haste
        SurvivalPassiveKind.VitalHeart -> R.drawable.survival_icon_p_heart
        SurvivalPassiveKind.ElementalPower -> R.drawable.survival_icon_p_power
        SurvivalPassiveKind.Multishot -> R.drawable.survival_icon_p_multishot
    }
}

private fun activeSkillIconRes(skill: HeroActiveSkillKind): Int = when (skill) {
    HeroActiveSkillKind.AoiIceWave -> R.drawable.survival_skill_aoi
    HeroActiveSkillKind.HinaWindGust -> R.drawable.survival_skill_hina
    HeroActiveSkillKind.RinFlameBurst -> R.drawable.survival_skill_rin
    HeroActiveSkillKind.YukiDrain -> R.drawable.survival_skill_yuki
    HeroActiveSkillKind.AkaneSmokeVeil -> R.drawable.survival_skill_akane
    HeroActiveSkillKind.UniHealLight -> R.drawable.survival_skill_uni
    HeroActiveSkillKind.KolobokEarthTremor -> R.drawable.survival_skill_kolobok
    HeroActiveSkillKind.VesperShadowStep -> R.drawable.survival_skill_vesper
}
