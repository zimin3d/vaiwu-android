package su.neit.vaiwu.homestead

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import su.neit.vaiwu.Emotion
import su.neit.vaiwu.LocalActiveHeroineId
import su.neit.vaiwu.Palette
import su.neit.vaiwu.characterIds
import su.neit.vaiwu.emotionIds
import su.neit.vaiwu.loadAssetBitmap
import su.neit.vaiwu.resolveDownloadedHeroineBedSleepFrame
import su.neit.vaiwu.resolveDownloadedHeroineFrames
import su.neit.vaiwu.resolveDownloadedHeroineWalkFrames
import su.neit.vaiwu.resolveSpriteFrames
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private const val TAP_SLOP_PX = 16f
private const val JOYSTICK_MAX_RADIUS_PX = 120f
private const val DIORAMA_ASPECT = 960f / 540f

/** Live drag-and-drop preview state while dragging a furniture item in Edit Mode. */
data class DragPreview(
    val instanceId: Int,
    val kind: FurnitureKind,
    val tileX: Int,
    val tileY: Int,
    val valid: Boolean,
)

/**
 * Pure 2.5D diorama projection mapping between engine tile coordinates and
 * screen pixels on the 16:9 anime diorama stage (for both Portrait & Landscape).
 */
internal data class DioramaViewport(
    val stageLeft: Float,
    val stageTop: Float,
    val stageW: Float,
    val stageH: Float,
    val floorLeft: Float,
    val floorTop: Float,
    val floorW: Float,
    val floorH: Float,
    val gridWidth: Int,
    val minWalkableRow: Int,
    val walkableRows: Int,
    val zone: HomesteadZone,
) {
    val tileStepX: Float get() = floorW / gridWidth.coerceAtLeast(1)
    val tileStepY: Float get() = floorH / walkableRows.coerceAtLeast(1)
    /** Unified visual scale reference proportional to the stage size. */
    val unitPx: Float get() = (tileStepX * 0.60f + tileStepY * 0.40f).coerceAtLeast(24f)

    fun tileXToScreen(tx: Float): Float = floorLeft + tx * tileStepX

    fun tileYToScreen(ty: Float): Float = floorTop + (ty - minWalkableRow) * tileStepY

    /** Depth scale (0.86 near back wall/fence -> 1.10 at foreground floor edge). */
    fun depthScaleAt(ty: Float): Float {
        val t = ((ty - minWalkableRow) / walkableRows.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
        return 0.86f + t * 0.24f
    }

    /** Inverse mapping from a screen tap/drag point back to discrete engine tile `(tx, ty)`. */
    fun screenToTile(sx: Float, sy: Float): Pair<Int, Int> {
        // Direct tap on the painted arched wooden door on the left wall / cottage facade
        if (zone == HomesteadZone.HouseInterior) {
            if (sx in stageLeft..(stageLeft + stageW * 0.16f) &&
                sy in (stageTop + stageH * 0.12f)..(floorTop + tileStepY * 2.8f)
            ) {
                return HomesteadCatalog.HOUSE_DOOR_X to HomesteadCatalog.HOUSE_DOOR_Y
            }
        } else {
            if (sx in stageLeft..(stageLeft + stageW * 0.18f) &&
                sy in (stageTop + stageH * 0.14f)..(floorTop + tileStepY * 1.4f)
            ) {
                return HomesteadCatalog.YARD_DOOR_X to HomesteadCatalog.YARD_DOOR_Y
            }
        }
        val tx = floor((sx - floorLeft) / tileStepX).toInt()
        val ty = minWalkableRow + floor((sy - floorTop) / tileStepY).toInt()
        return tx to ty
    }
}

internal fun computeDioramaViewport(
    canvasW: Float,
    canvasH: Float,
    snap: HomesteadSnapshot,
    editMode: Boolean,
): DioramaViewport {
    val w = canvasW.coerceAtLeast(1f)
    val h = canvasH.coerceAtLeast(1f)
    val isLandscape = w > h

    val stageW: Float
    val stageH: Float
    if (isLandscape) {
        // Fill the landscape canvas edge-to-edge while preserving exact 16:9 proportions
        val scale = maxOf(w / 960f, h / 540f)
        stageW = 960f * scale
        stageH = 540f * scale
    } else if (editMode && snap.zone == HomesteadZone.HouseInterior) {
        // In portrait Edit Mode, fit the full width of the room so every tile is visible at once
        stageW = w
        stageH = (w / DIORAMA_ASPECT).coerceAtMost(h * 0.86f)
    } else {
        // In portrait Play Mode, use a lush wide diorama that pans smoothly horizontally with the heroine
        stageH = minOf(h * 0.72f, w * 0.90f)
        stageW = maxOf(w, stageH * DIORAMA_ASPECT)
    }

    val stageTop = if (stageH <= h) {
        val bias = if (editMode && snap.zone == HomesteadZone.HouseInterior) 0.42f else 0.50f
        (h - stageH) * bias
    } else {
        // Bottom-weighted crop in ultra-wide landscape so the entire floor stays visible
        (h - stageH) * 0.82f
    }

    val isHouse = snap.zone == HomesteadZone.HouseInterior
    val minRow = if (isHouse) HomesteadCatalog.HOUSE_WALL_ROWS else HomesteadCatalog.YARD_HORIZON_ROWS
    val walkRows = (snap.gridHeight - minRow).coerceAtLeast(1)

    val floorLeftFrac = if (isHouse) 0.09f else 0.03f
    val floorRightFrac = if (isHouse) 0.93f else 0.97f
    val floorTopFrac = if (isHouse) 0.445f else 0.465f
    val floorBottomFrac = if (isHouse) 0.945f else 0.965f

    val stageLeft = if (stageW <= w) {
        (w - stageW) * 0.5f
    } else {
        val playerFracX = floorLeftFrac + (snap.playerX / snap.gridWidth.coerceAtLeast(1)) * (floorRightFrac - floorLeftFrac)
        val desired = w * 0.5f - playerFracX * stageW
        desired.coerceIn(w - stageW, 0f)
    }

    val floorLeft = stageLeft + stageW * floorLeftFrac
    val floorW = stageW * (floorRightFrac - floorLeftFrac)
    val floorTop = stageTop + stageH * floorTopFrac
    val floorH = stageH * (floorBottomFrac - floorTopFrac)

    return DioramaViewport(
        stageLeft = stageLeft,
        stageTop = stageTop,
        stageW = stageW,
        stageH = stageH,
        floorLeft = floorLeft,
        floorTop = floorTop,
        floorW = floorW,
        floorH = floorH,
        gridWidth = snap.gridWidth,
        minWalkableRow = minRow,
        walkableRows = walkRows,
        zone = snap.zone,
    )
}

/**
 * Interactive 60 FPS Compose Canvas rendering the 2.5D anime diorama Homestead
 * (House Interior + Exterior Cottage Yard) in both Portrait & Landscape.
 */
@Composable
fun HomesteadCanvas(
    snapshot: HomesteadSnapshot,
    characterId: Int,
    hour: Int,
    isSleeping: Boolean = false,
    editMode: Boolean,
    selectedPlacedId: Int?,
    placingKind: FurnitureKind?,
    onFindFurnitureAt: (Int, Int) -> PlacedFurniture?,
    onCheckValidMove: (PlacedFurniture, Int, Int) -> Triple<Int, Int, Boolean>,
    onCommitDragMove: (Int, Int, Int) -> Unit,
    onTileTap: (Int, Int) -> Unit,
    onJoystickInput: (Float, Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activeHeroineId = LocalActiveHeroineId.current
    val bitmaps = remember { mutableStateMapOf<String, Bitmap>() }
    val characterSlug = characterIds.getOrElse(characterId) { characterIds.first() }

    val heroIdleFrames = remember(characterSlug, activeHeroineId) {
        val custom = activeHeroineId?.let { resolveDownloadedHeroineFrames(context, it, emotionIds[Emotion.Idle]) }
        if (!custom.isNullOrEmpty()) {
            custom
        } else {
            val available = runCatching { context.assets.list("")?.toSet().orEmpty() }.getOrDefault(emptySet())
            val base = "sprite_${characterSlug}_${emotionIds[Emotion.Idle]}"
            resolveSpriteFrames(base, available).ifEmpty { listOf("$base.png") }
        }
    }
    val heroWalkFrames = remember(characterSlug, activeHeroineId) {
        if (activeHeroineId != null) {
            resolveDownloadedHeroineWalkFrames(context, activeHeroineId)
        } else {
            val available = runCatching { context.assets.list("")?.toSet().orEmpty() }.getOrDefault(emptySet())
            listOf(
                "sprite_${characterSlug}_walk_01.png",
                "sprite_${characterSlug}_walk_02.png",
            ).filter { it in available }
        }
    }

    val bedSleepAsset = remember(characterSlug, activeHeroineId) {
        activeHeroineId?.let { resolveDownloadedHeroineBedSleepFrame(context, it) }
            ?: HomesteadCatalog.bedSleepAssetFor(characterSlug)
    }

    val assetNames = remember(characterSlug, activeHeroineId, snapshot.zone, snapshot.wallStyle, snapshot.floorStyle) {
        buildList {
            addAll(heroIdleFrames)
            addAll(heroWalkFrames)
            add(bedSleepAsset)
            addAll(HomesteadCatalog.allAssetFiles())
        }.distinct()
    }

    LaunchedEffect(assetNames) {
        for (name in assetNames) {
            if (bitmaps.containsKey(name)) continue
            val decoded = withContext(Dispatchers.IO) { loadAssetBitmap(context.applicationContext, name) }
            if (decoded != null) bitmaps[name] = decoded
        }
    }

    var stickOrigin by remember { mutableStateOf<Offset?>(null) }
    var stickKnob by remember { mutableStateOf<Offset?>(null) }
    var dragPreview by remember { mutableStateOf<DragPreview?>(null) }

    val currentSnapshot by rememberUpdatedState(snapshot)
    val currentEditMode by rememberUpdatedState(editMode)
    val currentPlacingKind by rememberUpdatedState(placingKind)
    val currentFindAt by rememberUpdatedState(onFindFurnitureAt)
    val currentCheckMove by rememberUpdatedState(onCheckValidMove)
    val currentCommitDrag by rememberUpdatedState(onCommitDragMove)
    val currentOnTap by rememberUpdatedState(onTileTap)
    val currentOnJoy by rememberUpdatedState(onJoystickInput)

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val origin = down.position
                    val startVp = computeDioramaViewport(
                        canvasW = size.width.toFloat(),
                        canvasH = size.height.toFloat(),
                        snap = currentSnapshot,
                        editMode = currentEditMode,
                    )
                    val (startTx, startTy) = startVp.screenToTile(origin.x, origin.y)

                    val grabbedItem = if (
                        currentEditMode &&
                        currentPlacingKind == null &&
                        currentSnapshot.zone == HomesteadZone.HouseInterior
                    ) {
                        currentFindAt(startTx, startTy)
                    } else {
                        null
                    }
                    val grabOffsetX = if (grabbedItem != null) startTx - grabbedItem.tileX else 0
                    val grabOffsetY = if (grabbedItem != null) startTy - grabbedItem.tileY else 0

                    var draggingJoy = false
                    var draggingFurniture = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                            ?: event.changes.firstOrNull()
                        if (change == null || !change.pressed) {
                            if (draggingFurniture && grabbedItem != null) {
                                val preview = dragPreview
                                dragPreview = null
                                if (preview != null) {
                                    currentCommitDrag(preview.instanceId, preview.tileX, preview.tileY)
                                }
                            } else if (!draggingJoy) {
                                currentOnTap(startTx, startTy)
                            }
                            break
                        }

                        val delta = change.position - origin
                        val dist = hypot(delta.x, delta.y)

                        if (currentEditMode && grabbedItem != null) {
                            if (dist > TAP_SLOP_PX) draggingFurniture = true
                            if (draggingFurniture) {
                                val curVp = computeDioramaViewport(
                                    canvasW = size.width.toFloat(),
                                    canvasH = size.height.toFloat(),
                                    snap = currentSnapshot,
                                    editMode = true,
                                )
                                val (curTx, curTy) = curVp.screenToTile(change.position.x, change.position.y)
                                val (clampedX, clampedY, isValid) = currentCheckMove(
                                    grabbedItem,
                                    curTx - grabOffsetX,
                                    curTy - grabOffsetY,
                                )
                                dragPreview = DragPreview(
                                    instanceId = grabbedItem.instanceId,
                                    kind = grabbedItem.kind,
                                    tileX = clampedX,
                                    tileY = clampedY,
                                    valid = isValid,
                                )
                                change.consume()
                            }
                        } else if (!currentEditMode && dist > TAP_SLOP_PX) {
                            draggingJoy = true
                            stickOrigin = origin
                            val clamped = dist.coerceAtMost(JOYSTICK_MAX_RADIUS_PX)
                            val nx = (delta.x / dist) * (clamped / JOYSTICK_MAX_RADIUS_PX)
                            val ny = (delta.y / dist) * (clamped / JOYSTICK_MAX_RADIUS_PX)
                            stickKnob = Offset(
                                origin.x + (delta.x / dist) * clamped,
                                origin.y + (delta.y / dist) * clamped,
                            )
                            currentOnJoy(nx, ny)
                            change.consume()
                        }
                    }

                    if (draggingJoy) {
                        stickOrigin = null
                        stickKnob = null
                        currentOnJoy(0f, 0f)
                    }
                    dragPreview = null
                }
            },
    ) {
        val vp = computeDioramaViewport(size.width, size.height, snapshot, editMode)

        // Cozy atmospheric backdrop fill outside diorama frame in portrait
        drawRect(
            brush = Brush.verticalGradient(
                colors = if (snapshot.zone == HomesteadZone.HouseInterior) {
                    listOf(Color(0xFF171329L), Color(0xFF221B3BL))
                } else {
                    listOf(Color(0xFF1D3557L), Color(0xFF2E5939L))
                },
            ),
        )

        if (snapshot.zone == HomesteadZone.HouseInterior) {
            drawDioramaHouse(
                vp = vp,
                snapshot = snapshot,
                hour = hour,
                isSleeping = isSleeping,
                bedSleepAsset = bedSleepAsset,
                editMode = editMode,
                selectedPlacedId = selectedPlacedId,
                placingKind = placingKind,
                dragPreview = dragPreview,
                bitmaps = bitmaps,
                heroIdleFrames = heroIdleFrames,
                heroWalkFrames = heroWalkFrames,
            )
        } else {
            drawDioramaYard(
                vp = vp,
                snapshot = snapshot,
                hour = hour,
                bitmaps = bitmaps,
                heroIdleFrames = heroIdleFrames,
                heroWalkFrames = heroWalkFrames,
            )
        }

        // Tap-to-walk destination ring on the floor
        val tx = snapshot.targetTileX
        val ty = snapshot.targetTileY
        if (!editMode && tx != null && ty != null) {
            val cx = vp.tileXToScreen(tx + 0.5f)
            val cy = vp.tileYToScreen(ty + 0.5f)
            val rx = vp.tileStepX * 0.36f
            val ry = vp.tileStepY * 0.24f
            drawOval(
                color = Color(Palette.Primary).copy(alpha = 0.25f),
                topLeft = Offset(cx - rx, cy - ry),
                size = Size(rx * 2f, ry * 2f),
            )
            drawOval(
                color = Color(Palette.Primary).copy(alpha = 0.85f),
                topLeft = Offset(cx - rx, cy - ry),
                size = Size(rx * 2f, ry * 2f),
                style = Stroke(width = 2.5f),
            )
        }

        // Floating virtual joystick indicator
        val origin = stickOrigin
        val knob = stickKnob
        if (origin != null && knob != null && !editMode) {
            drawCircle(Color(Palette.Primary).copy(alpha = 0.14f), JOYSTICK_MAX_RADIUS_PX, origin)
            drawCircle(Color(Palette.Primary).copy(alpha = 0.45f), JOYSTICK_MAX_RADIUS_PX, origin, style = Stroke(3f))
            drawCircle(Color(Palette.Primary).copy(alpha = 0.72f), 28f, knob)
        }
    }
}

