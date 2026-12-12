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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import su.neit.vaiwu.VaiwuSizes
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
    onMusicDuckChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var snapshot by remember(engine) { mutableStateOf(engine.snapshot()) }
    var settled by remember(engine) { mutableStateOf(false) }
    var codexOpen by remember(engine) { mutableStateOf(false) }
    var codexPausedGame by remember(engine) { mutableStateOf(false) }

    var inputX by remember(engine) { mutableFloatStateOf(0f) }
    var inputY by remember(engine) { mutableFloatStateOf(0f) }
    var viewHalfW by remember(engine) { mutableFloatStateOf(260f) }
    var viewHalfH by remember(engine) { mutableFloatStateOf(420f) }
    var lastHitSoundNs by remember(engine) { mutableLongStateOf(0L) }

    val currentOnSound by rememberUpdatedState(onSoundEvent)
    val currentOnFinished by rememberUpdatedState(onFinished)
    val currentOnMusicDuck by rememberUpdatedState(onMusicDuckChanged)

    LaunchedEffect(snapshot.phase, codexOpen) {
        currentOnMusicDuck(
            codexOpen ||
                snapshot.phase == SurvivalPhase.LevelUp ||
                snapshot.phase == SurvivalPhase.Paused,
        )
    }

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

        // 2. Top HUD (XP bar, HP bar, timer, kills, coins, skills codex, pause, boss HP)
        SurvivalTopHud(
            snapshot = snapshot,
            onOpenCodex = {
                if (engine.currentPhase == SurvivalPhase.Running) {
                    engine.setPaused(true)
                    codexPausedGame = true
                    snapshot = engine.snapshot()
                } else {
                    codexPausedGame = false
                }
                codexOpen = true
            },
            onPause = {
                engine.setPaused(true)
                snapshot = engine.snapshot()
            },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(),
        )

        // 3. Bottom HUD (compact build tray on left; Potion + Active Skill on right, lifted above nav bar)
        if (snapshot.phase == SurvivalPhase.Running) {
            SurvivalBottomHud(
                snapshot = snapshot,
                onOpenCodex = {
                    engine.setPaused(true)
                    codexPausedGame = true
                    snapshot = engine.snapshot()
                    codexOpen = true
                },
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
                    .padding(
                        start = VaiwuSpacing.medium,
                        end = VaiwuSpacing.medium,
                        top = VaiwuSpacing.small,
                        bottom = VaiwuSpacing.large,
                    ),
            )
        }

        // 4. Overlays: Skills Codex, LevelUp, Paused, Victory / Defeat
        if (codexOpen) {
            SkillsCodexOverlay(
                snapshot = snapshot,
                onClose = {
                    codexOpen = false
                    if (codexPausedGame) {
                        codexPausedGame = false
                        engine.setPaused(false)
                        snapshot = engine.snapshot()
                    }
                },
            )
        } else {
            when (snapshot.phase) {
                SurvivalPhase.LevelUp -> LevelUpOverlay(
                    snapshot = snapshot,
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
                    onOpenCodex = {
                        codexPausedGame = false
                        codexOpen = true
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
}

@Composable
private fun SurvivalTopHud(
    snapshot: SurvivalSnapshot,
    onOpenCodex: () -> Unit,
    onPause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val xpFrac = (snapshot.runXp.toFloat() / max(1, snapshot.runXpNext)).coerceIn(0f, 1f)
    val hpFrac = (snapshot.hp.toFloat() / max(1, snapshot.maxHp)).coerceIn(0f, 1f)
    Column(modifier = modifier) {
        // 1. XP bar at very top
        LinearProgressIndicator(
            progress = { xpFrac },
            modifier = Modifier.fillMaxWidth().height(6.dp),
            color = Color(Palette.Info),
            trackColor = Color(Palette.Surface),
        )
        // 2. HP bar directly under XP bar (moved up from bottom-left so it never fights the joystick)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(Palette.Background).copy(alpha = 0.80f))
                .padding(horizontal = VaiwuSpacing.medium, vertical = 3.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
            ) {
                Text(
                    text = stringResource(R.string.survival_hud_hp, snapshot.hp, snapshot.maxHp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (hpFrac < 0.30f) Color(Palette.Danger) else Color(Palette.Secondary),
                )
                LinearProgressIndicator(
                    progress = { hpFrac },
                    modifier = Modifier
                        .weight(1f)
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = if (hpFrac < 0.30f) Color(Palette.Danger) else Color(Palette.Secondary),
                    trackColor = Color(Palette.Surface),
                )
            }
        }
        // 3. Level, timer, kills/coins, Skills Codex button, Pause button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(Palette.Background).copy(alpha = 0.72f))
                .padding(horizontal = VaiwuSpacing.medium, vertical = VaiwuSpacing.xs),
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
                horizontalArrangement = Arrangement.spacedBy(VaiwuSpacing.xs),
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
                    color = Color(Palette.PrimaryContainer),
                    border = BorderStroke(1.dp, Color(Palette.Primary).copy(alpha = 0.65f)),
                    modifier = Modifier
                        .defaultMinSize(minWidth = VaiwuSizes.minTouchTarget, minHeight = 36.dp)
                        .clickable(onClick = onOpenCodex),
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                        Text(
                            text = stringResource(R.string.survival_skills_button),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(Palette.TextPrimary),
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(VaiwuRadius.chip),
                    color = Color(Palette.SurfaceElevated),
                    border = BorderStroke(1.dp, Color(Palette.Outline)),
                    modifier = Modifier
                        .defaultMinSize(minWidth = VaiwuSizes.minTouchTarget, minHeight = 36.dp)
                        .clickable(onClick = onPause),
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                        Text(
                            text = stringResource(R.string.survival_pause_short),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(Palette.TextPrimary),
                        )
                    }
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
                val bossLabel = when {
                    snapshot.bossKind == SurvivalEnemyKind.AbyssDragon && bossHp <= bossMaxHp / 2 ->
                        stringResource(R.string.survival_boss_bar_dragon_enraged, bossHp, bossMaxHp)
                    snapshot.bossKind == SurvivalEnemyKind.AbyssDragon ->
                        stringResource(R.string.survival_boss_bar_dragon, bossHp, bossMaxHp)
                    else ->
                        stringResource(R.string.survival_boss_bar, bossHp, bossMaxHp)
                }
                Text(
                    text = bossLabel,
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
    onOpenCodex: () -> Unit,
    onTriggerSkill: () -> Unit,
    onUsePotion: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        // Left: compact tappable build tray (weapons + passive dots; tap opens Skills Codex)
        Surface(
            shape = RoundedCornerShape(VaiwuRadius.card),
            color = Color(Palette.Surface).copy(alpha = 0.86f),
            border = BorderStroke(1.dp, Color(Palette.OutlineMuted)),
            modifier = Modifier.clickable(onClick = onOpenCodex),
        ) {
            Column(
                modifier = Modifier.padding(VaiwuSpacing.small),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (slot in snapshot.weapons) {
                        val borderColor = if (slot.evolved) {
                            Color(Palette.Accent)
                        } else {
                            Color(elementColorArgb(slot.kind.element))
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(borderColor.copy(alpha = 0.25f))
                                .border(if (slot.evolved) 2.dp else 1.5.dp, borderColor, RoundedCornerShape(6.dp)),
                        ) {
                            Image(
                                painter = painterResource(weaponIconRes(slot.kind)),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Text(
                                text = if (slot.evolved) "★" else "${slot.level}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (slot.evolved) Color(Palette.Accent) else Color(Palette.TextPrimary),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .background(Color(Palette.Background).copy(alpha = 0.82f), RoundedCornerShape(topStart = 4.dp))
                                    .padding(horizontal = 3.dp),
                            )
                        }
                    }
                }
                if (snapshot.passives.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (p in snapshot.passives) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Color(Palette.Secondary).copy(alpha = 0.20f))
                                    .border(1.dp, Color(Palette.Secondary).copy(alpha = 0.7f), RoundedCornerShape(5.dp)),
                            ) {
                                Image(
                                    painter = painterResource(passiveIconRes(p.kind)),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                Text(
                                    text = "${p.level}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(Palette.TextPrimary),
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .background(Color(Palette.Background).copy(alpha = 0.80f), RoundedCornerShape(topStart = 3.dp))
                                        .padding(horizontal = 2.dp),
                                )
                            }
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
    snapshot: SurvivalSnapshot,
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
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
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
                    is SurvivalUpgradeOption.Evolution -> Color(Palette.Accent)
                }
                val isEvo = option is SurvivalUpgradeOption.Evolution
                val comboHint: String? = when (option) {
                    is SurvivalUpgradeOption.Weapon -> {
                        val evo = SurvivalCatalog.evolutionForWeapon(option.kind)
                        val hasPassive = snapshot.passives.any { it.kind == evo.passive }
                        val passiveName = stringResource(passiveTitleRes(evo.passive))
                        if (hasPassive && option.nextLevel >= SurvivalCatalog.MAX_UPGRADE_LEVEL) {
                            stringResource(R.string.survival_combo_ready_hint, stringResource(evolutionTitleRes(evo)))
                        } else {
                            stringResource(R.string.survival_combo_pair_hint, passiveName)
                        }
                    }
                    is SurvivalUpgradeOption.Passive -> {
                        val matching = SurvivalCatalog.evolutionsForPassive(option.kind)
                            .firstOrNull { evo -> snapshot.weapons.any { it.kind == evo.weapon && !it.evolved } }
                            ?: SurvivalCatalog.evolutionsForPassive(option.kind).firstOrNull()
                        matching?.let { evo ->
                            val weaponSlot = snapshot.weapons.firstOrNull { it.kind == evo.weapon }
                            if (weaponSlot != null && weaponSlot.level >= SurvivalCatalog.MAX_UPGRADE_LEVEL && !weaponSlot.evolved) {
                                stringResource(R.string.survival_combo_ready_hint, stringResource(evolutionTitleRes(evo)))
                            } else {
                                stringResource(R.string.survival_combo_pair_hint, stringResource(weaponTitleRes(evo.weapon)))
                            }
                        }
                    }
                    is SurvivalUpgradeOption.Evolution -> {
                        stringResource(
                            R.string.survival_codex_recipe,
                            stringResource(weaponTitleRes(option.kind.weapon)),
                            stringResource(passiveTitleRes(option.kind.passive)),
                        )
                    }
                }
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = inputEnabled) { onSelect(idx) },
                    shape = RoundedCornerShape(VaiwuRadius.card),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isEvo) Color(Palette.PrimaryContainer) else Color(Palette.SurfaceElevated),
                    ),
                    border = BorderStroke(if (isEvo) 2.dp else 1.5.dp, accentColor),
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
                                .border(1.5.dp, accentColor.copy(alpha = 0.85f), RoundedCornerShape(10.dp)),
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
                                    color = if (isEvo) Color(Palette.Accent) else Color(Palette.TextPrimary),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(VaiwuSpacing.small))
                                Text(
                                    text = when {
                                        isEvo -> stringResource(R.string.survival_upgrade_evolution)
                                        option.isNew -> stringResource(R.string.survival_upgrade_new)
                                        else -> stringResource(R.string.survival_upgrade_level_arrow, option.nextLevel - 1, option.nextLevel)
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
                            val deltaLine = upgradeDeltaText(option)
                            if (deltaLine.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (isEvo) Color(Palette.Accent).copy(alpha = 0.18f) else Color(Palette.Secondary).copy(alpha = 0.16f),
                                ) {
                                    Text(
                                        text = deltaLine,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isEvo) Color(Palette.Accent) else Color(Palette.Secondary),
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                    )
                                }
                            }
                            if (comboHint != null) {
                                Text(
                                    text = comboHint,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(Palette.Accent),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SkillsCodexOverlay(
    snapshot: SurvivalSnapshot,
    onClose: () -> Unit,
) {
    var selectedTab by remember { mutableStateOf(0) }
    val ownedWeapons = remember(snapshot.weapons) { snapshot.weapons.associateBy { it.kind } }
    val ownedPassives = remember(snapshot.passives) { snapshot.passives.associateBy { it.kind } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(Palette.Background).copy(alpha = 0.92f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            .padding(VaiwuSpacing.screenPadding),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(VaiwuRadius.card),
            colors = CardDefaults.cardColors(containerColor = Color(Palette.Surface)),
            border = BorderStroke(1.dp, Color(Palette.Outline)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(VaiwuSpacing.medium),
                verticalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
            ) {
                Text(
                    text = stringResource(R.string.survival_codex_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color(Palette.TextPrimary),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
                ) {
                    FilterChip(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        label = { Text(stringResource(R.string.survival_codex_tab_build)) },
                    )
                    FilterChip(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        label = { Text(stringResource(R.string.survival_codex_tab_all)) },
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
                ) {
                    if (selectedTab == 0) {
                        // Active hero skill
                        Text(
                            text = stringResource(R.string.survival_codex_active_skill),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(Palette.Primary),
                        )
                        CodexSkillRow(
                            iconRes = activeSkillIconRes(snapshot.activeSkill),
                            title = stringResource(activeSkillTitleRes(snapshot.activeSkill)),
                            description = "",
                            badge = "${snapshot.skillCooldownTotal.toInt()}s",
                            accentColor = Color(elementColorArgb(snapshot.activeSkill.element)),
                            progress = 1f,
                        )

                        // Owned weapons
                        Text(
                            text = stringResource(
                                R.string.survival_codex_weapons_header,
                                snapshot.weapons.size,
                                SurvivalCatalog.MAX_WEAPON_SLOTS,
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(Palette.TextPrimary),
                        )
                        for (slot in snapshot.weapons) {
                            val evo = SurvivalCatalog.evolutionForWeapon(slot.kind)
                            val accent = if (slot.evolved) Color(Palette.Accent) else Color(elementColorArgb(slot.kind.element))
                            CodexSkillRow(
                                iconRes = weaponIconRes(slot.kind),
                                title = if (slot.evolved) {
                                    stringResource(evolutionTitleRes(evo))
                                } else {
                                    stringResource(weaponTitleRes(slot.kind))
                                },
                                description = if (slot.evolved) {
                                    stringResource(evolutionDescRes(evo))
                                } else {
                                    stringResource(R.string.survival_combo_pair_hint, stringResource(passiveTitleRes(evo.passive)))
                                },
                                badge = if (slot.evolved) {
                                    stringResource(R.string.survival_upgrade_evolution)
                                } else {
                                    stringResource(R.string.survival_codex_level_badge, slot.level, SurvivalCatalog.MAX_UPGRADE_LEVEL)
                                },
                                accentColor = accent,
                                progress = (slot.level.toFloat() / SurvivalCatalog.MAX_UPGRADE_LEVEL).coerceIn(0f, 1f),
                            )
                        }

                        // Owned passives
                        Text(
                            text = stringResource(
                                R.string.survival_codex_passives_header,
                                snapshot.passives.size,
                                SurvivalCatalog.MAX_PASSIVE_SLOTS,
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(Palette.TextPrimary),
                        )
                        if (snapshot.passives.isEmpty()) {
                            Text(
                                text = stringResource(R.string.survival_codex_empty_passives),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(Palette.TextSecondary),
                            )
                        } else {
                            for (p in snapshot.passives) {
                                CodexSkillRow(
                                    iconRes = passiveIconRes(p.kind),
                                    title = stringResource(passiveTitleRes(p.kind)),
                                    description = stringResource(passiveDescRes(p.kind)),
                                    badge = stringResource(R.string.survival_codex_level_badge, p.level, SurvivalCatalog.MAX_UPGRADE_LEVEL),
                                    accentColor = Color(Palette.Secondary),
                                    progress = (p.level.toFloat() / SurvivalCatalog.MAX_UPGRADE_LEVEL).coerceIn(0f, 1f),
                                )
                            }
                        }
                    } else {
                        // All Evolutions & recipes
                        Text(
                            text = stringResource(
                                R.string.survival_codex_evolutions_header,
                                snapshot.activeEvolutions.size,
                                SurvivalEvolutionKind.entries.size,
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(Palette.Accent),
                        )
                        for (evo in SurvivalEvolutionKind.entries) {
                            val wSlot = ownedWeapons[evo.weapon]
                            val pSlot = ownedPassives[evo.passive]
                            val unlocked = wSlot?.evolved == true
                            val ready = wSlot != null && wSlot.level >= SurvivalCatalog.MAX_UPGRADE_LEVEL && pSlot != null && !unlocked
                            CodexSkillRow(
                                iconRes = weaponIconRes(evo.weapon),
                                title = stringResource(evolutionTitleRes(evo)),
                                description = stringResource(
                                    R.string.survival_codex_recipe,
                                    stringResource(weaponTitleRes(evo.weapon)),
                                    stringResource(passiveTitleRes(evo.passive)),
                                ) + " — " + stringResource(evolutionDescRes(evo)),
                                badge = when {
                                    unlocked -> stringResource(R.string.survival_upgrade_evolution)
                                    ready -> "★"
                                    else -> "${wSlot?.level ?: 0}/5"
                                },
                                accentColor = if (unlocked || ready) Color(Palette.Accent) else Color(Palette.Outline),
                                progress = when {
                                    unlocked -> 1f
                                    wSlot == null && pSlot == null -> 0f
                                    else -> ((wSlot?.level ?: 0) + if (pSlot != null) 1 else 0) / 6f
                                },
                            )
                        }

                        // All Weapons
                        Text(
                            text = stringResource(
                                R.string.survival_codex_weapons_header,
                                snapshot.weapons.size,
                                SurvivalWeaponKind.entries.size,
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(Palette.TextPrimary),
                        )
                        for (kind in SurvivalWeaponKind.entries) {
                            val slot = ownedWeapons[kind]
                            CodexSkillRow(
                                iconRes = weaponIconRes(kind),
                                title = stringResource(weaponTitleRes(kind)),
                                description = stringResource(weaponDescRes(kind)),
                                badge = when {
                                    slot == null -> stringResource(R.string.survival_codex_not_owned)
                                    slot.evolved -> stringResource(R.string.survival_upgrade_evolution)
                                    else -> stringResource(R.string.survival_codex_level_badge, slot.level, SurvivalCatalog.MAX_UPGRADE_LEVEL)
                                },
                                accentColor = if (slot != null) Color(elementColorArgb(kind.element)) else Color(Palette.OutlineMuted),
                                progress = if (slot == null) 0f else (slot.level.toFloat() / SurvivalCatalog.MAX_UPGRADE_LEVEL).coerceIn(0f, 1f),
                            )
                        }

                        // All Passives
                        Text(
                            text = stringResource(
                                R.string.survival_codex_passives_header,
                                snapshot.passives.size,
                                SurvivalPassiveKind.entries.size,
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(Palette.TextPrimary),
                        )
                        for (kind in SurvivalPassiveKind.entries) {
                            val slot = ownedPassives[kind]
                            CodexSkillRow(
                                iconRes = passiveIconRes(kind),
                                title = stringResource(passiveTitleRes(kind)),
                                description = stringResource(passiveDescRes(kind)),
                                badge = if (slot == null) {
                                    stringResource(R.string.survival_codex_not_owned)
                                } else {
                                    stringResource(R.string.survival_codex_level_badge, slot.level, SurvivalCatalog.MAX_UPGRADE_LEVEL)
                                },
                                accentColor = if (slot != null) Color(Palette.Secondary) else Color(Palette.OutlineMuted),
                                progress = if (slot == null) 0f else (slot.level.toFloat() / SurvivalCatalog.MAX_UPGRADE_LEVEL).coerceIn(0f, 1f),
                            )
                        }
                    }
                }

                VaiwuPrimaryButton(
                    text = stringResource(R.string.survival_codex_close),
                    onClick = onClose,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun CodexSkillRow(
    iconRes: Int,
    title: String,
    description: String,
    badge: String,
    accentColor: Color,
    progress: Float,
) {
    Surface(
        shape = RoundedCornerShape(VaiwuRadius.field),
        color = Color(Palette.SurfaceElevated),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(VaiwuSpacing.small),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
        ) {
            Image(
                painter = painterResource(iconRes),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, accentColor, RoundedCornerShape(8.dp)),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(Palette.TextPrimary),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(VaiwuSpacing.xs))
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = accentColor,
                    )
                }
                if (description.isNotBlank()) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(Palette.TextSecondary),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = accentColor,
                    trackColor = Color(Palette.Background),
                )
            }
        }
    }
}

@Composable
private fun PauseOverlay(
    snapshot: SurvivalSnapshot,
    onResume: () -> Unit,
    onOpenCodex: () -> Unit,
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
                    text = stringResource(R.string.survival_codex_title),
                    onClick = onOpenCodex,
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

private fun weaponTitleRes(kind: SurvivalWeaponKind): Int = when (kind) {
    SurvivalWeaponKind.EnergyPulse -> R.string.survival_w_pulse
    SurvivalWeaponKind.BladeSlash -> R.string.survival_w_blade
    SurvivalWeaponKind.MagicBolt -> R.string.survival_w_bolt
    SurvivalWeaponKind.OrbitalSpheres -> R.string.survival_w_orbitals
    SurvivalWeaponKind.WindDaggers -> R.string.survival_w_daggers
    SurvivalWeaponKind.LightningStrike -> R.string.survival_w_lightning
    SurvivalWeaponKind.FireAura -> R.string.survival_w_aura
}

private fun weaponDescRes(kind: SurvivalWeaponKind): Int = when (kind) {
    SurvivalWeaponKind.EnergyPulse -> R.string.survival_w_pulse_desc
    SurvivalWeaponKind.BladeSlash -> R.string.survival_w_blade_desc
    SurvivalWeaponKind.MagicBolt -> R.string.survival_w_bolt_desc
    SurvivalWeaponKind.OrbitalSpheres -> R.string.survival_w_orbitals_desc
    SurvivalWeaponKind.WindDaggers -> R.string.survival_w_daggers_desc
    SurvivalWeaponKind.LightningStrike -> R.string.survival_w_lightning_desc
    SurvivalWeaponKind.FireAura -> R.string.survival_w_aura_desc
}

private fun passiveTitleRes(kind: SurvivalPassiveKind): Int = when (kind) {
    SurvivalPassiveKind.SwiftBoots -> R.string.survival_p_boots
    SurvivalPassiveKind.SoulMagnet -> R.string.survival_p_magnet
    SurvivalPassiveKind.Haste -> R.string.survival_p_haste
    SurvivalPassiveKind.VitalHeart -> R.string.survival_p_heart
    SurvivalPassiveKind.ElementalPower -> R.string.survival_p_power
    SurvivalPassiveKind.Multishot -> R.string.survival_p_multishot
}

private fun passiveDescRes(kind: SurvivalPassiveKind): Int = when (kind) {
    SurvivalPassiveKind.SwiftBoots -> R.string.survival_p_boots_desc
    SurvivalPassiveKind.SoulMagnet -> R.string.survival_p_magnet_desc
    SurvivalPassiveKind.Haste -> R.string.survival_p_haste_desc
    SurvivalPassiveKind.VitalHeart -> R.string.survival_p_heart_desc
    SurvivalPassiveKind.ElementalPower -> R.string.survival_p_power_desc
    SurvivalPassiveKind.Multishot -> R.string.survival_p_multishot_desc
}

private fun evolutionTitleRes(kind: SurvivalEvolutionKind): Int = when (kind) {
    SurvivalEvolutionKind.AstralResonance -> R.string.survival_evo_astral
    SurvivalEvolutionKind.CrimsonVortex -> R.string.survival_evo_vortex
    SurvivalEvolutionKind.StarBarrage -> R.string.survival_evo_barrage
    SurvivalEvolutionKind.EclipseRing -> R.string.survival_evo_eclipse
    SurvivalEvolutionKind.TempestBlades -> R.string.survival_evo_tempest
    SurvivalEvolutionKind.StormChain -> R.string.survival_evo_storm
    SurvivalEvolutionKind.InfernoShield -> R.string.survival_evo_inferno
}

private fun evolutionDescRes(kind: SurvivalEvolutionKind): Int = when (kind) {
    SurvivalEvolutionKind.AstralResonance -> R.string.survival_evo_astral_desc
    SurvivalEvolutionKind.CrimsonVortex -> R.string.survival_evo_vortex_desc
    SurvivalEvolutionKind.StarBarrage -> R.string.survival_evo_barrage_desc
    SurvivalEvolutionKind.EclipseRing -> R.string.survival_evo_eclipse_desc
    SurvivalEvolutionKind.TempestBlades -> R.string.survival_evo_tempest_desc
    SurvivalEvolutionKind.StormChain -> R.string.survival_evo_storm_desc
    SurvivalEvolutionKind.InfernoShield -> R.string.survival_evo_inferno_desc
}

private fun activeSkillTitleRes(skill: HeroActiveSkillKind): Int = when (skill) {
    HeroActiveSkillKind.AoiIceWave -> R.string.survival_active_aoi
    HeroActiveSkillKind.HinaWindGust -> R.string.survival_active_hina
    HeroActiveSkillKind.RinFlameBurst -> R.string.survival_active_rin
    HeroActiveSkillKind.YukiDrain -> R.string.survival_active_yuki
    HeroActiveSkillKind.AkaneSmokeVeil -> R.string.survival_active_akane
    HeroActiveSkillKind.UniHealLight -> R.string.survival_active_uni
    HeroActiveSkillKind.KolobokEarthTremor -> R.string.survival_active_kolobok
    HeroActiveSkillKind.VesperShadowStep -> R.string.survival_active_vesper
}

private fun upgradeTitleRes(option: SurvivalUpgradeOption): Int = when (option) {
    is SurvivalUpgradeOption.Weapon -> weaponTitleRes(option.kind)
    is SurvivalUpgradeOption.Passive -> passiveTitleRes(option.kind)
    is SurvivalUpgradeOption.Evolution -> evolutionTitleRes(option.kind)
}

private fun upgradeDescRes(option: SurvivalUpgradeOption): Int = when (option) {
    is SurvivalUpgradeOption.Weapon -> weaponDescRes(option.kind)
    is SurvivalUpgradeOption.Passive -> passiveDescRes(option.kind)
    is SurvivalUpgradeOption.Evolution -> evolutionDescRes(option.kind)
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

private fun passiveIconRes(kind: SurvivalPassiveKind): Int = when (kind) {
    SurvivalPassiveKind.SwiftBoots -> R.drawable.survival_icon_p_boots
    SurvivalPassiveKind.SoulMagnet -> R.drawable.survival_icon_p_magnet
    SurvivalPassiveKind.Haste -> R.drawable.survival_icon_p_haste
    SurvivalPassiveKind.VitalHeart -> R.drawable.survival_icon_p_heart
    SurvivalPassiveKind.ElementalPower -> R.drawable.survival_icon_p_power
    SurvivalPassiveKind.Multishot -> R.drawable.survival_icon_p_multishot
}

private fun upgradeIconRes(option: SurvivalUpgradeOption): Int = when (option) {
    is SurvivalUpgradeOption.Weapon -> weaponIconRes(option.kind)
    is SurvivalUpgradeOption.Passive -> passiveIconRes(option.kind)
    is SurvivalUpgradeOption.Evolution -> weaponIconRes(option.kind.weapon)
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

@Composable
private fun upgradeDeltaText(option: SurvivalUpgradeOption): String = when (option) {
    is SurvivalUpgradeOption.Evolution -> stringResource(R.string.survival_delta_evo)
    is SurvivalUpgradeOption.Weapon -> {
        val nextLvl = option.nextLevel.coerceIn(1, SurvivalCatalog.MAX_UPGRADE_LEVEL)
        val parts = mutableListOf<String>()
        if (option.isNew || nextLvl <= 1) {
            val dmg = SurvivalCatalog.weaponBaseDamage(option.kind, 1).toInt()
            parts.add(stringResource(R.string.survival_delta_dmg_new, dmg))
            val cd = SurvivalCatalog.weaponBaseCooldown(option.kind, 1)
            if (cd > 0f) {
                parts.add(stringResource(R.string.survival_delta_cd_new, "%.2f".format(cd)))
            }
        } else {
            val prevLvl = (nextLvl - 1).coerceAtLeast(1)
            val prevDmg = SurvivalCatalog.weaponBaseDamage(option.kind, prevLvl).toInt()
            val nextDmg = SurvivalCatalog.weaponBaseDamage(option.kind, nextLvl).toInt()
            parts.add(stringResource(R.string.survival_delta_dmg, prevDmg, nextDmg))

            val prevCd = SurvivalCatalog.weaponBaseCooldown(option.kind, prevLvl)
            val nextCd = SurvivalCatalog.weaponBaseCooldown(option.kind, nextLvl)
            if (prevCd > 0f && nextCd < prevCd) {
                parts.add(stringResource(R.string.survival_delta_cd, "%.2f".format(prevCd), "%.2f".format(nextCd)))
            }

            val prevCnt = SurvivalCatalog.weaponBaseCount(option.kind, prevLvl)
            val nextCnt = SurvivalCatalog.weaponBaseCount(option.kind, nextLvl)
            if (nextCnt > prevCnt) {
                parts.add(stringResource(R.string.survival_delta_count, prevCnt, nextCnt))
            }

            val radInc = SurvivalCatalog.weaponRadiusPerLevel(option.kind)
            if (radInc > 0) {
                parts.add(stringResource(R.string.survival_delta_radius, radInc))
            }

            if (option.kind == SurvivalWeaponKind.OrbitalSpheres) {
                parts.add(stringResource(R.string.survival_delta_orbit_speed))
            }
        }
        parts.joinToString(" · ")
    }
    is SurvivalUpgradeOption.Passive -> {
        val nextLvl = option.nextLevel.coerceIn(1, SurvivalCatalog.MAX_UPGRADE_LEVEL)
        val prevLvl = if (option.isNew) 0 else (nextLvl - 1).coerceAtLeast(0)
        when (option.kind) {
            SurvivalPassiveKind.SwiftBoots -> stringResource(R.string.survival_delta_p_boots, prevLvl * 12, nextLvl * 12)
            SurvivalPassiveKind.SoulMagnet -> stringResource(R.string.survival_delta_p_magnet, prevLvl * 35, nextLvl * 35)
            SurvivalPassiveKind.Haste -> stringResource(R.string.survival_delta_p_haste, prevLvl * 10, nextLvl * 10)
            SurvivalPassiveKind.VitalHeart -> stringResource(R.string.survival_delta_p_heart, prevLvl, nextLvl)
            SurvivalPassiveKind.ElementalPower -> stringResource(R.string.survival_delta_p_power, prevLvl * 18, nextLvl * 18)
            SurvivalPassiveKind.Multishot -> stringResource(R.string.survival_delta_p_multishot, prevLvl, nextLvl)
        }
    }
}
