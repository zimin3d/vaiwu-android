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

/** Live drag-and-drop preview state while dragging a furniture item in Edit Mode. */
data class DragPreview(
    val instanceId: Int,
    val kind: FurnitureKind,
    val tileX: Int,
    val tileY: Int,
    val valid: Boolean,
)

/**
 * Interactive 60 FPS Compose Canvas rendering the Homestead house interior and
 * exterior yard, with Stardew-style hybrid controls:
 * - Normal mode: tap-to-walk / tap-to-interact + hold-and-drag virtual joystick.
 * - Edit mode: direct drag-and-drop on any furniture (with live green/red grid snap
 *   preview) OR tap to select / tap tile to move or place!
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

    val assetNames = remember(characterSlug, activeHeroineId, snapshot.zone, snapshot.floorStyle) {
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
                    val startLayout = computeCameraLayout(
                        widthPx = size.width.toFloat(),
                        heightPx = size.height.toFloat(),
                        snap = currentSnapshot,
                        editMode = currentEditMode,
                    )
                    val startTx = floor((origin.x - startLayout.originX) / startLayout.tilePx).toInt()
                    val startTy = floor((origin.y - startLayout.originY) / startLayout.tilePx).toInt()

                    // Only grab existing furniture for drag-and-drop when NOT actively placing a new item from inventory.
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
                            if (dist > TAP_SLOP_PX) {
                                draggingFurniture = true
                            }
                            if (draggingFurniture) {
                                val curLayout = computeCameraLayout(
                                    widthPx = size.width.toFloat(),
                                    heightPx = size.height.toFloat(),
                                    snap = currentSnapshot,
                                    editMode = currentEditMode,
                                )
                                val curTx = floor((change.position.x - curLayout.originX) / curLayout.tilePx).toInt() - grabOffsetX
                                val curTy = floor((change.position.y - curLayout.originY) / curLayout.tilePx).toInt() - grabOffsetY
                                val (clampedX, clampedY, valid) = currentCheckMove(grabbedItem, curTx, curTy)
                                dragPreview = DragPreview(
                                    instanceId = grabbedItem.instanceId,
                                    kind = grabbedItem.kind,
                                    tileX = clampedX,
                                    tileY = clampedY,
                                    valid = valid,
                                )
                                change.consume()
                            }
                        } else if (!currentEditMode && dist > TAP_SLOP_PX) {
                            draggingJoy = true
                            stickOrigin = origin
                            val clamped = dist.coerceAtMost(JOYSTICK_MAX_RADIUS_PX)
                            val nx = delta.x / dist
                            val ny = delta.y / dist
                            val mag = (clamped / JOYSTICK_MAX_RADIUS_PX).coerceIn(0f, 1f)
                            stickKnob = Offset(origin.x + nx * clamped, origin.y + ny * clamped)
                            currentOnJoy(nx * mag, ny * mag)
                            change.consume()
                        } else if (draggingJoy) {
                            stickKnob = change.position
                            currentOnJoy(0f, 0f)
                            change.consume()
                        }
                    }

                    stickOrigin = null
                    stickKnob = null
                    dragPreview = null
                    currentOnJoy(0f, 0f)
                }
            },
    ) {
        val layout = computeCameraLayout(size.width, size.height, snapshot, editMode)
        val tilePx = layout.tilePx

        // Cohesive dark Vaiwu canvas backdrop
        drawRect(color = Color(if (snapshot.zone == HomesteadZone.HouseInterior) Palette.Background else 0xFF13221CL))

        if (snapshot.zone == HomesteadZone.HouseInterior) {
            drawHouseInterior(
                layout = layout,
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
            drawYardExterior(
                layout = layout,
                snapshot = snapshot,
                hour = hour,
                bitmaps = bitmaps,
                heroIdleFrames = heroIdleFrames,
                heroWalkFrames = heroWalkFrames,
            )
        }

        // Tap-to-walk destination ring
        val tx = snapshot.targetTileX
        val ty = snapshot.targetTileY
        if (!editMode && tx != null && ty != null) {
            val cx = layout.originX + (tx + 0.5f) * tilePx
            val cy = layout.originY + (ty + 0.5f) * tilePx
            drawCircle(
                color = Color(Palette.Primary).copy(alpha = 0.24f),
                radius = tilePx * 0.34f,
                center = Offset(cx, cy),
            )
            drawCircle(
                color = Color(Palette.Primary).copy(alpha = 0.85f),
                radius = tilePx * 0.34f,
                center = Offset(cx, cy),
                style = Stroke(width = 2.5f),
            )
        }

        // Floating joystick indicator
        val origin = stickOrigin
        val knob = stickKnob
        if (origin != null && knob != null && !editMode) {
            drawCircle(
                color = Color(Palette.Primary).copy(alpha = 0.14f),
                radius = JOYSTICK_MAX_RADIUS_PX,
                center = origin,
            )
            drawCircle(
                color = Color(Palette.Primary).copy(alpha = 0.45f),
                radius = JOYSTICK_MAX_RADIUS_PX,
                center = origin,
                style = Stroke(width = 3f),
            )
            drawCircle(
                color = Color(Palette.Primary).copy(alpha = 0.72f),
                radius = 30f,
                center = knob,
            )
        }
    }
}

private data class CameraLayout(
    val tilePx: Float,
    val originX: Float,
    val originY: Float,
)

private fun computeCameraLayout(
    widthPx: Float,
    heightPx: Float,
    snap: HomesteadSnapshot,
    editMode: Boolean,
): CameraLayout {
    val shortSide = minOf(widthPx, heightPx).coerceAtLeast(320f)
    val tilePx = if (snap.zone == HomesteadZone.HouseInterior) {
        (widthPx / (snap.gridWidth + 0.6f)).coerceIn(36f, 88f)
    } else {
        (shortSide / 8.5f).coerceIn(42f, 84f)
    }
    val mapW = snap.gridWidth * tilePx
    val mapH = snap.gridHeight * tilePx

    val originX = if (mapW <= widthPx) {
        (widthPx - mapW) * 0.5f
    } else {
        val desired = widthPx * 0.5f - snap.playerX * tilePx
        desired.coerceIn(widthPx - mapW - 16f, 16f)
    }
    val verticalBias = if (editMode && snap.zone == HomesteadZone.HouseInterior) 0.34f else 0.44f
    val originY = if (mapH <= heightPx) {
        (heightPx - mapH) * verticalBias
    } else {
        val desired = heightPx * 0.5f - snap.playerY * tilePx
        desired.coerceIn(heightPx - mapH - 24f, 24f)
    }
    return CameraLayout(tilePx = tilePx, originX = originX, originY = originY)
}

private fun DrawScope.drawHouseInterior(
    layout: CameraLayout,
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
    val tilePx = layout.tilePx
    val ox = layout.originX
    val oy = layout.originY
    val mapW = snapshot.gridWidth * tilePx
    val mapH = snapshot.gridHeight * tilePx
    val wallH = snapshot.wallRows * tilePx

    // Outer cozy room drop shadow
    drawRoundRect(
        color = Color.Black.copy(alpha = 0.42f),
        topLeft = Offset(ox - 6f, oy - 4f),
        size = Size(mapW + 12f, mapH + 14f),
        cornerRadius = CornerRadius(14f),
    )

    // 1. Back wall textured with painted wall tile (falls back to gradient while decoding)
    val wallImg = bitmaps[snapshot.wallStyle.assetFile]?.asImageBitmap()
    if (wallImg != null) {
        val wallColW = (tilePx * 2f).roundToInt() + 1
        val wallColH = wallH.roundToInt() + 1
        var wx = 0
        while (wx < snapshot.gridWidth) {
            val px = ox + wx * tilePx
            val drawW = minOf(wallColW, (ox + mapW - px).roundToInt().coerceAtLeast(1))
            drawImage(
                image = wallImg,
                dstOffset = IntOffset(px.roundToInt(), oy.roundToInt()),
                dstSize = IntSize(drawW, wallColH),
            )
            wx += 2
        }
    } else {
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(snapshot.wallStyle.wallColor),
                    Color(snapshot.wallStyle.wainscotColor),
                ),
                startY = oy,
                endY = oy + wallH,
            ),
            topLeft = Offset(ox, oy),
            size = Size(mapW, wallH),
        )
        drawRect(
            color = Color(snapshot.wallStyle.trimColor),
            topLeft = Offset(ox, oy + wallH * 0.60f),
            size = Size(mapW, 3.5f),
        )
        drawRect(
            color = Color(snapshot.wallStyle.trimColor),
            topLeft = Offset(ox, oy + wallH - 5f),
            size = Size(mapW, 5f),
        )
    }

    // Cozy painted cottage window with live time-of-day sky behind transparent panes
    val skyColor = when (hour) {
        in 6..10 -> Color(0xFFFFC58FL)
        in 11..16 -> Color(0xFF9AD8FFL)
        in 17..20 -> Color(0xFFE08AA8L)
        else -> Color(0xFF1F2B58L)
    }
    val winSize = (wallH * 0.86f).roundToInt().coerceAtLeast(32)
    val winX = ox + (mapW - winSize) * 0.5f
    val winY = oy + wallH * 0.08f
    val windowImg = bitmaps[HomesteadCatalog.HOUSE_WINDOW_ASSET]?.asImageBitmap()
    if (windowImg != null) {
        drawRoundRect(
            color = skyColor,
            topLeft = Offset(winX + winSize * 0.14f, winY + winSize * 0.14f),
            size = Size(winSize * 0.72f, winSize * 0.72f),
            cornerRadius = CornerRadius(6f),
        )
        drawImage(
            image = windowImg,
            dstOffset = IntOffset(winX.roundToInt(), winY.roundToInt()),
            dstSize = IntSize(winSize, winSize),
        )
    } else {
        val winW = tilePx * 2.1f
        val winH = wallH * 0.62f
        val fx = ox + (mapW - winW) * 0.5f
        val fy = oy + wallH * 0.14f
        drawRoundRect(Color(0xFF5A3F32L), Offset(fx - 5f, fy - 5f), Size(winW + 10f, winH + 10f), CornerRadius(8f))
        drawRoundRect(skyColor, Offset(fx, fy), Size(winW, winH), CornerRadius(4f))
    }

    // 2. Floor tiles
    val floorImg = bitmaps[snapshot.floorStyle.assetFile]?.asImageBitmap()
    val tileIntSize = IntSize(tilePx.roundToInt() + 1, tilePx.roundToInt() + 1)
    for (ty in snapshot.wallRows until snapshot.gridHeight) {
        val py = oy + ty * tilePx
        for (tx in 0 until snapshot.gridWidth) {
            val px = ox + tx * tilePx
            if (floorImg != null) {
                drawImage(
                    image = floorImg,
                    dstOffset = IntOffset(px.roundToInt(), py.roundToInt()),
                    dstSize = tileIntSize,
                )
            } else {
                val shade = if (((tx + ty) and 1) == 0) 1f else 0.92f
                drawRect(
                    color = Color(snapshot.floorStyle.fallbackColor).copy(alpha = shade),
                    topLeft = Offset(px, py),
                    size = Size(tilePx + 1f, tilePx + 1f),
                )
            }
        }
    }

    // Soft window sunlight/moonlight beam onto floor
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(skyColor.copy(alpha = 0.14f), Color.Transparent),
            startY = oy + wallH,
            endY = oy + wallH + tilePx * 2.2f,
        ),
        topLeft = Offset(winX - tilePx * 0.10f, oy + wallH),
        size = Size(winSize + tilePx * 0.20f, tilePx * 2.2f),
    )

    // Subtle wall-to-floor ambient shadow
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.Black.copy(alpha = 0.24f), Color.Transparent),
            startY = oy + wallH,
            endY = oy + wallH + tilePx * 0.35f,
        ),
        topLeft = Offset(ox, oy + wallH),
        size = Size(mapW, tilePx * 0.35f),
    )

    // Room outer wooden frame
    drawRoundRect(
        color = Color(snapshot.wallStyle.trimColor),
        topLeft = Offset(ox, oy),
        size = Size(mapW, mapH),
        cornerRadius = CornerRadius(8f),
        style = Stroke(width = 4f),
    )

    // 3. Painted wooden doorway threshold & welcome mat at bottom center
    val doorX = ox + snapshot.doorTileX * tilePx
    val doorY = oy + snapshot.doorTileY * tilePx
    val doorImg = bitmaps[HomesteadCatalog.HOUSE_DOOR_ASSET]?.asImageBitmap()
    if (doorImg != null) {
        val doorSize = (tilePx * 1.85f).roundToInt()
        drawImage(
            image = doorImg,
            dstOffset = IntOffset((doorX + tilePx - doorSize * 0.5f).roundToInt(), (doorY + tilePx - doorSize - 2f).roundToInt()),
            dstSize = IntSize(doorSize, doorSize),
        )
    } else {
        drawRoundRect(
            color = Color(0xFF7B5038L),
            topLeft = Offset(doorX + tilePx * 0.12f, doorY + tilePx * 0.38f),
            size = Size(tilePx * 1.76f, tilePx * 0.56f),
            cornerRadius = CornerRadius(8f),
        )
        drawRoundRect(
            color = Color(Palette.Accent).copy(alpha = 0.80f),
            topLeft = Offset(doorX + tilePx * 0.12f, doorY + tilePx * 0.38f),
            size = Size(tilePx * 1.76f, tilePx * 0.56f),
            cornerRadius = CornerRadius(8f),
            style = Stroke(width = 2.5f),
        )
    }

    // 4. Edit-mode grid overlay
    if (editMode) {
        val gridColor = Color.White.copy(alpha = 0.18f)
        for (tx in 0..snapshot.gridWidth) {
            val px = ox + tx * tilePx
            drawLine(gridColor, Offset(px, oy + wallH), Offset(px, oy + mapH), strokeWidth = 1f)
        }
        for (ty in snapshot.wallRows..snapshot.gridHeight) {
            val py = oy + ty * tilePx
            drawLine(gridColor, Offset(ox, py), Offset(ox + mapW, py), strokeWidth = 1f)
        }
        drawRect(
            color = Color(Palette.Warning).copy(alpha = 0.22f),
            topLeft = Offset(doorX, doorY),
            size = Size(tilePx * 2f, tilePx),
        )
        if (placingKind != null) {
            drawRect(
                color = Color(Palette.Secondary).copy(alpha = 0.10f),
                topLeft = Offset(ox, oy + wallH),
                size = Size(mapW, (snapshot.gridHeight - snapshot.wallRows) * tilePx),
            )
        }
    }

    // 5. Walkable decor layer (rugs)
    for (item in snapshot.placedFurniture) {
        if (!item.kind.walkable) continue
        val beingDragged = dragPreview?.instanceId == item.instanceId
        drawPlacedFurniture(
            layout = layout,
            item = item,
            bmp = bitmaps[item.kind.assetFile],
            selected = editMode && item.instanceId == selectedPlacedId && !beingDragged,
            alpha = if (beingDragged) 0.30f else 1f,
        )
    }

    // 6. Y-sorted solid furniture + heroine (if sleeping in a placed bed, render tucked-in bed sprite & hide standing heroine)
    val solidItems = snapshot.placedFurniture.filter { !it.kind.walkable }
    val sleepingBed = if (isSleeping && !editMode) {
        solidItems.firstOrNull { it.kind == FurnitureKind.Bed }
    } else {
        null
    }
    val heroSortY = snapshot.playerY
    val sortedBehind = solidItems.filter { (it.tileY + it.kind.heightTiles) <= heroSortY }.sortedBy { it.tileY + it.kind.heightTiles }
    val sortedFront = solidItems.filter { (it.tileY + it.kind.heightTiles) > heroSortY }.sortedBy { it.tileY + it.kind.heightTiles }

    fun bitmapFor(item: PlacedFurniture): Bitmap? =
        if (sleepingBed != null && item.instanceId == sleepingBed.instanceId) {
            bitmaps[bedSleepAsset] ?: bitmaps[item.kind.assetFile]
        } else {
            bitmaps[item.kind.assetFile]
        }

    for (item in sortedBehind) {
        val beingDragged = dragPreview?.instanceId == item.instanceId
        drawPlacedFurniture(
            layout = layout,
            item = item,
            bmp = bitmapFor(item),
            selected = editMode && item.instanceId == selectedPlacedId && !beingDragged,
            alpha = if (beingDragged) 0.30f else 1f,
        )
    }
    if (sleepingBed == null) {
        drawHeroine(layout, snapshot, bitmaps, heroIdleFrames, heroWalkFrames)
    }
    for (item in sortedFront) {
        val beingDragged = dragPreview?.instanceId == item.instanceId
        drawPlacedFurniture(
            layout = layout,
            item = item,
            bmp = bitmapFor(item),
            selected = editMode && item.instanceId == selectedPlacedId && !beingDragged,
            alpha = if (beingDragged) 0.30f else 1f,
        )
    }
    if (sleepingBed != null) {
        // Gentle glowing dream bubbles floating above the pillow while tucked in bed
        val bx = ox + (sleepingBed.tileX + 0.85f) * tilePx
        val by = oy + (sleepingBed.tileY + 0.15f) * tilePx
        val phase = ((System.nanoTime() / 1_000_000_000.0) % 2.4).toFloat() / 2.4f
        for (i in 0..2) {
            val p = (phase + i * 0.33f) % 1f
            val alpha = (sin(p * kotlin.math.PI).toFloat() * 0.78f).coerceIn(0f, 1f)
            val r = tilePx * (0.07f + p * 0.08f)
            val dx = sin((p * 2f + i) * kotlin.math.PI).toFloat() * tilePx * 0.14f
            val dy = -p * tilePx * 0.85f
            drawCircle(
                color = Color(0xFFE7D6FFL).copy(alpha = alpha),
                radius = r,
                center = Offset(bx + dx, by + dy),
            )
        }
    }

    // 7. Live drag-and-drop ghost preview on top with GREEN / RED validity border
    if (editMode && dragPreview != null) {
        val ghostItem = PlacedFurniture(
            instanceId = dragPreview.instanceId,
            kind = dragPreview.kind,
            tileX = dragPreview.tileX,
            tileY = dragPreview.tileY,
        )
        val tint = Color(if (dragPreview.valid) Palette.Secondary else Palette.Danger)
        val left = ox + dragPreview.tileX * tilePx
        val top = oy + dragPreview.tileY * tilePx
        val bw = dragPreview.kind.widthTiles * tilePx
        val bh = dragPreview.kind.heightTiles * tilePx
        drawRoundRect(tint.copy(alpha = 0.28f), Offset(left, top), Size(bw, bh), CornerRadius(6f))
        drawPlacedFurniture(layout, ghostItem, bitmaps[dragPreview.kind.assetFile], selected = false, alpha = 0.85f)
        drawRoundRect(tint, Offset(left, top), Size(bw, bh), CornerRadius(6f), style = Stroke(width = 3.5f))
    }
}

private fun DrawScope.drawYardExterior(
    layout: CameraLayout,
    snapshot: HomesteadSnapshot,
    hour: Int,
    bitmaps: Map<String, Bitmap>,
    heroIdleFrames: List<String>,
    heroWalkFrames: List<String>,
) {
    val tilePx = layout.tilePx
    val ox = layout.originX
    val oy = layout.originY
    val mapW = snapshot.gridWidth * tilePx
    val mapH = snapshot.gridHeight * tilePx
    val grassImg = bitmaps[HomesteadCatalog.YARD_GRASS_ASSET]?.asImageBitmap()
    val tileIntSize = IntSize(tilePx.roundToInt() + 1, tilePx.roundToInt() + 1)

    // 1. Unified seamless sunlit meadow grass across the entire yard (zero square patch seams)
    for (ty in 0 until snapshot.gridHeight) {
        val py = oy + ty * tilePx
        for (tx in 0 until snapshot.gridWidth) {
            val px = ox + tx * tilePx
            if (grassImg != null) {
                drawImage(grassImg, dstOffset = IntOffset(px.roundToInt(), py.roundToInt()), dstSize = tileIntSize)
            } else {
                drawRect(
                    color = Color(0xFF4E7C48L),
                    topLeft = Offset(px, py),
                    size = Size(tilePx + 1f, tilePx + 1f),
                )
            }
        }
    }

    // 2. Soft organic meadow grass tufts & delicate wildflowers (outside walkway & cottage footprint)
    drawYardWildflowers(layout, snapshot.gridWidth, snapshot.gridHeight)

    // 3. Cozy rounded warm cobblestone garden walkway from cottage steps to front gate + mailbox spur
    drawYardCobblestonePath(layout)

    // 4. Wooden cottage garden fence around the perimeter with open front gate at tx = 6..7
    drawYardWoodenFence(ox, oy, mapW, mapH, tilePx, snapshot.gridWidth, snapshot.gridHeight)

    // 5. Y-sorted yard props + heroine
    val heroSortY = snapshot.playerY
    val behind = snapshot.yardProps.filter { (it.tileY + it.heightTiles) <= heroSortY }.sortedBy { it.tileY + it.heightTiles }
    val front = snapshot.yardProps.filter { (it.tileY + it.heightTiles) > heroSortY }.sortedBy { it.tileY + it.heightTiles }

    for (prop in behind) drawYardProp(layout, prop, bitmaps[prop.assetFile])
    drawHeroine(layout, snapshot, bitmaps, heroIdleFrames, heroWalkFrames)
    for (prop in front) drawYardProp(layout, prop, bitmaps[prop.assetFile])

    // 6. Subtle time-of-day atmosphere + warm lantern glow at sunset/night
    val isEveningOrNight = hour >= 17 || hour <= 6
    val tint = when (hour) {
        in 6..9 -> Color(0xFFFFD89EL).copy(alpha = 0.08f)
        in 17..20 -> Color(0xFFE08AA8L).copy(alpha = 0.14f)
        in 21..23, in 0..5 -> Color(0xFF141B3CL).copy(alpha = 0.34f)
        else -> Color.Transparent
    }
    if (tint.alpha > 0f) {
        drawRect(color = tint, topLeft = Offset(ox, oy), size = Size(mapW, mapH))
    }
    if (isEveningOrNight) {
        val glowAlpha = if (hour in 21..23 || hour in 0..5) 0.28f else 0.16f
        val doorCenter = Offset(ox + 7.0f * tilePx, oy + 4.15f * tilePx)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFFD478L).copy(alpha = glowAlpha), Color.Transparent),
                center = doorCenter,
                radius = tilePx * 2.1f,
            ),
            radius = tilePx * 2.1f,
            center = doorCenter,
        )
    }
}

private fun DrawScope.drawYardWildflowers(layout: CameraLayout, gridW: Int, gridH: Int) {
    val tilePx = layout.tilePx
    val ox = layout.originX
    val oy = layout.originY
    val petalPalette = listOf(
        Color(0xFFFFF3D4L),
        Color(0xFFE7C6FFL),
        Color(0xFFFFD67AL),
        Color(0xFFFFC1D8L),
    )
    for (ty in 1 until gridH - 1) {
        for (tx in 1 until gridW - 1) {
            if (HomesteadCatalog.isYardPathTile(tx, ty)) continue
            if (tx in 5..8 && ty in 1..3) continue
            val h = ((tx * 73856093) xor (ty * 19349663)) and 0x7FFFFFFF
            if (h % 5 != 0) continue
            val cx = ox + (tx + 0.28f + ((h shr 3) % 45) / 100f) * tilePx
            val cy = oy + (ty + 0.28f + ((h shr 9) % 45) / 100f) * tilePx
            // Delicate wildflower cluster with tiny soft leaf dots underneath
            val leaf = Color(0xFF345E32L).copy(alpha = 0.72f)
            val r = (tilePx * 0.048f).coerceAtLeast(2.2f)
            drawCircle(leaf, radius = r * 1.15f, center = Offset(cx - r * 1.1f, cy + r * 0.6f))
            drawCircle(leaf, radius = r * 1.05f, center = Offset(cx + r * 0.9f, cy + r * 0.8f))
            val petal = petalPalette[(h shr 14) % petalPalette.size]
            drawCircle(petal, radius = r, center = Offset(cx - r * 1.3f, cy - r * 0.4f))
            drawCircle(petal, radius = r * 0.85f, center = Offset(cx + r * 1.1f, cy + r * 0.2f))
            drawCircle(Color(0xFFFFE078L), radius = r * 0.45f, center = Offset(cx - r * 1.3f, cy - r * 0.4f))
        }
    }
}

private fun DrawScope.drawYardCobblestonePath(layout: CameraLayout) {
    val tilePx = layout.tilePx
    val ox = layout.originX
    val oy = layout.originY

    // Soft grassy-earth outer border & warm sandy-gravel walkway bed from cottage steps to open gate
    val mainX = ox + 6.12f * tilePx
    val mainY = oy + 3.96f * tilePx
    val mainW = 1.76f * tilePx
    val mainH = 7.94f * tilePx
    drawRoundRect(
        color = Color(0xFF3A5E35L).copy(alpha = 0.58f),
        topLeft = Offset(mainX - 4f, mainY - 2f),
        size = Size(mainW + 8f, mainH + 4f),
        cornerRadius = CornerRadius(tilePx * 0.40f),
    )
    drawRoundRect(
        color = Color(0xFFC5B089L),
        topLeft = Offset(mainX, mainY),
        size = Size(mainW, mainH),
        cornerRadius = CornerRadius(tilePx * 0.34f),
    )

    // Warm individual rounded flagstones along the path
    val stoneLight = Color(0xFFDFD1B5L)
    val stoneMid = Color(0xFFD2C1A2L)
    val stoneShadow = Color(0xFF8B785DL).copy(alpha = 0.55f)
    for (row in 0..13) {
        val py = oy + (4.16f + row * 0.54f) * tilePx
        val even = (row % 2 == 0)
        val offset = if (even) 0.12f else 0.04f
        val leftStoneX = ox + (6.22f + offset) * tilePx
        val rightStoneX = ox + (7.02f - offset * 0.45f) * tilePx
        val sw1 = tilePx * (if (even) 0.64f else 0.56f)
        val sw2 = tilePx * (if (even) 0.56f else 0.66f)
        val sh = tilePx * 0.36f
        val cr = CornerRadius(tilePx * 0.14f)
        drawRoundRect(stoneShadow, Offset(leftStoneX, py + 2.5f), Size(sw1, sh), cr)
        drawRoundRect(if (even) stoneLight else stoneMid, Offset(leftStoneX, py), Size(sw1, sh), cr)
        drawRoundRect(stoneShadow, Offset(rightStoneX, py + 2.5f), Size(sw2, sh), cr)
        drawRoundRect(if (even) stoneMid else stoneLight, Offset(rightStoneX, py), Size(sw2, sh), cr)
    }

    // Organic stepping stones directly on the grass leading from the main walkway to the mailbox
    val crSmall = CornerRadius(tilePx * 0.14f)
    drawRoundRect(stoneShadow, Offset(ox + 8.02f * tilePx, oy + 5.44f * tilePx + 2.5f), Size(tilePx * 0.44f, tilePx * 0.32f), crSmall)
    drawRoundRect(stoneLight, Offset(ox + 8.02f * tilePx, oy + 5.44f * tilePx), Size(tilePx * 0.44f, tilePx * 0.32f), crSmall)
    drawRoundRect(stoneShadow, Offset(ox + 8.54f * tilePx, oy + 5.56f * tilePx + 2.5f), Size(tilePx * 0.38f, tilePx * 0.28f), crSmall)
    drawRoundRect(stoneMid, Offset(ox + 8.54f * tilePx, oy + 5.56f * tilePx), Size(tilePx * 0.38f, tilePx * 0.28f), crSmall)
}

private fun DrawScope.drawYardWoodenFence(
    ox: Float,
    oy: Float,
    mapW: Float,
    mapH: Float,
    tilePx: Float,
    gridW: Int,
    gridH: Int,
) {
    val woodDark = Color(0xFF4A301EL)
    val woodMid = Color(0xFF8C5B38L)
    val woodLight = Color(0xFFB37B4EL)
    val shadow = Color.Black.copy(alpha = 0.26f)
    val pad = tilePx * 0.12f
    val postW = (tilePx * 0.16f).coerceAtLeast(6f)
    val postH = (tilePx * 0.34f).coerceAtLeast(12f)
    val railH = (tilePx * 0.08f).coerceAtLeast(3.5f)

    // Top fence rails & posts
    drawRect(shadow, Offset(ox + pad, oy + pad + railH * 2.2f), Size(mapW - pad * 2f, railH * 1.2f))
    drawRect(woodMid, Offset(ox + pad, oy + pad), Size(mapW - pad * 2f, railH))
    drawRect(woodMid, Offset(ox + pad, oy + pad + railH * 1.5f), Size(mapW - pad * 2f, railH))
    for (tx in 0..gridW) {
        val px = ox + (tx * tilePx).coerceIn(pad, mapW - pad - postW)
        drawRoundRect(woodDark, Offset(px - 1f, oy + pad - 3f), Size(postW + 2f, postH + 2f), CornerRadius(3f))
        drawRoundRect(woodLight, Offset(px, oy + pad - 2f), Size(postW, postH), CornerRadius(2.5f))
    }

    // Bottom fence rails & posts with OPEN front gate at tx = 6..7 (6.0..8.0)
    val botY = oy + mapH - pad - postH * 0.55f
    val leftSegW = 6.0f * tilePx - pad
    val rightSegX = ox + 8.0f * tilePx
    val rightSegW = mapW - 8.0f * tilePx - pad
    drawRect(woodMid, Offset(ox + pad, botY), Size(leftSegW, railH))
    drawRect(woodMid, Offset(ox + pad, botY + railH * 1.4f), Size(leftSegW, railH))
    drawRect(woodMid, Offset(rightSegX, botY), Size(rightSegW, railH))
    drawRect(woodMid, Offset(rightSegX, botY + railH * 1.4f), Size(rightSegW, railH))
    for (tx in 0..gridW) {
        if (tx == 7) continue // Open gate center
        val px = ox + (tx * tilePx).coerceIn(pad, mapW - pad - postW)
        val isGatePost = (tx == 6 || tx == 8)
        val h = if (isGatePost) postH * 1.18f else postH
        val yTop = botY - (h - postH) - 2f
        drawRoundRect(woodDark, Offset(px - 1f, yTop - 1f), Size(postW + 2f, h + 2f), CornerRadius(3f))
        drawRoundRect(woodLight, Offset(px, yTop), Size(postW, h), CornerRadius(2.5f))
    }

    // Left & Right side fence rails & posts
    val sideRailW = (tilePx * 0.10f).coerceAtLeast(4f)
    drawRect(woodMid, Offset(ox + pad + postW * 0.25f, oy + pad), Size(sideRailW, mapH - pad * 2f))
    drawRect(woodMid, Offset(ox + mapW - pad - postW * 0.75f, oy + pad), Size(sideRailW, mapH - pad * 2f))
    for (ty in 1 until gridH) {
        val py = oy + ty * tilePx - postH * 0.4f
        drawRoundRect(woodDark, Offset(ox + pad - 1f, py - 1f), Size(postW + 2f, postH + 2f), CornerRadius(3f))
        drawRoundRect(woodLight, Offset(ox + pad, py), Size(postW, postH), CornerRadius(2.5f))
        drawRoundRect(woodDark, Offset(ox + mapW - pad - postW - 1f, py - 1f), Size(postW + 2f, postH + 2f), CornerRadius(3f))
        drawRoundRect(woodLight, Offset(ox + mapW - pad - postW, py), Size(postW, postH), CornerRadius(2.5f))
    }
}

private fun DrawScope.drawPlacedFurniture(
    layout: CameraLayout,
    item: PlacedFurniture,
    bmp: Bitmap?,
    selected: Boolean,
    alpha: Float = 1f,
) {
    val tilePx = layout.tilePx
    val left = layout.originX + item.tileX * tilePx
    val top = layout.originY + item.tileY * tilePx
    val boxW = item.kind.widthTiles * tilePx
    val boxH = item.kind.heightTiles * tilePx
    val cx = left + boxW * 0.5f
    val bottomY = top + boxH

    if (!item.kind.walkable) {
        drawOval(
            color = Color.Black.copy(alpha = 0.26f * alpha),
            topLeft = Offset(left + boxW * 0.08f, bottomY - tilePx * 0.26f),
            size = Size(boxW * 0.84f, tilePx * 0.32f),
        )
    }

    if (bmp != null) {
        val targetH = (maxOf(boxW, boxH) * item.kind.visualScale).roundToInt().coerceAtLeast(24)
        val aspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()
        val targetW = (targetH * aspect).roundToInt().coerceAtLeast(24)
        val drawX = (cx - targetW * 0.5f).roundToInt()
        val drawY = (bottomY - targetH + tilePx * 0.08f).roundToInt()
        drawImage(
            image = bmp.asImageBitmap(),
            dstOffset = IntOffset(drawX, drawY),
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

    if (selected) {
        drawRoundRect(
            color = Color(Palette.Primary).copy(alpha = 0.22f),
            topLeft = Offset(left, top),
            size = Size(boxW, boxH),
            cornerRadius = CornerRadius(6f),
        )
        drawRoundRect(
            color = Color(Palette.Primary),
            topLeft = Offset(left, top),
            size = Size(boxW, boxH),
            cornerRadius = CornerRadius(6f),
            style = Stroke(width = 3f),
        )
    }
}

private fun DrawScope.drawYardProp(
    layout: CameraLayout,
    prop: YardProp,
    bmp: Bitmap?,
) {
    val tilePx = layout.tilePx
    val left = layout.originX + prop.tileX * tilePx
    val top = layout.originY + prop.tileY * tilePx
    val boxW = prop.widthTiles * tilePx
    val boxH = prop.heightTiles * tilePx
    val cx = left + boxW * 0.5f
    val visualBaseY = top + boxH + prop.anchorYOffsetTiles * tilePx

    val shadowW = if (prop.widthTiles >= 3) boxW * 0.88f else (boxW * 0.96f).coerceAtLeast(tilePx * 0.72f)
    val shadowH = if (prop.widthTiles >= 3) tilePx * 0.42f else tilePx * 0.30f
    drawOval(
        color = Color.Black.copy(alpha = 0.28f),
        topLeft = Offset(cx - shadowW * 0.5f, visualBaseY - shadowH * 0.68f),
        size = Size(shadowW, shadowH),
    )

    if (bmp != null) {
        val targetH = (maxOf(boxW, boxH) * prop.visualScale).roundToInt().coerceAtLeast(24)
        val aspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()
        val targetW = (targetH * aspect).roundToInt().coerceAtLeast(24)
        val drawX = (cx - targetW * 0.5f).roundToInt()
        val drawY = (visualBaseY - targetH + tilePx * 0.06f).roundToInt()
        drawImage(
            image = bmp.asImageBitmap(),
            dstOffset = IntOffset(drawX, drawY),
            dstSize = IntSize(targetW, targetH),
        )
    } else {
        drawRoundRect(
            color = Color(Palette.SurfaceVariant),
            topLeft = Offset(left + 4f, top + 4f),
            size = Size(boxW - 8f, boxH - 8f),
            cornerRadius = CornerRadius(8f),
        )
    }
}

private fun DrawScope.drawHeroine(
    layout: CameraLayout,
    snapshot: HomesteadSnapshot,
    bitmaps: Map<String, Bitmap>,
    heroIdleFrames: List<String>,
    heroWalkFrames: List<String>,
) {
    val tilePx = layout.tilePx
    val px = layout.originX + snapshot.playerX * tilePx
    val py = layout.originY + snapshot.playerY * tilePx
    val stepBob = if (snapshot.isMoving) abs(sin(snapshot.walkCycleSec * 10f)) * tilePx * 0.06f else 0f

    drawOval(
        color = Color.Black.copy(alpha = 0.36f),
        topLeft = Offset(px - tilePx * 0.42f, py + tilePx * 0.12f),
        size = Size(tilePx * 0.84f, tilePx * 0.28f),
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
        val drawH = (tilePx * 1.75f).roundToInt().coerceAtLeast(32)
        val aspect = bmp.width.toFloat() / bmp.height.toFloat()
        val drawW = (drawH * aspect).roundToInt().coerceAtLeast(24)
        val center = Offset(px, py - drawH * 0.36f - stepBob)
        scale(scaleX = if (snapshot.facingLeft) -1f else 1f, scaleY = 1f, pivot = center) {
            drawImage(
                image = bmp.asImageBitmap(),
                dstOffset = IntOffset((center.x - drawW * 0.5f).roundToInt(), (center.y - drawH * 0.5f).roundToInt()),
                dstSize = IntSize(drawW, drawH),
            )
        }
    } else {
        drawCircle(color = Color(Palette.Primary), radius = tilePx * 0.36f, center = Offset(px, py - tilePx * 0.3f))
    }
}