private fun DrawScope.drawDioramaHouse(
    vp: DioramaViewport,
    snapshot: HomesteadSnapshot,
    hour: Int,
    isSleeping: Boolean,
    bedSleepAsset: String,
    editMode: Boolean,
    selectedPlacedId: Int?,
    placingKind: FurnitureKind?,
    dragPreview: DragPreview?,
    bitmaps: Map<String, Bitmap>,
    heroIdleFrames: List<String>,
    heroWalkFrames: List<String>,
) {
    // 1. Full 16:9 2.5D anime diorama room backdrop (arched wooden door on left wall, window center, flat wooden floor)
    val roomImg = bitmaps[HomesteadCatalog.dioramaRoomAsset(snapshot.wallStyle)]?.asImageBitmap()
    if (roomImg != null) {
        drawImage(
            image = roomImg,
            dstOffset = IntOffset(vp.stageLeft.roundToInt(), vp.stageTop.roundToInt()),
            dstSize = IntSize(vp.stageW.roundToInt(), vp.stageH.roundToInt()),
        )
    } else {
        drawRect(Color(snapshot.wallStyle.wallColor), Offset(vp.stageLeft, vp.stageTop), Size(vp.stageW, vp.stageH * 0.45f))
        drawRect(Color(snapshot.floorStyle.fallbackColor), Offset(vp.floorLeft, vp.floorTop), Size(vp.floorW, vp.floorH))
    }

    // Optional subtle floor tint for non-default floor styles
    val floorTint = when (snapshot.floorStyle) {
        FloorStyle.WarmWood -> Color.Transparent
        FloorStyle.DarkParquet -> Color(0xFF2B1B14L).copy(alpha = 0.28f)
        FloorStyle.CozyCarpet -> Color(0xFF47366AL).copy(alpha = 0.24f)
        FloorStyle.StoneTiles -> Color(0xFF4C5366L).copy(alpha = 0.24f)
    }
    if (floorTint.alpha > 0f) {
        drawRect(floorTint, Offset(vp.floorLeft, vp.floorTop), Size(vp.floorW, vp.floorH))
    }

    // Subtle warm golden glow right at the left-wall arched wooden door threshold (no fake rectangle/ellipse at bottom!)
    val doorScreenX = vp.tileXToScreen(HomesteadCatalog.HOUSE_DOOR_X + 0.35f)
    val doorScreenY = vp.tileYToScreen(HomesteadCatalog.HOUSE_DOOR_Y + 0.35f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(Palette.Accent).copy(alpha = 0.32f), Color.Transparent),
            center = Offset(doorScreenX, doorScreenY),
            radius = vp.unitPx * 1.15f,
        ),
        radius = vp.unitPx * 1.15f,
        center = Offset(doorScreenX, doorScreenY),
    )

    // 2. Edit-mode floor grid overlay (strictly aligned with the painted wooden floor)
    if (editMode) {
        val gridColor = Color.White.copy(alpha = 0.22f)
        for (tx in 0..vp.gridWidth) {
            val px = vp.tileXToScreen(tx.toFloat())
            drawLine(gridColor, Offset(px, vp.floorTop), Offset(px, vp.floorTop + vp.floorH), strokeWidth = 1f)
        }
        for (ty in vp.minWalkableRow..snapshot.gridHeight) {
            val py = vp.tileYToScreen(ty.toFloat())
            drawLine(gridColor, Offset(vp.floorLeft, py), Offset(vp.floorLeft + vp.floorW, py), strokeWidth = 1f)
        }
        // Highlight protected doorway tiles near the left door
        drawRect(
            color = Color(Palette.Warning).copy(alpha = 0.24f),
            topLeft = Offset(vp.tileXToScreen(HomesteadCatalog.HOUSE_DOOR_X.toFloat()), vp.tileYToScreen(HomesteadCatalog.HOUSE_DOOR_Y.toFloat())),
            size = Size(vp.tileStepX * 2f, vp.tileStepY),
        )
        if (placingKind != null) {
            drawRect(
                color = Color(Palette.Secondary).copy(alpha = 0.08f),
                topLeft = Offset(vp.floorLeft, vp.floorTop),
                size = Size(vp.floorW, vp.floorH),
            )
        }
    }

    // 3. Walkable floor decor layer (rugs)
    val rugs = snapshot.placedFurniture.filter { it.kind.walkable && it.instanceId != dragPreview?.instanceId }
    for (rug in rugs) {
        drawDioramaFurniture(
            vp = vp,
            item = rug,
            bmp = bitmaps[rug.kind.assetFile],
            selected = editMode && rug.instanceId == selectedPlacedId,
        )
    }

    // 4. Depth-sorted solid furniture + heroine
    val sleepingBed = if (isSleeping && !editMode) {
        snapshot.placedFurniture.firstOrNull { it.kind == FurnitureKind.Bed }
    } else {
        null
    }
    val solids = snapshot.placedFurniture.filter { !it.kind.walkable && it.instanceId != dragPreview?.instanceId }
    val heroSortY = snapshot.playerY
    val behindHero = solids.filter { (it.tileY + it.kind.heightTiles) <= heroSortY }.sortedBy { it.tileY + it.kind.heightTiles }
    val inFrontOfHero = solids.filter { (it.tileY + it.kind.heightTiles) > heroSortY }.sortedBy { it.tileY + it.kind.heightTiles }

    for (item in behindHero) {
        val useSleep = sleepingBed != null && item.instanceId == sleepingBed.instanceId
        val sprite = if (useSleep) bitmaps[bedSleepAsset] ?: bitmaps[item.kind.assetFile] else bitmaps[item.kind.assetFile]
        drawDioramaFurniture(vp, item, sprite, selected = editMode && item.instanceId == selectedPlacedId)
    }
    if (sleepingBed == null) {
        drawDioramaHeroine(vp, snapshot, bitmaps, heroIdleFrames, heroWalkFrames)
    }
    for (item in inFrontOfHero) {
        val useSleep = sleepingBed != null && item.instanceId == sleepingBed.instanceId
        val sprite = if (useSleep) bitmaps[bedSleepAsset] ?: bitmaps[item.kind.assetFile] else bitmaps[item.kind.assetFile]
        drawDioramaFurniture(vp, item, sprite, selected = editMode && item.instanceId == selectedPlacedId)
    }

    // 5. Live drag-and-drop ghost preview
    if (editMode && dragPreview != null) {
        val ghostLeft = vp.tileXToScreen(dragPreview.tileX.toFloat())
        val ghostTop = vp.tileYToScreen(dragPreview.tileY.toFloat())
        val ghostW = dragPreview.kind.widthTiles * vp.tileStepX
        val ghostH = dragPreview.kind.heightTiles * vp.tileStepY
        val tint = if (dragPreview.valid) Color(Palette.Secondary) else Color(Palette.Danger)
        drawRoundRect(tint.copy(alpha = 0.28f), Offset(ghostLeft, ghostTop), Size(ghostW, ghostH), CornerRadius(8f))
        drawRoundRect(tint, Offset(ghostLeft, ghostTop), Size(ghostW, ghostH), CornerRadius(8f), style = Stroke(3f))
        drawDioramaFurniture(
            vp = vp,
            item = PlacedFurniture(dragPreview.instanceId, dragPreview.kind, dragPreview.tileX, dragPreview.tileY),
            bmp = bitmaps[dragPreview.kind.assetFile],
            selected = false,
            alpha = if (dragPreview.valid) 0.90f else 0.55f,
        )
    }

    // 6. Soft evening/night interior lighting tint
    val timeTint = when (hour) {
        in 17..20 -> Color(0xFFE08AA8L).copy(alpha = 0.11f)
        in 21..23, in 0..5 -> Color(0xFF141B3CL).copy(alpha = 0.28f)
        else -> Color.Transparent
    }
    if (timeTint.alpha > 0f) {
        drawRect(timeTint, Offset(vp.stageLeft, vp.stageTop), Size(vp.stageW, vp.stageH))
    }
}

