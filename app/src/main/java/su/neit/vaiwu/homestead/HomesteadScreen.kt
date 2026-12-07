package su.neit.vaiwu.homestead

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import su.neit.vaiwu.CoinChip
import su.neit.vaiwu.Palette
import su.neit.vaiwu.R
import su.neit.vaiwu.VaiwuPrimaryButton
import su.neit.vaiwu.VaiwuRadius
import su.neit.vaiwu.VaiwuSecondaryButton
import su.neit.vaiwu.VaiwuSpacing
import su.neit.vaiwu.loadAssetBitmap

private const val NANOS_PER_SEC = 1_000_000_000f

private enum class HomesteadModal {
    None,
    Inventory,
    Shop,
}

/**
 * Interactive Homestead screen (Stardew-style House + Exterior Yard).
 *
 * Hosts the 60 FPS tile canvas, room furniture editor, backpack inventory,
 * and interior furniture shop.
 */
@Composable
fun HomesteadScreen(
    engine: HomesteadEngine,
    characterId: Int,
    coins: Int,
    hour: Int,
    isSleeping: Boolean = false,
    onEvent: (HomesteadEvent) -> Unit,
    onSaveState: (HomesteadSaveState) -> Unit,
    onBuyFurniture: (FurnitureKind) -> Boolean,
    onBuyFloor: (FloorStyle) -> Boolean,
    onBuyWall: (WallStyle) -> Boolean,
    onHint: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var snapshot by remember(engine) { mutableStateOf(engine.snapshot()) }
    var editMode by remember(engine) { mutableStateOf(false) }
    var modal by remember(engine) { mutableStateOf(HomesteadModal.None) }
    var placingKind by remember(engine) { mutableStateOf<FurnitureKind?>(null) }
    var selectedPlacedId by remember(engine) { mutableStateOf<Int?>(null) }

    var joyX by remember(engine) { mutableFloatStateOf(0f) }
    var joyY by remember(engine) { mutableFloatStateOf(0f) }

    val currentOnEvent by rememberUpdatedState(onEvent)
    val currentOnSave by rememberUpdatedState(onSaveState)
    val cantPlaceHint = stringResource(R.string.homestead_cant_place)
    val placedHint = stringResource(R.string.homestead_placed_ok)
    val movedHint = stringResource(R.string.homestead_moved_ok)
    val pickedUpHint = stringResource(R.string.homestead_picked_up_ok)

    LaunchedEffect(engine) {
        var lastNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                if (lastNs != 0L && modal == HomesteadModal.None) {
                    val dt = (frameNs - lastNs) / NANOS_PER_SEC
                    val events = engine.step(dt, if (editMode) 0f else joyX, if (editMode) 0f else joyY)
                    snapshot = engine.snapshot()
                    for (ev in events) {
                        if (ev == HomesteadEvent.OpenInventory) {
                            modal = HomesteadModal.Inventory
                        } else {
                            currentOnEvent(ev)
                        }
                    }
                }
                lastNs = frameNs
            }
        }
    }

    Box(modifier = modifier.fillMaxSize().background(Color(Palette.Background))) {
        HomesteadCanvas(
            snapshot = snapshot,
            characterId = characterId,
            hour = hour,
            isSleeping = isSleeping,
            editMode = editMode,
            selectedPlacedId = selectedPlacedId,
            placingKind = placingKind,
            onFindFurnitureAt = { tx, ty -> engine.furnitureHitAt(tx, ty) },
            onCheckValidMove = { item, rawX, rawY ->
                val (cx, cy) = engine.clampedPlacementOrigin(item.kind, rawX, rawY)
                Triple(cx, cy, engine.canPlace(item.kind, cx, cy, ignoreInstanceId = item.instanceId))
            },
            onCommitDragMove = { instanceId, tx, ty ->
                if (engine.movePlaced(instanceId, tx, ty)) {
                    selectedPlacedId = instanceId
                    snapshot = engine.snapshot()
                    currentOnSave(engine.exportSaveState())
                    onHint(movedHint)
                } else {
                    onHint(cantPlaceHint)
                }
            },
            onTileTap = { tx, ty ->
                if (editMode && snapshot.zone == HomesteadZone.HouseInterior) {
                    val activePlaceKind = placingKind
                    val activeSelId = selectedPlacedId
                    val hit = engine.furnitureHitAt(tx, ty)
                    when {
                        activePlaceKind != null -> {
                            val (cx, cy) = engine.clampedPlacementOrigin(activePlaceKind, tx, ty)
                            if (engine.placeFromInventory(activePlaceKind, cx, cy)) {
                                if ((engine.snapshot().inventory[activePlaceKind] ?: 0) <= 0) {
                                    placingKind = null
                                }
                                snapshot = engine.snapshot()
                                currentOnSave(engine.exportSaveState())
                                onHint(placedHint)
                            } else {
                                onHint(cantPlaceHint)
                            }
                        }
                        // Tapping another furniture item selects it; tapping an empty tile moves the selected item directly!
                        hit != null && hit.instanceId != activeSelId -> {
                            selectedPlacedId = hit.instanceId
                        }
                        activeSelId != null -> {
                            val sel = snapshot.placedFurniture.firstOrNull { it.instanceId == activeSelId }
                            if (sel != null) {
                                val (cx, cy) = engine.clampedPlacementOrigin(sel.kind, tx, ty)
                                if (engine.movePlaced(activeSelId, cx, cy)) {
                                    selectedPlacedId = null
                                    snapshot = engine.snapshot()
                                    currentOnSave(engine.exportSaveState())
                                    onHint(movedHint)
                                } else {
                                    onHint(cantPlaceHint)
                                }
                            } else {
                                selectedPlacedId = null
                            }
                        }
                        else -> {
                            selectedPlacedId = null
                        }
                    }
                } else {
                    if (isSleeping && snapshot.zone == HomesteadZone.HouseInterior &&
                        engine.furnitureHitAt(tx, ty)?.kind == FurnitureKind.Bed
                    ) {
                        currentOnEvent(HomesteadEvent.OpenSleep)
                    } else {
                        engine.tapTile(tx, ty)
                        snapshot = engine.snapshot()
                    }
                }
            },
            onJoystickInput = { x, y ->
                joyX = x
                joyY = y
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Top HUD bar (Zone badge + Coins + Quick Door Toggle)
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = VaiwuSpacing.medium, vertical = VaiwuSpacing.small),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(VaiwuRadius.pill),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Text(
                    text = stringResource(
                        if (snapshot.zone == HomesteadZone.HouseInterior) {
                            R.string.homestead_zone_house
                        } else {
                            R.string.homestead_zone_yard
                        },
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoinChip(coins = coins)
                Surface(
                    shape = RoundedCornerShape(VaiwuRadius.pill),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .clip(RoundedCornerShape(VaiwuRadius.pill))
                        .clickable {
                            editMode = false
                            placingKind = null
                            selectedPlacedId = null
                            val ev = engine.toggleZone()
                            snapshot = engine.snapshot()
                            currentOnEvent(ev)
                        },
                ) {
                    Text(
                        text = stringResource(
                            if (snapshot.zone == HomesteadZone.HouseInterior) {
                                R.string.homestead_go_yard
                            } else {
                                R.string.homestead_go_house
                            },
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }

        // Bottom Controls: either Edit Mode tray or Normal Action Bar
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(
                    start = VaiwuSpacing.medium,
                    end = VaiwuSpacing.medium,
                    bottom = VaiwuSpacing.large,
                ),
            verticalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
        ) {
            if (editMode && snapshot.zone == HomesteadZone.HouseInterior) {
                val selId = selectedPlacedId
                val selectedItem = selId?.let { id -> snapshot.placedFurniture.firstOrNull { it.instanceId == id } }
                if (selectedItem != null) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = VaiwuSpacing.medium, vertical = VaiwuSpacing.small),
                            horizontalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(furnitureNameRes(selectedItem.kind)),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = stringResource(R.string.homestead_editor_moving_hint),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            VaiwuSecondaryButton(
                                text = stringResource(R.string.homestead_action_store),
                                onClick = {
                                    if (engine.pickUpToInventory(selectedItem.instanceId)) {
                                        selectedPlacedId = null
                                        snapshot = engine.snapshot()
                                        currentOnSave(engine.exportSaveState())
                                        onHint(pickedUpHint)
                                    }
                                },
                            )
                        }
                    }
                }

                EditorBottomTray(
                    snapshot = snapshot,
                    placingKind = placingKind,
                    movingActive = selectedItem != null,
                    onSelectPlace = { kind ->
                        selectedPlacedId = null
                        placingKind = if (placingKind == kind) null else kind
                    },
                    onOpenShop = { modal = HomesteadModal.Shop },
                    onDone = {
                        editMode = false
                        placingKind = null
                        selectedPlacedId = null
                    },
                )
            } else {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(VaiwuSpacing.small),
                        horizontalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
                    ) {
                        HomesteadToolbarButton(
                            text = stringResource(R.string.homestead_btn_decorate),
                            primary = false,
                            onClick = {
                                if (snapshot.zone != HomesteadZone.HouseInterior) {
                                    engine.toggleZone()
                                    snapshot = engine.snapshot()
                                }
                                editMode = true
                            },
                            modifier = Modifier.weight(1f),
                        )
                        HomesteadToolbarButton(
                            text = stringResource(R.string.homestead_btn_inventory),
                            primary = false,
                            onClick = { modal = HomesteadModal.Inventory },
                            modifier = Modifier.weight(1f),
                        )
                        HomesteadToolbarButton(
                            text = stringResource(R.string.homestead_btn_shop),
                            primary = true,
                            onClick = { modal = HomesteadModal.Shop },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Modals: Inventory or Interior Shop
        when (modal) {
            HomesteadModal.Inventory -> HomesteadInventoryOverlay(
                snapshot = snapshot,
                onPlaceItem = { kind ->
                    modal = HomesteadModal.None
                    if (snapshot.zone != HomesteadZone.HouseInterior) {
                        engine.toggleZone()
                        snapshot = engine.snapshot()
                    }
                    editMode = true
                    placingKind = kind
                    selectedPlacedId = null
                },
                onApplyFloor = { style ->
                    if (engine.setFloorStyle(style)) {
                        snapshot = engine.snapshot()
                        currentOnSave(engine.exportSaveState())
                    }
                },
                onApplyWall = { style ->
                    if (engine.setWallStyle(style)) {
                        snapshot = engine.snapshot()
                        currentOnSave(engine.exportSaveState())
                    }
                },
                onClose = { modal = HomesteadModal.None },
            )
            HomesteadModal.Shop -> HomesteadShopOverlay(
                snapshot = snapshot,
                coins = coins,
                onBuyFurniture = { kind ->
                    if (onBuyFurniture(kind)) {
                        engine.addPurchasedFurniture(kind)
                        snapshot = engine.snapshot()
                        currentOnSave(engine.exportSaveState())
                    }
                },
                onBuyFloor = { style ->
                    if (onBuyFloor(style)) {
                        engine.unlockAndApplyFloor(style)
                        snapshot = engine.snapshot()
                        currentOnSave(engine.exportSaveState())
                    }
                },
                onBuyWall = { style ->
                    if (onBuyWall(style)) {
                        engine.unlockAndApplyWall(style)
                        snapshot = engine.snapshot()
                        currentOnSave(engine.exportSaveState())
                    }
                },
                onClose = { modal = HomesteadModal.None },
            )
            HomesteadModal.None -> Unit
        }
    }
}

@Composable
private fun HomesteadToolbarButton(
    text: String,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = if (primary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
    val content = if (primary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val border = if (primary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    Surface(
        shape = RoundedCornerShape(VaiwuRadius.field),
        color = container,
        border = BorderStroke(1.dp, border),
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(VaiwuRadius.field))
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = content,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EditorBottomTray(
    snapshot: HomesteadSnapshot,
    placingKind: FurnitureKind?,
    movingActive: Boolean,
    onSelectPlace: (FurnitureKind) -> Unit,
    onOpenShop: () -> Unit,
    onDone: () -> Unit,
) {
    val owned = snapshot.inventory.entries.filter { it.value > 0 }.sortedBy { it.key.ordinal }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(VaiwuSpacing.small),
            verticalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = when {
                        movingActive -> stringResource(R.string.homestead_editor_moving_hint)
                        placingKind != null -> stringResource(
                            R.string.homestead_editor_placing_hint,
                            stringResource(furnitureNameRes(placingKind)),
                        )
                        else -> stringResource(R.string.homestead_editor_idle_hint)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(VaiwuSpacing.small))
                VaiwuPrimaryButton(
                    text = stringResource(R.string.homestead_btn_done),
                    onClick = onDone,
                )
            }

            if (owned.isEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.homestead_inventory_empty_furniture),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    VaiwuSecondaryButton(
                        text = stringResource(R.string.homestead_btn_shop),
                        onClick = onOpenShop,
                    )
                }
            } else {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
                    contentPadding = PaddingValues(horizontal = 2.dp),
                ) {
                    items(owned, key = { it.key.id }) { (kind, count) ->
                        val selected = placingKind == kind
                        Surface(
                            shape = RoundedCornerShape(VaiwuRadius.field),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .clip(RoundedCornerShape(VaiwuRadius.field))
                                .clickable { onSelectPlace(kind) },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                AssetThumb(kind.assetFile, sizeDp = 28)
                                Text(
                                    text = "${stringResource(furnitureNameRes(kind))} ×$count",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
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
private fun HomesteadInventoryOverlay(
    snapshot: HomesteadSnapshot,
    onPlaceItem: (FurnitureKind) -> Unit,
    onApplyFloor: (FloorStyle) -> Unit,
    onApplyWall: (WallStyle) -> Unit,
    onClose: () -> Unit,
) {
    var tab by remember { mutableStateOf(HomesteadItemCategory.Furniture) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.65f))
            .clickable(onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .heightIn(max = 540.dp)
                .clickable(enabled = false) {},
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(VaiwuSpacing.medium),
                verticalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.homestead_inventory_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    VaiwuSecondaryButton(text = stringResource(R.string.homestead_btn_close), onClick = onClose)
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(VaiwuSpacing.small)) {
                    items(HomesteadItemCategory.entries) { cat ->
                        FilterChip(
                            selected = tab == cat,
                            onClick = { tab = cat },
                            label = { Text(stringResource(categoryLabelRes(cat))) },
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
                ) {
                    when (tab) {
                        HomesteadItemCategory.Furniture,
                        HomesteadItemCategory.Decor,
                        -> {
                            val itemsInCat = snapshot.inventory.entries
                                .filter { it.key.category == tab && it.value > 0 }
                                .sortedBy { it.key.ordinal }
                            if (itemsInCat.isEmpty()) {
                                item {
                                    Text(
                                        text = stringResource(R.string.homestead_inventory_empty_category),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = VaiwuSpacing.medium),
                                    )
                                }
                            } else {
                                items(itemsInCat, key = { it.key.id }) { (kind, count) ->
                                    Surface(
                                        shape = MaterialTheme.shapes.medium,
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(VaiwuSpacing.small),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
                                        ) {
                                            AssetThumb(kind.assetFile, sizeDp = 44)
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "${stringResource(furnitureNameRes(kind))} ×$count",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                                Text(
                                                    text = stringResource(furnitureDescRes(kind)),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            VaiwuPrimaryButton(
                                                text = stringResource(R.string.homestead_action_place),
                                                onClick = { onPlaceItem(kind) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        HomesteadItemCategory.Surface -> {
                            items(snapshot.unlockedFloors.sortedBy { it.ordinal }, key = { "f_${it.id}" }) { floor ->
                                val active = snapshot.floorStyle == floor
                                SurfaceRow(
                                    title = stringResource(floorNameRes(floor)),
                                    assetFile = floor.assetFile,
                                    swatchColor = Color(floor.fallbackColor),
                                    active = active,
                                    onApply = { onApplyFloor(floor) },
                                )
                            }
                            items(snapshot.unlockedWalls.sortedBy { it.ordinal }, key = { "w_${it.id}" }) { wall ->
                                val active = snapshot.wallStyle == wall
                                SurfaceRow(
                                    title = stringResource(wallNameRes(wall)),
                                    assetFile = null,
                                    swatchColor = Color(wall.wallColor),
                                    active = active,
                                    onApply = { onApplyWall(wall) },
                                )
                            }
                        }
                        HomesteadItemCategory.Resources -> {
                            item {
                                Text(
                                    text = stringResource(R.string.homestead_resources_coming_soon),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = VaiwuSpacing.medium),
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
private fun HomesteadShopOverlay(
    snapshot: HomesteadSnapshot,
    coins: Int,
    onBuyFurniture: (FurnitureKind) -> Unit,
    onBuyFloor: (FloorStyle) -> Unit,
    onBuyWall: (WallStyle) -> Unit,
    onClose: () -> Unit,
) {
    var tab by remember { mutableStateOf(HomesteadItemCategory.Furniture) }
    val shopTabs = listOf(HomesteadItemCategory.Furniture, HomesteadItemCategory.Decor, HomesteadItemCategory.Surface)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.65f))
            .clickable(onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 560.dp)
                .clickable(enabled = false) {},
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(VaiwuSpacing.medium),
                verticalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.homestead_shop_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CoinChip(coins = coins)
                        VaiwuSecondaryButton(text = stringResource(R.string.homestead_btn_close), onClick = onClose)
                    }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(VaiwuSpacing.small)) {
                    items(shopTabs) { cat ->
                        FilterChip(
                            selected = tab == cat,
                            onClick = { tab = cat },
                            label = { Text(stringResource(categoryLabelRes(cat))) },
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
                ) {
                    if (tab == HomesteadItemCategory.Surface) {
                        items(FloorStyle.entries.filter { it.price > 0 }, key = { "sf_${it.id}" }) { floor ->
                            val owned = floor in snapshot.unlockedFloors
                            ShopRow(
                                title = stringResource(floorNameRes(floor)),
                                subtitle = stringResource(R.string.homestead_surface_floor_tag),
                                assetFile = floor.assetFile,
                                swatchColor = Color(floor.fallbackColor),
                                price = floor.price,
                                ownedAlready = owned,
                                canAfford = coins >= floor.price,
                                onBuy = { onBuyFloor(floor) },
                            )
                        }
                        items(WallStyle.entries.filter { it.price > 0 }, key = { "sw_${it.id}" }) { wall ->
                            val owned = wall in snapshot.unlockedWalls
                            ShopRow(
                                title = stringResource(wallNameRes(wall)),
                                subtitle = stringResource(R.string.homestead_surface_wall_tag),
                                assetFile = null,
                                swatchColor = Color(wall.wallColor),
                                price = wall.price,
                                ownedAlready = owned,
                                canAfford = coins >= wall.price,
                                onBuy = { onBuyWall(wall) },
                            )
                        }
                    } else {
                        val list = FurnitureKind.entries.filter { it.category == tab }
                        items(list, key = { it.id }) { kind ->
                            val bagCount = snapshot.inventory[kind] ?: 0
                            val subtitle = if (bagCount > 0) {
                                "${stringResource(furnitureDescRes(kind))} · ${stringResource(R.string.homestead_in_bag_count, bagCount)}"
                            } else {
                                stringResource(furnitureDescRes(kind))
                            }
                            ShopRow(
                                title = stringResource(furnitureNameRes(kind)),
                                subtitle = subtitle,
                                assetFile = kind.assetFile,
                                swatchColor = Color(Palette.SurfaceVariant),
                                price = kind.price,
                                ownedAlready = false,
                                canAfford = coins >= kind.price,
                                onBuy = { onBuyFurniture(kind) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SurfaceRow(
    title: String,
    assetFile: String?,
    swatchColor: Color,
    active: Boolean,
    onApply: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(VaiwuSpacing.small),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
        ) {
            if (assetFile != null) {
                AssetThumb(assetFile, sizeDp = 40)
            } else {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(VaiwuRadius.chip))
                        .background(swatchColor)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(VaiwuRadius.chip)),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            if (active) {
                Text(
                    text = stringResource(R.string.homestead_surface_active),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
            } else {
                VaiwuPrimaryButton(
                    text = stringResource(R.string.homestead_action_apply),
                    onClick = onApply,
                )
            }
        }
    }
}

@Composable
private fun ShopRow(
    title: String,
    subtitle: String,
    assetFile: String?,
    swatchColor: Color,
    price: Int,
    ownedAlready: Boolean,
    canAfford: Boolean,
    onBuy: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(VaiwuSpacing.small),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
        ) {
            if (assetFile != null) {
                AssetThumb(assetFile, sizeDp = 44)
            } else {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(VaiwuRadius.chip))
                        .background(swatchColor)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(VaiwuRadius.chip)),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (ownedAlready) {
                Text(
                    text = stringResource(R.string.homestead_owned_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Bold,
                )
            } else {
                VaiwuPrimaryButton(
                    text = "$price ●",
                    onClick = onBuy,
                    enabled = canAfford,
                    modifier = Modifier.defaultMinSize(minWidth = 72.dp),
                )
            }
        }
    }
}

@Composable
private fun AssetThumb(assetFile: String, sizeDp: Int) {
    val context = LocalContext.current
    val cache = remember { mutableStateMapOf<String, Bitmap>() }
    LaunchedEffect(assetFile) {
        if (!cache.containsKey(assetFile)) {
            val decoded = withContext(Dispatchers.IO) { loadAssetBitmap(context.applicationContext, assetFile) }
            if (decoded != null) cache[assetFile] = decoded
        }
    }
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(VaiwuRadius.chip))
            .background(Color(Palette.Background)),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = cache[assetFile]
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(2.dp),
            )
        }
    }
}

private fun categoryLabelRes(cat: HomesteadItemCategory): Int = when (cat) {
    HomesteadItemCategory.Furniture -> R.string.homestead_cat_furniture
    HomesteadItemCategory.Decor -> R.string.homestead_cat_decor
    HomesteadItemCategory.Surface -> R.string.homestead_cat_surface
    HomesteadItemCategory.Resources -> R.string.homestead_cat_resources
}

private fun floorNameRes(style: FloorStyle): Int = when (style) {
    FloorStyle.WarmWood -> R.string.homestead_floor_warm_wood
    FloorStyle.DarkParquet -> R.string.homestead_floor_dark_parquet
    FloorStyle.CozyCarpet -> R.string.homestead_floor_cozy_carpet
    FloorStyle.StoneTiles -> R.string.homestead_floor_stone_tiles
}

private fun wallNameRes(style: WallStyle): Int = when (style) {
    WallStyle.TwilightViolet -> R.string.homestead_wall_violet
    WallStyle.WarmCream -> R.string.homestead_wall_cream
    WallStyle.ForestSage -> R.string.homestead_wall_sage
}

private fun furnitureNameRes(kind: FurnitureKind): Int = when (kind) {
    FurnitureKind.Bed -> R.string.homestead_item_bed
    FurnitureKind.Table -> R.string.homestead_item_table
    FurnitureKind.Chair -> R.string.homestead_item_chair
    FurnitureKind.Wardrobe -> R.string.homestead_item_wardrobe
    FurnitureKind.Chest -> R.string.homestead_item_chest
    FurnitureKind.Bookshelf -> R.string.homestead_item_bookshelf
    FurnitureKind.Fireplace -> R.string.homestead_item_fireplace
    FurnitureKind.Plant -> R.string.homestead_item_plant
    FurnitureKind.Lamp -> R.string.homestead_item_lamp
    FurnitureKind.Rug -> R.string.homestead_item_rug
    FurnitureKind.Plushie -> R.string.homestead_item_plushie
}

private fun furnitureDescRes(kind: FurnitureKind): Int = when (kind) {
    FurnitureKind.Bed -> R.string.homestead_item_bed_desc
    FurnitureKind.Table -> R.string.homestead_item_table_desc
    FurnitureKind.Chair -> R.string.homestead_item_chair_desc
    FurnitureKind.Wardrobe -> R.string.homestead_item_wardrobe_desc
    FurnitureKind.Chest -> R.string.homestead_item_chest_desc
    FurnitureKind.Bookshelf -> R.string.homestead_item_bookshelf_desc
    FurnitureKind.Fireplace -> R.string.homestead_item_fireplace_desc
    FurnitureKind.Plant -> R.string.homestead_item_plant_desc
    FurnitureKind.Lamp -> R.string.homestead_item_lamp_desc
    FurnitureKind.Rug -> R.string.homestead_item_rug_desc
    FurnitureKind.Plushie -> R.string.homestead_item_plushie_desc
}
