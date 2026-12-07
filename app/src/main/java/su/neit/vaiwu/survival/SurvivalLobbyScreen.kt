package su.neit.vaiwu.survival

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import su.neit.vaiwu.Palette
import su.neit.vaiwu.R
import su.neit.vaiwu.VaiwuColors
import su.neit.vaiwu.VaiwuPrimaryButton
import su.neit.vaiwu.VaiwuRadius
import su.neit.vaiwu.VaiwuSpacing
import su.neit.vaiwu.loadAssetBitmap

/**
 * Pre-run lobby for Survival mode where the player picks the game mode
 * (extensible catalog, currently [SurvivalMode.Classic]) and arena biome map.
 */
@Composable
fun SurvivalLobbyScreen(
    selectedMode: SurvivalMode,
    selectedMap: SurvivalMapKind,
    canStart: Boolean,
    onSelectMode: (SurvivalMode) -> Unit,
    onSelectMap: (SurvivalMapKind) -> Unit,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val previewBitmaps = remember { mutableStateMapOf<String, Bitmap>() }
    val previewAssets = remember {
        buildList {
            for (map in SurvivalMapKind.entries) {
                add(map.previewTile)
                map.obstaclePool.firstOrNull()?.let { add(it.assetFile) }
            }
        }.distinct()
    }

    LaunchedEffect(previewAssets) {
        for (name in previewAssets) {
            if (previewBitmaps.containsKey(name)) continue
            val decoded = withContext(Dispatchers.IO) { loadAssetBitmap(context.applicationContext, name) }
            if (decoded != null) previewBitmaps[name] = decoded
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                start = VaiwuSpacing.screenPadding,
                end = VaiwuSpacing.screenPadding,
                top = VaiwuSpacing.medium,
                bottom = VaiwuSpacing.large,
            ),
        verticalArrangement = Arrangement.spacedBy(VaiwuSpacing.medium),
    ) {
        Text(
            text = stringResource(R.string.survival_lobby_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Section 1: Game modes
        Text(
            text = stringResource(R.string.survival_lobby_mode_section),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Column(verticalArrangement = Arrangement.spacedBy(VaiwuSpacing.small)) {
            for (mode in SurvivalMode.entries) {
                SurvivalModeCard(
                    mode = mode,
                    selected = mode == selectedMode,
                    onClick = { onSelectMode(mode) },
                )
            }
            Text(
                text = stringResource(R.string.survival_lobby_mode_more_hint),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Section 2: Arena maps
        Text(
            text = stringResource(R.string.survival_lobby_map_section),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Column(verticalArrangement = Arrangement.spacedBy(VaiwuSpacing.itemGap)) {
            for (map in SurvivalMapKind.entries) {
                val floorBmp = previewBitmaps[map.previewTile]
                val propBmp = map.obstaclePool.firstOrNull()?.let { previewBitmaps[it.assetFile] }
                SurvivalMapCard(
                    mapKind = map,
                    selected = map == selectedMap,
                    floorBitmap = floorBmp,
                    propBitmap = propBmp,
                    onClick = { onSelectMap(map) },
                )
            }
        }

        Spacer(Modifier.height(VaiwuSpacing.small))

        VaiwuPrimaryButton(
            text = stringResource(R.string.survival_lobby_start),
            onClick = onStart,
            enabled = canStart,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SurvivalModeCard(
    mode: SurvivalMode,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.surfaceVariant
    } else {
        MaterialTheme.colorScheme.surface
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        border = BorderStroke(if (selected) 2.dp else 1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(VaiwuSpacing.medium),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(modeTitleRes(mode)),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(VaiwuSpacing.small))
                Surface(
                    shape = RoundedCornerShape(VaiwuRadius.chip),
                    color = if (selected) MaterialTheme.colorScheme.primary else Color(Palette.SurfaceVariant),
                ) {
                    Text(
                        text = stringResource(
                            if (selected) R.string.survival_lobby_selected else modeBadgeRes(mode),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else VaiwuColors.accent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
            Text(
                text = stringResource(modeDescRes(mode)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SurvivalMapCard(
    mapKind: SurvivalMapKind,
    selected: Boolean,
    floorBitmap: Bitmap?,
    propBitmap: Bitmap?,
    onClick: () -> Unit,
) {
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.surfaceVariant
    } else {
        MaterialTheme.colorScheme.surface
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 92.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        border = BorderStroke(if (selected) 2.dp else 1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(VaiwuSpacing.medium),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(VaiwuSpacing.medium),
        ) {
            // Live biome preview thumbnail (floor tile + signature obstacle prop)
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(VaiwuRadius.field))
                    .background(Color(mapKind.fallbackTileA))
                    .border(
                        width = 1.5.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        shape = RoundedCornerShape(VaiwuRadius.field),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (floorBitmap != null) {
                    Image(
                        bitmap = floorBitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                if (propBitmap != null) {
                    Image(
                        bitmap = propBitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(58.dp)
                            .padding(4.dp),
                    )
                }
            }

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
                        text = stringResource(mapTitleRes(mapKind)),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) {
                        Spacer(Modifier.width(VaiwuSpacing.small))
                        Surface(
                            shape = RoundedCornerShape(VaiwuRadius.chip),
                            color = MaterialTheme.colorScheme.primary,
                        ) {
                            Text(
                                text = stringResource(R.string.survival_lobby_selected),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
                Text(
                    text = stringResource(mapDescRes(mapKind)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(mapBadgeRes(mapKind)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

private fun modeTitleRes(mode: SurvivalMode): Int = when (mode) {
    SurvivalMode.Classic -> R.string.survival_mode_classic_title
    SurvivalMode.Nightmare -> R.string.survival_mode_nightmare_title
}

private fun modeDescRes(mode: SurvivalMode): Int = when (mode) {
    SurvivalMode.Classic -> R.string.survival_mode_classic_desc
    SurvivalMode.Nightmare -> R.string.survival_mode_nightmare_desc
}

private fun modeBadgeRes(mode: SurvivalMode): Int = when (mode) {
    SurvivalMode.Classic -> R.string.survival_mode_classic_badge
    SurvivalMode.Nightmare -> R.string.survival_mode_nightmare_badge
}

private fun mapTitleRes(map: SurvivalMapKind): Int = when (map) {
    SurvivalMapKind.StoneRuins -> R.string.survival_map_ruins_title
    SurvivalMapKind.TwilightForest -> R.string.survival_map_forest_title
    SurvivalMapKind.AncientLabyrinth -> R.string.survival_map_labyrinth_title
}

private fun mapDescRes(map: SurvivalMapKind): Int = when (map) {
    SurvivalMapKind.StoneRuins -> R.string.survival_map_ruins_desc
    SurvivalMapKind.TwilightForest -> R.string.survival_map_forest_desc
    SurvivalMapKind.AncientLabyrinth -> R.string.survival_map_labyrinth_desc
}

private fun mapBadgeRes(map: SurvivalMapKind): Int = when (map) {
    SurvivalMapKind.StoneRuins -> R.string.survival_map_ruins_badge
    SurvivalMapKind.TwilightForest -> R.string.survival_map_forest_badge
    SurvivalMapKind.AncientLabyrinth -> R.string.survival_map_labyrinth_badge
}