private fun DrawScope.drawDioramaYard(
    vp: DioramaViewport,
    snapshot: HomesteadSnapshot,
    hour: Int,
    bitmaps: Map<String, Bitmap>,
    heroIdleFrames: List<String>,
    heroWalkFrames: List<String>,
) {
    // 1. Full 16:9 2.5D cottage & garden yard diorama backdrop
    val yardImg = bitmaps[HomesteadCatalog.DIORAMA_YARD_ASSET]?.asImageBitmap()
    if (yardImg != null) {
        drawImage(
            image = yardImg,
            dstOffset = IntOffset(vp.stageLeft.roundToInt(), vp.stageTop.roundToInt()),
            dstSize = IntSize(vp.stageW.roundToInt(), vp.stageH.roundToInt()),
        )
    } else {
        drawRect(Color(0xFF70B8FFL), Offset(vp.stageLeft, vp.stageTop), Size(vp.stageW, vp.stageH * 0.47f))
        drawRect(Color(0xFF56A340L), Offset(vp.floorLeft, vp.floorTop), Size(vp.floorW, vp.floorH))
    }

    // Subtle warm lantern glow right at the cottage wooden door steps on the left
    val doorX = vp.tileXToScreen(HomesteadCatalog.YARD_DOOR_X + 0.2f)
    val doorY = vp.tileYToScreen(HomesteadCatalog.YARD_DOOR_Y + 0.1f)
    val glowAlpha = if (hour >= 17 || hour <= 6) 0.36f else 0.18f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFFFD478L).copy(alpha = glowAlpha), Color.Transparent),
            center = Offset(doorX, doorY),
            radius = vp.unitPx * 1.4f,
        ),
        radius = vp.unitPx * 1.4f,
        center = Offset(doorX, doorY),
    )

    // 2. Interactive mailbox prop (depth-sorted with heroine on the green meadow)
    val mailbox = snapshot.yardProps.firstOrNull { it.action == FurnitureAction.Mailbox }
    val heroSortY = snapshot.playerY
    if (mailbox != null && (mailbox.tileY + mailbox.heightTiles) <= heroSortY) {
        drawDioramaYardProp(vp, mailbox, bitmaps[mailbox.assetFile])
    }
    drawDioramaHeroine(vp, snapshot, bitmaps, heroIdleFrames, heroWalkFrames)
    if (mailbox != null && (mailbox.tileY + mailbox.heightTiles) > heroSortY) {
        drawDioramaYardProp(vp, mailbox, bitmaps[mailbox.assetFile])
    }

    // 3. Time-of-day outdoor atmosphere
    val tint = when (hour) {
        in 6..9 -> Color(0xFFFFD89EL).copy(alpha = 0.08f)
        in 17..20 -> Color(0xFFE08AA8L).copy(alpha = 0.15f)
        in 21..23, in 0..5 -> Color(0xFF141B3CL).copy(alpha = 0.34f)
        else -> Color.Transparent
    }
    if (tint.alpha > 0f) {
        drawRect(tint, Offset(vp.stageLeft, vp.stageTop), Size(vp.stageW, vp.stageH))
    }
}

