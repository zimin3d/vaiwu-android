package su.neit.vaiwu.party

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import su.neit.vaiwu.Palette
import su.neit.vaiwu.R
import su.neit.vaiwu.VaiwuColors
import su.neit.vaiwu.VaiwuPrimaryButton
import su.neit.vaiwu.VaiwuRadius
import su.neit.vaiwu.VaiwuSecondaryButton
import su.neit.vaiwu.VaiwuSpacing
import su.neit.vaiwu.combat.Element
import su.neit.vaiwu.combat.elementColorArgb
import su.neit.vaiwu.loadAssetBitmap
import kotlin.math.ceil

private const val NANOS_PER_SEC = 1_000_000_000f

private enum class PartyLobbyTab {
    Waves,
    Arena,
    Armory,
}

/**
 * Pre-battle KonoSuba-style ATB Party lobby: choose Stage Waves (3 waves + boss),
 * 60-second Damage Arena, or the Specialty Armory, and assemble your `3 frontline + 2 reserve` squad.
 */
@Composable
fun PartyBattleLobbyScreen(
    selectedStage: PartyStageKind,
    partyIds: List<Int>,
    armory: PartyArmoryState,
    coins: Int,
    canStart: Boolean,
    onSelectStage: (PartyStageKind) -> Unit,
    onTogglePartyMember: (Int) -> Unit,
    onAutoParty: () -> Unit = {},
    onCraftWeapon: (String) -> Unit,
    onUpgradeWeapon: (String) -> Unit,
    onEquipWeapon: (Int, String) -> Unit,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val charNames = stringArrayResource(R.array.character_names)
    val portraits = remember { mutableStateMapOf<Int, Bitmap>() }
    var activeTab by remember {
        mutableStateOf(
            if (selectedStage.mode == PartyBattleMode.DamageArena) PartyLobbyTab.Arena else PartyLobbyTab.Waves,
        )
    }

    LaunchedEffect(Unit) {
        for (spec in PartyBattleCatalog.heroSpecs) {
            val bmp = withContext(Dispatchers.IO) { loadAssetBitmap(context.applicationContext, "sprite_${spec.slug}_idle.png") }
            if (bmp != null) portraits[spec.characterId] = bmp
        }
    }

    val stagesInTab = remember(activeTab) {
        when (activeTab) {
            PartyLobbyTab.Waves -> PartyStageKind.entries.filter { it.mode == PartyBattleMode.StageWaves }
            PartyLobbyTab.Arena -> PartyStageKind.entries.filter { it.mode == PartyBattleMode.DamageArena }
            PartyLobbyTab.Armory -> emptyList()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(VaiwuSpacing.screenPadding),
        verticalArrangement = Arrangement.spacedBy(VaiwuSpacing.medium),
    ) {
        Text(
            text = stringResource(R.string.party_lobby_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Mode & Armory selector tabs
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ModeTabPill(
                title = stringResource(R.string.party_mode_waves),
                selected = activeTab == PartyLobbyTab.Waves,
                onClick = {
                    activeTab = PartyLobbyTab.Waves
                    if (selectedStage.mode != PartyBattleMode.StageWaves) {
                        onSelectStage(PartyStageKind.RuinsExpedition)
                    }
                },
                modifier = Modifier.weight(1f),
            )
            ModeTabPill(
                title = stringResource(R.string.party_mode_arena),
                selected = activeTab == PartyLobbyTab.Arena,
                onClick = {
                    activeTab = PartyLobbyTab.Arena
                    if (selectedStage.mode != PartyBattleMode.DamageArena) {
                        onSelectStage(PartyStageKind.ArenaGolem)
                    }
                },
                modifier = Modifier.weight(1f),
            )
            ModeTabPill(
                title = stringResource(R.string.party_mode_armory),
                selected = activeTab == PartyLobbyTab.Armory,
                onClick = { activeTab = PartyLobbyTab.Armory },
                modifier = Modifier.weight(1f),
            )
        }

        if (activeTab == PartyLobbyTab.Armory) {
            PartyArmorySection(
                armory = armory,
                coins = coins,
                charNames = charNames,
                portraits = portraits,
                initialHeroId = partyIds.firstOrNull() ?: 0,
                onCraftWeapon = onCraftWeapon,
                onUpgradeWeapon = onUpgradeWeapon,
                onEquipWeapon = onEquipWeapon,
            )
        } else {

        // Stage cards
        Column(verticalArrangement = Arrangement.spacedBy(VaiwuSpacing.small)) {
            for (stage in stagesInTab) {
                val selected = stage == selectedStage
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .clickable { onSelectStage(stage) },
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(
                        containerColor = if (selected) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface,
                    ),
                    border = BorderStroke(
                        if (selected) 2.dp else 1.dp,
                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    ),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(VaiwuSpacing.medium),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = stringResource(stageTitleRes(stage)),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = stringResource(stageDescRes(stage)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(VaiwuSpacing.small))
                        Surface(
                            shape = RoundedCornerShape(VaiwuRadius.chip),
                            color = Color(elementColorArgb(stage.weakness)).copy(alpha = 0.22f),
                            border = BorderStroke(1.dp, Color(elementColorArgb(stage.weakness))),
                        ) {
                            Text(
                                text = stringResource(R.string.party_weak_badge, stringResource(elementNameRes(stage.weakness))),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(elementColorArgb(stage.weakness)),
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }

        // Stage Element Matchup Banner + Auto-Squad button
        val weakColor = Color(elementColorArgb(selectedStage.weakness))
        val resistColor = Color(elementColorArgb(selectedStage.resistance))
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = Color(Palette.SurfaceVariant),
            border = BorderStroke(1.dp, weakColor.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = stringResource(R.string.party_roster_title, partyIds.size, PartyBattleCatalog.MAX_PARTY_SIZE),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = weakColor.copy(alpha = 0.22f),
                            border = BorderStroke(1.dp, weakColor),
                        ) {
                            Text(
                                text = stringResource(R.string.party_matchup_weak, stringResource(elementNameRes(selectedStage.weakness))),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = weakColor,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = resistColor.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, resistColor.copy(alpha = 0.65f)),
                        ) {
                            Text(
                                text = stringResource(R.string.party_matchup_resist, stringResource(elementNameRes(selectedStage.resistance))),
                                fontSize = 10.sp,
                                color = resistColor,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.width(6.dp))
                Button(
                    onClick = onAutoParty,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier.height(34.dp),
                ) {
                    Text(
                        text = stringResource(R.string.party_auto_squad_btn),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        // Frontline (3) Formation
        Text(
            text = stringResource(R.string.party_frontline_header),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = VaiwuColors.accent,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (slot in 0 until PartyBattleCatalog.FRONTLINE_SIZE) {
                val cid = partyIds.getOrNull(slot)
                val spec = cid?.let { PartyBattleCatalog.heroSpec(it) }
                val elemColor = spec?.let { Color(elementColorArgb(it.element)) } ?: Color(Palette.OutlineMuted)
                val isCounter = spec != null && spec.element == selectedStage.weakness
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(104.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = cid != null) { cid?.let(onTogglePartyMember) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (isCounter) elemColor.copy(alpha = 0.18f) else Color(Palette.SurfaceVariant),
                    border = BorderStroke(if (isCounter) 2.dp else 1.dp, elemColor),
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.party_slot_front, slot + 1),
                                fontSize = 9.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (spec != null) {
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = elemColor.copy(alpha = 0.25f),
                                ) {
                                    Text(
                                        text = stringResource(elementNameRes(spec.element)),
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = elemColor,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                    )
                                }
                            }
                        }
                        val bmp = cid?.let { portraits[it] }
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(44.dp),
                            )
                        }
                        Text(
                            text = cid?.let { charNames.getOrElse(it) { "" } } ?: "—",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isCounter) {
                            Text(
                                text = stringResource(R.string.party_counter_tag),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = VaiwuColors.accent,
                            )
                        } else if (spec != null) {
                            Text(
                                text = stringResource(spec.roleLabelRes),
                                fontSize = 8.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        // Reserve (2) Formation
        Text(
            text = stringResource(R.string.party_reserve_header),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (slot in PartyBattleCatalog.FRONTLINE_SIZE until PartyBattleCatalog.MAX_PARTY_SIZE) {
                val cid = partyIds.getOrNull(slot)
                val spec = cid?.let { PartyBattleCatalog.heroSpec(it) }
                val elemColor = spec?.let { Color(elementColorArgb(it.element)) } ?: Color(Palette.OutlineMuted)
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = cid != null) { cid?.let(onTogglePartyMember) },
                    shape = RoundedCornerShape(10.dp),
                    color = Color(Palette.Background),
                    border = BorderStroke(1.dp, elemColor.copy(alpha = 0.75f)),
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val bmp = cid?.let { portraits[it] }
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(34.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = cid?.let { charNames.getOrElse(it) { "" } } ?: stringResource(R.string.party_slot_reserve, slot - 2),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (spec != null) {
                                Text(
                                    text = stringResource(elementNameRes(spec.element)),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = elemColor,
                                )
                            }
                        }
                    }
                }
            }
        }

        // All 8 selectable characters (2 rows of 4) with element pills & matchup badges
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PartyBattleCatalog.heroSpecs.chunked(4).forEach { rowSpecs ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (spec in rowSpecs) {
                        val inParty = spec.characterId in partyIds
                        val elemColor = Color(elementColorArgb(spec.element))
                        val isCounter = spec.element == selectedStage.weakness
                        val isResisted = spec.element == selectedStage.resistance
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onTogglePartyMember(spec.characterId) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (inParty) elemColor.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(if (inParty) 2.dp else 1.dp, if (inParty) elemColor else MaterialTheme.colorScheme.outline),
                        ) {
                            Column(
                                modifier = Modifier.padding(5.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                // Element pill at top of every hero card
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = elemColor.copy(alpha = 0.24f),
                                ) {
                                    Text(
                                        text = when {
                                            isCounter -> "${stringResource(elementNameRes(spec.element))} ★"
                                            isResisted -> "${stringResource(elementNameRes(spec.element))} ↓"
                                            else -> stringResource(elementNameRes(spec.element))
                                        },
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = elemColor,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                    )
                                }
                                val bmp = portraits[spec.characterId]
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = null,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.size(36.dp),
                                    )
                                }
                                Text(
                                    text = charNames.getOrElse(spec.characterId) { spec.slug },
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = stringResource(spec.roleLabelRes),
                                    fontSize = 8.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val heroEq = armory.equippedWeaponFor(spec.characterId)
                                Text(
                                    text = stringResource(
                                        R.string.party_armory_type_lv,
                                        stringResource(spec.weaponType.nameRes),
                                        heroEq.level,
                                    ),
                                    fontSize = 8.sp,
                                    color = if (isCounter) VaiwuColors.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        VaiwuPrimaryButton(
            text = stringResource(R.string.party_lobby_start),
            onClick = onStart,
            enabled = canStart && partyIds.size >= PartyBattleCatalog.FRONTLINE_SIZE,
            modifier = Modifier.fillMaxWidth(),
        )
        }
    }
}

/**
 * Live 60-FPS KonoSuba-style ATB Party Battle screen.
 */
@Composable
fun PartyBattleScreen(
    engine: PartyBattleEngine,
    onSounds: (List<PartySoundEvent>) -> Unit,
    onBattleFinished: (PartyBattleResult) -> Unit,
    onRetry: () -> Unit,
    onExitToLobby: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var snapshot by remember(engine) { mutableStateOf(engine.snapshot()) }
    var settled by remember(engine) { mutableStateOf(false) }
    val charNames = stringArrayResource(R.array.character_names)
    val currentOnSounds by rememberUpdatedState(onSounds)
    val currentOnFinished by rememberUpdatedState(onBattleFinished)

    LaunchedEffect(engine) {
        var lastNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                if (lastNs != 0L) {
                    val dt = (frameNs - lastNs) / NANOS_PER_SEC
                    val sounds = engine.step(dt)
                    if (sounds.isNotEmpty()) currentOnSounds(sounds)
                    val snap = engine.snapshot()
                    snapshot = snap
                    if (!settled && engine.isFinished) {
                        settled = true
                        currentOnFinished(engine.buildResult())
                    }
                }
                lastNs = frameNs
            }
        }
    }

    Box(modifier = modifier.fillMaxSize().background(Color(Palette.Background))) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top HUD bar: Wave/Damage + Timer + Auto / Ult / 2x / Pause toggles
            Surface(
                color = Color(Palette.Surface).copy(alpha = 0.94f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        val headerText = if (snapshot.mode == PartyBattleMode.DamageArena) {
                            val rank = PartyBattleCatalog.arenaRankForDamage(snapshot.totalDamageDealt, engine.heroLevel)
                            stringResource(R.string.party_hud_arena_damage, snapshot.totalDamageDealt, rank.label)
                        } else {
                            stringResource(R.string.party_hud_wave, snapshot.waveIndex + 1, snapshot.totalWaves)
                        }
                        Text(
                            text = headerText,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = VaiwuColors.accent,
                        )
                        val secs = ceil(snapshot.timeRemainingSec).toInt().coerceAtLeast(0)
                        Text(
                            text = stringResource(
                                R.string.party_hud_timer_weak,
                                "%d:%02d".format(secs / 60, secs % 60),
                                stringResource(elementNameRes(snapshot.stage.weakness)),
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        HudToggleChip(
                            label = stringResource(R.string.party_btn_auto),
                            active = snapshot.autoBattle,
                            onClick = { engine.toggleAutoBattle(); snapshot = engine.snapshot() },
                        )
                        HudToggleChip(
                            label = stringResource(R.string.party_btn_ult_short),
                            active = snapshot.autoUlt,
                            onClick = { engine.toggleAutoUlt(); snapshot = engine.snapshot() },
                        )
                        HudToggleChip(
                            label = "${snapshot.speedMultiplier}×",
                            active = snapshot.speedMultiplier > 1,
                            onClick = { engine.toggleSpeed(); snapshot = engine.snapshot() },
                        )
                        HudToggleChip(
                            label = if (snapshot.phase == PartyBattlePhase.Paused) "▶" else "II",
                            active = snapshot.phase == PartyBattlePhase.Paused,
                            onClick = {
                                engine.setPaused(snapshot.phase != PartyBattlePhase.Paused)
                                snapshot = engine.snapshot()
                            },
                        )
                    }
                }
            }

            // Battlefield Canvas
            PartyBattleCanvas(
                snapshot = snapshot,
                onSelectEnemy = { id ->
                    engine.selectEnemy(id)
                    snapshot = engine.snapshot()
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )

            // Bottom KonoFan Command Dock: 3 heroine status cards + 4 action buttons
            Surface(
                color = Color(Palette.Surface),
                border = BorderStroke(1.dp, Color(Palette.OutlineMuted)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // 3 Heroine cards (HP + ATB + Super Gauge; tap card when Super == 100% to unleash Ult!)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (hero in snapshot.frontline) {
                            val isActive = hero.slotIndex == snapshot.activeHeroSlot
                            val ultReady = hero.alive && hero.superGauge >= PartyBattleCatalog.SUPER_MAX
                            val elemColor = Color(elementColorArgb(hero.element))
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = ultReady) {
                                        engine.triggerAction(hero.slotIndex, PartyActionSlot.Ultimate)
                                        snapshot = engine.snapshot()
                                    },
                                shape = RoundedCornerShape(10.dp),
                                color = if (isActive) Color(Palette.SurfaceVariant) else Color(Palette.Background),
                                border = BorderStroke(
                                    if (ultReady || isActive) 2.dp else 1.dp,
                                    when {
                                        ultReady -> VaiwuColors.accent
                                        isActive -> elemColor
                                        else -> Color(Palette.OutlineMuted)
                                    },
                                ),
                            ) {
                                Column(
                                    modifier = Modifier.padding(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = charNames.getOrElse(hero.characterId) { hero.slug },
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = if (ultReady) "ULT!" else "${hero.hp}",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (ultReady) VaiwuColors.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = { (hero.hp.toFloat() / hero.maxHp.coerceAtLeast(1)).coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                                        color = Color(Palette.Secondary),
                                        trackColor = Color(Palette.Surface),
                                    )
                                    LinearProgressIndicator(
                                        progress = { hero.atb.coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                                        color = Color(0xFF63B8FFL),
                                        trackColor = Color(Palette.Surface),
                                    )
                                    LinearProgressIndicator(
                                        progress = { (hero.superGauge / PartyBattleCatalog.SUPER_MAX).coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                                        color = if (ultReady) VaiwuColors.accent else elemColor,
                                        trackColor = Color(Palette.Surface),
                                    )
                                }
                            }
                        }
                    }

                    // Active Heroine's 4 Action Buttons
                    val activeHero = snapshot.frontline.firstOrNull { it.slotIndex == snapshot.activeHeroSlot }
                        ?: snapshot.frontline.firstOrNull { it.alive && it.superGauge >= PartyBattleCatalog.SUPER_MAX }
                    val spec = activeHero?.let { PartyBattleCatalog.heroSpec(it.characterId) }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        ActionSkillButton(
                            title = stringResource(spec?.basicAttack?.nameRes ?: R.string.party_action_basic),
                            subtitle = stringResource(R.string.party_action_basic),
                            iconRes = skillIconRes(spec?.basicAttack),
                            enabled = activeHero != null && activeHero.atb >= 1f && snapshot.cutIn == null,
                            accent = Color(Palette.Primary),
                            onClick = {
                                activeHero?.let { engine.triggerAction(it.slotIndex, PartyActionSlot.Basic) }
                                snapshot = engine.snapshot()
                            },
                            modifier = Modifier.weight(1f),
                        )
                        ActionSkillButton(
                            title = stringResource(spec?.skill1?.nameRes ?: R.string.party_action_skill1),
                            subtitle = if (activeHero != null && activeHero.skill1Cd > 0f) {
                                stringResource(R.string.party_cd_sec, ceil(activeHero.skill1Cd).toInt())
                            } else {
                                stringResource(R.string.party_cd_ready)
                            },
                            iconRes = skillIconRes(spec?.skill1),
                            enabled = activeHero != null && activeHero.atb >= 1f && activeHero.skill1Cd <= 0f && snapshot.cutIn == null,
                            accent = spec?.let { Color(elementColorArgb(it.skill1.element)) } ?: Color(Palette.Secondary),
                            onClick = {
                                activeHero?.let { engine.triggerAction(it.slotIndex, PartyActionSlot.Skill1) }
                                snapshot = engine.snapshot()
                            },
                            modifier = Modifier.weight(1f),
                        )
                        ActionSkillButton(
                            title = stringResource(spec?.skill2?.nameRes ?: R.string.party_action_skill2),
                            subtitle = if (activeHero != null && activeHero.skill2Cd > 0f) {
                                stringResource(R.string.party_cd_sec, ceil(activeHero.skill2Cd).toInt())
                            } else {
                                stringResource(R.string.party_cd_ready)
                            },
                            iconRes = skillIconRes(spec?.skill2),
                            enabled = activeHero != null && activeHero.atb >= 1f && activeHero.skill2Cd <= 0f && snapshot.cutIn == null,
                            accent = spec?.let { Color(elementColorArgb(it.skill2.element)) } ?: Color(Palette.Secondary),
                            onClick = {
                                activeHero?.let { engine.triggerAction(it.slotIndex, PartyActionSlot.Skill2) }
                                snapshot = engine.snapshot()
                            },
                            modifier = Modifier.weight(1f),
                        )
                        ActionSkillButton(
                            title = stringResource(spec?.ultimate?.nameRes ?: R.string.party_btn_ult_short),
                            subtitle = "${activeHero?.superGauge?.toInt() ?: 0}%",
                            iconRes = skillIconRes(spec?.ultimate),
                            enabled = activeHero != null && activeHero.superGauge >= PartyBattleCatalog.SUPER_MAX && snapshot.cutIn == null,
                            accent = VaiwuColors.accent,
                            onClick = {
                                activeHero?.let { engine.triggerAction(it.slotIndex, PartyActionSlot.Ultimate) }
                                snapshot = engine.snapshot()
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Pause / Result overlay
        if (snapshot.phase == PartyBattlePhase.Paused) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.62f)),
                contentAlignment = Alignment.Center,
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(0.82f),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(
                        modifier = Modifier.padding(VaiwuSpacing.large),
                        verticalArrangement = Arrangement.spacedBy(VaiwuSpacing.medium),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(R.string.survival_paused_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        VaiwuPrimaryButton(
                            text = stringResource(R.string.survival_resume),
                            onClick = { engine.setPaused(false); snapshot = engine.snapshot() },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        VaiwuSecondaryButton(
                            text = stringResource(R.string.party_exit_lobby),
                            onClick = onExitToLobby,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        } else if (engine.isFinished) {
            val result = remember(snapshot.phase) { engine.buildResult() }
            Box(
                modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center,
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(0.86f),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(2.dp, if (result.victory) VaiwuColors.accent else MaterialTheme.colorScheme.error),
                ) {
                    Column(
                        modifier = Modifier.padding(VaiwuSpacing.large),
                        verticalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val title = when {
                            result.mode == PartyBattleMode.DamageArena ->
                                stringResource(R.string.party_result_arena_title, result.arenaRank?.label ?: "C")
                            result.victory -> stringResource(R.string.party_result_victory)
                            else -> stringResource(R.string.party_result_defeat)
                        }
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (result.victory) VaiwuColors.accent else MaterialTheme.colorScheme.error,
                        )
                        if (result.mode == PartyBattleMode.StageWaves && result.victory) {
                            Text(
                                text = "★".repeat(result.stars) + "☆".repeat(3 - result.stars),
                                fontSize = 24.sp,
                                color = VaiwuColors.accent,
                            )
                        }
                        Text(
                            text = stringResource(R.string.party_result_damage, result.totalDamageDealt),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = stringResource(R.string.party_result_rewards, result.coinsEarned, result.xpEarned),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(Palette.Secondary),
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(6.dp))
                        VaiwuPrimaryButton(
                            text = stringResource(R.string.party_retry),
                            onClick = onRetry,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        VaiwuSecondaryButton(
                            text = stringResource(R.string.party_exit_lobby),
                            onClick = onExitToLobby,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeTabPill(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.clip(RoundedCornerShape(VaiwuRadius.pill)).clickable(onClick = onClick),
        shape = RoundedCornerShape(VaiwuRadius.pill),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HudToggleChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = if (active) MaterialTheme.colorScheme.primary else Color(Palette.Background),
        border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else Color(Palette.OutlineMuted)),
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun ActionSkillButton(
    title: String,
    subtitle: String,
    iconRes: Int,
    enabled: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = accent.copy(alpha = 0.24f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            disabledContainerColor = Color(Palette.Background),
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
        ),
        border = BorderStroke(1.dp, if (enabled) accent else Color(Palette.OutlineMuted)),
        modifier = modifier.height(66.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Image(
                painter = painterResource(iconRes),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(26.dp).clip(RoundedCornerShape(6.dp)),
            )
            Text(
                text = title,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                fontSize = 8.sp,
                color = if (enabled) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

private fun skillIconRes(skill: PartySkillDef?): Int {
    if (skill == null) return R.drawable.party_skill_buff
    return when (skill.effect) {
        PartySkillEffect.PartyHeal -> R.drawable.party_skill_heal
        PartySkillEffect.PartyAtkUp,
        PartySkillEffect.PartyDefUp,
        PartySkillEffect.SelfFocus -> R.drawable.party_skill_buff
        else -> when (skill.element) {
            Element.Water -> R.drawable.party_skill_ice
            Element.Wind -> R.drawable.party_skill_wind
            Element.Fire -> R.drawable.party_skill_fire
            Element.Light -> R.drawable.party_skill_light
            Element.Earth -> R.drawable.party_skill_earth
            Element.Dark -> R.drawable.party_skill_dark
            Element.None -> R.drawable.party_skill_buff
        }
    }
}

private fun stageTitleRes(stage: PartyStageKind): Int = when (stage) {
    PartyStageKind.RuinsExpedition -> R.string.party_stage_ruins_title
    PartyStageKind.ForestAmbush -> R.string.party_stage_forest_title
    PartyStageKind.DragonLair -> R.string.party_stage_dragon_title
    PartyStageKind.ArenaGolem -> R.string.party_arena_golem_title
    PartyStageKind.ArenaDragon -> R.string.party_arena_dragon_title
}

private fun stageDescRes(stage: PartyStageKind): Int = when (stage) {
    PartyStageKind.RuinsExpedition -> R.string.party_stage_ruins_desc
    PartyStageKind.ForestAmbush -> R.string.party_stage_forest_desc
    PartyStageKind.DragonLair -> R.string.party_stage_dragon_desc
    PartyStageKind.ArenaGolem -> R.string.party_arena_golem_desc
    PartyStageKind.ArenaDragon -> R.string.party_arena_dragon_desc
}

private fun elementNameRes(element: Element): Int = when (element) {
    Element.Fire -> R.string.party_elem_fire
    Element.Water -> R.string.party_elem_water
    Element.Wind -> R.string.party_elem_wind
    Element.Earth -> R.string.party_elem_earth
    Element.Light -> R.string.party_elem_light
    Element.Dark -> R.string.party_elem_dark
    Element.None -> R.string.party_elem_none
}