private fun DrawScope.drawDioramaFurniture(
    vp: DioramaViewport,
    item: PlacedFurniture,
    bmp: Bitmap?,
    selected: Boolean,
    alpha: Float = 1f,
) {
    val left = vp.tileXToScreen(item.tileX.toFloat())
    val top = vp.tileYToScreen(item.tileY.toFloat())
    val boxW = item.kind.widthTiles * vp.tileStepX
    val boxH = item.kind.heightTiles * vp.tileStepY
    val cx = left + boxW * 0.5f
    val baseY = top + boxH
    val depthScale = vp.depthScaleAt(item.tileY + item.kind.heightTiles * 0.5f)

    if (item.kind.walkable) {
        // Rugs lie flat on the floor footprint
        if (bmp != null) {
            drawImage(
                image = bmp.asImageBitmap(),
                dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                dstSize = IntSize(boxW.roundToInt().coerceAtLeast(24), boxH.roundToInt().coerceAtLeast(20)),
                alpha = alpha,
            )
        }
    } else {
        // Soft grounded contact shadow right under furniture base
        drawOval(
            color = Color.Black.copy(alpha = 0.28f * alpha),
            topLeft = Offset(cx - boxW * 0.44f, baseY - vp.tileStepY * 0.16f),
            size = Size(boxW * 0.88f, vp.tileStepY * 0.30f),
        )
        if (bmp != null && bmp.height > 0) {
            val baseHeight = (vp.unitPx * item.kind.widthTiles.coerceAtLeast(1) * 0.85f * item.kind.visualScale * depthScale)
                .coerceIn(vp.unitPx * 1.15f, vp.stageH * 0.42f)
            val aspect = bmp.width.toFloat() / bmp.height.toFloat()
            val targetH = baseHeight.roundToInt().coerceAtLeast(28)
            val targetW = (targetH * aspect).roundToInt().coerceAtLeast(28)
            drawImage(
                image = bmp.asImageBitmap(),
                dstOffset = IntOffset((cx - targetW * 0.5f).roundToInt(), (baseY - targetH + vp.tileStepY * 0.08f).roundToInt()),
                dstSize = IntSize(targetW, targetH),
                alpha = alpha,
            )
        } else {
            drawRoundRect(
                color = Color(Palette.SurfaceVariant).copy(alpha = alpha),
                topLeft = Offset(left + 4f, top + 4f),
                size = Size(boxW - 8f, boxH - 8f),
                cornerRadius = CornerRadius(8f),
            )
        }
    }

    if (selected) {
        drawRoundRect(Color(Palette.Primary).copy(alpha = 0.22f), Offset(left, top), Size(boxW, boxH), CornerRadius(6f))
        drawRoundRect(Color(Palette.Primary), Offset(left, top), Size(boxW, boxH), CornerRadius(6f), style = Stroke(3f))
    }
}

private fun DrawScope.drawDioramaYardProp(
    vp: DioramaViewport,
    prop: YardProp,
    bmp: Bitmap?,
) {
    val cx = vp.tileXToScreen(prop.tileX + prop.widthTiles * 0.5f)
    val baseY = vp.tileYToScreen((prop.tileY + prop.heightTiles).toFloat())
    val depthScale = vp.depthScaleAt(prop.tileY + prop.heightTiles * 0.5f)
    val targetH = (vp.unitPx * 1.45f * depthScale).roundToInt().coerceAtLeast(32)
    drawOval(
        color = Color.Black.copy(alpha = 0.30f),
        topLeft = Offset(cx - targetH * 0.32f, baseY - targetH * 0.10f),
        size = Size(targetH * 0.64f, targetH * 0.20f),
    )
    if (bmp != null && bmp.height > 0) {
        val aspect = bmp.width.toFloat() / bmp.height.toFloat()
        val targetW = (targetH * aspect).roundToInt().coerceAtLeast(24)
        drawImage(
            image = bmp.asImageBitmap(),
            dstOffset = IntOffset((cx - targetW * 0.5f).roundToInt(), (baseY - targetH + 4).roundToInt()),
            dstSize = IntSize(targetW, targetH),
        )
    }
}

private fun DrawScope.drawDioramaHeroine(
    vp: DioramaViewport,
    snapshot: HomesteadSnapshot,
    bitmaps: Map<String, Bitmap>,
    heroIdleFrames: List<String>,
    heroWalkFrames: List<String>,
) {
    val footX = vp.tileXToScreen(snapshot.playerX)
    val footY = vp.tileYToScreen(snapshot.playerY)
    val depthScale = vp.depthScaleAt(snapshot.playerY)
    val drawH = (vp.stageH * 0.28f * depthScale).roundToInt().coerceIn(56, 260)
    val stepBob = if (snapshot.isMoving) abs(sin(snapshot.walkCycleSec * 10f)) * drawH * 0.035f else 0f

    // Grounded contact shadow directly at heroine's feet
    drawOval(
        color = Color.Black.copy(alpha = 0.36f),
        topLeft = Offset(footX - drawH * 0.26f, footY - drawH * 0.07f),
        size = Size(drawH * 0.52f, drawH * 0.15f),
    )

    val asset = if (snapshot.isMoving && heroWalkFrames.isNotEmpty()) {
        val idx = ((snapshot.walkCycleSec * 4.8f).toInt().coerceAtLeast(0)) % heroWalkFrames.size
        heroWalkFrames[idx]
    } else {
        val idx = if (heroIdleFrames.size > 1) {
            ((snapshot.walkCycleSec * 2.0f).toInt().coerceAtLeast(0)) % heroIdleFrames.size
        } else {
            0
        }
        heroIdleFrames.getOrElse(idx) { heroIdleFrames.firstOrNull().orEmpty() }
    }
    val bmp = bitmaps[asset] ?: heroIdleFrames.firstOrNull()?.let { bitmaps[it] }
    if (bmp != null && bmp.height > 0) {
        val aspect = bmp.width.toFloat() / bmp.height.toFloat()
        val drawW = (drawH * aspect).roundToInt().coerceAtLeast(28)
        // Sprite anchored cleanly by feet at (footX, footY)
        scale(scaleX = if (snapshot.facingLeft) -1f else 1f, scaleY = 1f, pivot = Offset(footX, footY - drawH * 0.5f)) {
            drawImage(
                image = bmp.asImageBitmap(),
                dstOffset = IntOffset((footX - drawW * 0.5f).roundToInt(), (footY - drawH - stepBob).roundToInt()),
                dstSize = IntSize(drawW, drawH),
            )
        }
    } else {
        drawCircle(Color(Palette.Primary), radius = drawH * 0.22f, center = Offset(footX, footY - drawH * 0.45f))
    }
}
