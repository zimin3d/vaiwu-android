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
import su.neit.vaiwu.resolveDownloadedHeroineFrames
import su.neit.vaiwu.resolveDownloadedHeroineWalkFrames
import su.neit.vaiwu.resolveSpriteFrames
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private const val TAP_SLOP_PX = 18f
private const val JOYSTICK_MAX_RADIUS_PX = 120f

/**
 * Interactive 60 FPS Compose Canvas rendering the Homestead house interior and
 * exterior yard, with Stardew-style hybrid controls (tap-to-walk / tap-to-place
 * + hold-and-drag virtual joystick), Y-sorted depth, and active heroine outfits.
 */
@Composable
fun HomesteadCanvas(
    snapshot: HomesteadSnapshot,
    characterId: Int,
    hour: Int,
    editMode: Boolean,
    selectedPlacedId: Int?,
    placingKind: FurnitureKind?,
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

    val assetNames = remember(characterSlug, activeHeroineId, snapshot.zone, snapshot.floorStyle) {
        buildList {
            addAll(heroIdleFrames)
            addAll(heroWalkFrames)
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
    val currentSnapshot by rememberUpdatedState(snapshot)
    val currentEditMode by rememberUpdatedState(editMode)
    val currentOnTap by rememberUpdatedState(onTileTap)
    val currentOnJoy by rememberUpdatedState(onJoystickInput)

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val origin = down.position
                    var dragging = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                            ?: event.changes.firstOrNull()
                        if (change == null || !change.pressed) {
                            if (!dragging) {
                                val layout = computeCameraLayout(
                                    widthPx = size.width.toFloat(),
                                    heightPx = size.height.toFloat(),
                                    snap = currentSnapshot,
                                )
                                val tx = floor((origin.x - layout.originX) / layout.tilePx).toInt()
                                val ty = floor((origin.y - layout.originY) / layout.tilePx).toInt()
                                currentOnTap(tx, ty)
                            }
                            break
                        }
                        val delta = change.position - origin
                        val dist = hypot(delta.x, delta.y)
                        if (!currentEditMode && dist > TAP_SLOP_PX) {
                            dragging = true
                            stickOrigin = origin
                            val clamped = dist.coerceAtMost(JOYSTICK_MAX_RADIUS_PX)
                            val nx = delta.x / dist
                            val ny = delta.y / dist
                            val mag = (clamped / JOYSTICK_MAX_RADIUS_PX).coerceIn(0f, 1f)
                            stickKnob = Offset(origin.x + nx * clamped, origin.y + ny * clamped)
                            currentOnJoy(nx * mag, ny * mag)
                            change.consume()
                        } else if (dragging) {
                            stickKnob = change.position
                            currentOnJoy(0f, 0f)
                            change.consume()
                        }
                    }

                    stickOrigin = null
                    stickKnob = null
                    currentOnJoy(0f, 0f)
                }
            },
    ) {
        val layout = computeCameraLayout(size.width, size.height, snapshot)
        val tilePx = layout.tilePx

        // Background void color around room
        drawRect(color = Color(if (snapshot.zone == HomesteadZone.HouseInterior) 0xFF140F24L else 0xFF15241FL))

        if (snapshot.zone == HomesteadZone.HouseInterior) {
            drawHouseInterior(
                layout = layout,
                snapshot = snapshot,
                hour = hour,
                editMode = editMode,
                selectedPlacedId = selectedPlacedId,
                placingKind = placingKind,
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

private fun computeCameraLayout(widthPx: Float, heightPx: Float, snap: HomesteadSnapshot): CameraLayout {
    val shortSide = minOf(widthPx, heightPx).coerceAtLeast(320f)
    // House fits snugly on portrait phones; yard scrolls smoothly around the player
    val tilePx = if (snap.zone == HomesteadZone.HouseInterior) {
        (widthPx / (snap.gridWidth + 0.8f)).coerceIn(36f, 88f)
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
    val originY = if (mapH <= heightPx) {
        (heightPx - mapH) * 0.46f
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
    editMode: Boolean,
    selectedPlacedId: Int?,
    placingKind: FurnitureKind?,
    bitmaps: Map<String, Bitmap>,
    heroIdleFrames: List<String>,
    heroWalkFrames: List<String>,
) {
    val tilePx = layout.tilePx
    val ox = layout.originX
    val oy = layout.originY
    val mapW = snapshot.gridWidth * tilePx
    val wallH = snapshot.wallRows * tilePx

    // 1. Back wall + wainscot + trim
    drawRect(
        color = Color(snapshot.wallStyle.wallColor),
        topLeft = Offset(ox, oy),
        size = Size(mapW, wallH),
    )
    drawRect(
        color = Color(snapshot.wallStyle.wainscotColor),
        topLeft = Offset(ox, oy + wallH * 0.62f),
        size = Size(mapW, wallH * 0.38f),
    )
    drawRect(
        color = Color(snapshot.wallStyle.trimColor),
        topLeft = Offset(ox, oy + wallH - 5f),
        size = Size(mapW, 5f),
    )

    // Cozy window centered on the back wall showing time-of-day sky
    val skyColor = when (hour) {
        in 6..10 -> Color(0xFFFFC58FL)
        in 11..16 -> Color(0xFF8FD3FFL)
        in 17..20 -> Color(0xFFE08AA8L)
        else -> Color(0xFF1F2A56L)
    }
    val winW = tilePx * 1.8f
    val winH = wallH * 0.58f
    val winX = ox + (mapW - winW) * 0.5f
    val winY = oy + wallH * 0.16f
    drawRoundRect(
        color = Color(snapshot.wallStyle.trimColor),
        topLeft = Offset(winX - 4f, winY - 4f),
        size = Size(winW + 8f, winH + 8f),
        cornerRadius = CornerRadius(6f),
    )
    drawRoundRect(
        color = skyColor,
        topLeft = Offset(winX, winY),
        size = Size(winW, winH),
        cornerRadius = CornerRadius(4f),
    )
    // Window crossbars
    drawRect(
        color = Color(snapshot.wallStyle.trimColor),
        topLeft = Offset(winX + winW * 0.5f - 2f, winY),
        size = Size(4f, winH),
    )
    drawRect(
        color = Color(snapshot.wallStyle.trimColor),
        topLeft = Offset(winX, winY + winH * 0.5f - 2f),
        size = Size(winW, 4f),
    )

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

    // Room outer border
    drawRect(
        color = Color(snapshot.wallStyle.trimColor),
        topLeft = Offset(ox, oy),
        size = Size(mapW, snapshot.gridHeight * tilePx),
        style = Stroke(width = 4f),
    )

    // 3. Doorway exit mat at bottom center
    val doorX = ox + snapshot.doorTileX * tilePx
    val doorY = oy + snapshot.doorTileY * tilePx
    drawRoundRect(
        color = Color(0xFF9E6B47L),
        topLeft = Offset(doorX + tilePx * 0.12f, doorY + tilePx * 0.35f),
        size = Size(tilePx * 1.76f, tilePx * 0.58f),
        cornerRadius = CornerRadius(8f),
    )
    drawRoundRect(
        color = Color(Palette.Accent).copy(alpha = 0.75f),
        topLeft = Offset(doorX + tilePx * 0.12f, doorY + tilePx * 0.35f),
        size = Size(tilePx * 1.76f, tilePx * 0.58f),
        cornerRadius = CornerRadius(8f),
        style = Stroke(width = 2.5f),
    )

    // 4. Edit-mode grid overlay
    if (editMode) {
        val gridColor = Color.White.copy(alpha = 0.16f)
        for (tx in 0..snapshot.gridWidth) {
            val px = ox + tx * tilePx
            drawLine(gridColor, Offset(px, oy + wallH), Offset(px, oy + snapshot.gridHeight * tilePx), strokeWidth = 1f)
        }
        for (ty in snapshot.wallRows..snapshot.gridHeight) {
            val py = oy + ty * tilePx
            drawLine(gridColor, Offset(ox, py), Offset(ox + mapW, py), strokeWidth = 1f)
        }
        // Highlight protected door mat
        drawRect(
            color = Color(Palette.Warning).copy(alpha = 0.22f),
            topLeft = Offset(doorX, doorY),
            size = Size(tilePx * 2f, tilePx),
        )
        if (placingKind != null) {
            drawRect(
                color = Color(Palette.Secondary).copy(alpha = 0.12f),
                topLeft = Offset(ox, oy + wallH),
                size = Size(mapW, (snapshot.gridHeight - snapshot.wallRows) * tilePx),
            )
        }
    }

    // 5. Walkable decor layer (rugs)
    for (item in snapshot.placedFurniture) {
        if (!item.kind.walkable) continue
        drawPlacedFurniture(layout, item, bitmaps[item.kind.assetFile], selected = editMode && item.instanceId == selectedPlacedId)
    }

    // 6. Y-sorted solid furniture + heroine
    val solidItems = snapshot.placedFurniture.filter { !it.kind.walkable }
    val heroSortY = snapshot.playerY
    val sortedBehind = solidItems.filter { (it.tileY + it.kind.heightTiles) <= heroSortY }.sortedBy { it.tileY + it.kind.heightTiles }
    val sortedFront = solidItems.filter { (it.tileY + it.kind.heightTiles) > heroSortY }.sortedBy { it.tileY + it.kind.heightTiles }

    for (item in sortedBehind) {
        drawPlacedFurniture(layout, item, bitmaps[item.kind.assetFile], selected = editMode && item.instanceId == selectedPlacedId)
    }
    drawHeroine(layout, snapshot, bitmaps, heroIdleFrames, heroWalkFrames)
    for (item in sortedFront) {
        drawPlacedFurniture(layout, item, bitmaps[item.kind.assetFile], selected = editMode && item.instanceId == selectedPlacedId)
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
    val grassImg = bitmaps[HomesteadCatalog.YARD_GRASS_ASSET]?.asImageBitmap()
    val pathImg = bitmaps[HomesteadCatalog.YARD_PATH_ASSET]?.asImageBitmap()
    val cloverImg = bitmaps[HomesteadCatalog.YARD_CLOVER_ASSET]?.asImageBitmap()
    val tileIntSize = IntSize(tilePx.roundToInt() + 1, tilePx.roundToInt() + 1)

    // 1. Yard ground tiles
    for (ty in 0 until snapshot.gridHeight) {
        val py = oy + ty * tilePx
        for (tx in 0 until snapshot.gridWidth) {
            val px = ox + tx * tilePx
            val img = when {
                HomesteadCatalog.isYardPathTile(tx, ty) -> pathImg ?: grassImg
                HomesteadCatalog.isYardCloverTile(tx, ty) -> cloverImg ?: grassImg
                else -> grassImg
            }
            if (img != null) {
                drawImage(img, dstOffset = IntOffset(px.roundToInt(), py.roundToInt()), dstSize = tileIntSize)
            } else {
                drawRect(
                    color = if (HomesteadCatalog.isYardPathTile(tx, ty)) Color(0xFF4A4038L) else Color(0xFF284734L),
                    topLeft = Offset(px, py),
                    size = Size(tilePx + 1f, tilePx + 1f),
                )
            }
        }
    }

    // Wooden fence border around yard
    val mapW = snapshot.gridWidth * tilePx
    val mapH = snapshot.gridHeight * tilePx
    drawRect(
        color = Color(0xFF6E4B32L),
        topLeft = Offset(ox + 2f, oy + 2f),
        size = Size(mapW - 4f, mapH - 4f),
        style = Stroke(width = 6f),
    )

    // Door highlight mat in front of cottage
    val doorX = ox + snapshot.doorTileX * tilePx
    val doorY = oy + snapshot.doorTileY * tilePx
    drawRoundRect(
        color = Color(Palette.Accent).copy(alpha = 0.25f),
        topLeft = Offset(doorX + tilePx * 0.15f, doorY + tilePx * 0.15f),
        size = Size(tilePx * 1.7f, tilePx * 0.7f),
        cornerRadius = CornerRadius(8f),
    )

    // 2. Y-sorted yard props + heroine
    val heroSortY = snapshot.playerY
    val behind = snapshot.yardProps.filter { (it.tileY + it.heightTiles) <= heroSortY }.sortedBy { it.tileY + it.heightTiles }
    val front = snapshot.yardProps.filter { (it.tileY + it.heightTiles) > heroSortY }.sortedBy { it.tileY + it.heightTiles }

    for (prop in behind) drawYardProp(layout, prop, bitmaps[prop.assetFile])
    drawHeroine(layout, snapshot, bitmaps, heroIdleFrames, heroWalkFrames)
    for (prop in front) drawYardProp(layout, prop, bitmaps[prop.assetFile])

    // 3. Soft time-of-day atmospheric glaze
    val tint = when (hour) {
        in 6..9 -> Color(0xFFFFC98CL).copy(alpha = 0.08f)
        in 17..20 -> Color(0xFFE07C9CL).copy(alpha = 0.14f)
        in 21..23, in 0..5 -> Color(0xFF141838L).copy(alpha = 0.34f)
        else -> Color.Transparent
    }
    if (tint.alpha > 0f) {
        drawRect(color = tint, topLeft = Offset(ox, oy), size = Size(mapW, mapH))
    }
}

private fun DrawScope.drawPlacedFurniture(
    layout: CameraLayout,
    item: PlacedFurniture,
    bmp: Bitmap?,
    selected: Boolean,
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
            color = Color.Black.copy(alpha = 0.28f),
            topLeft = Offset(left + boxW * 0.08f, bottomY - tilePx * 0.28f),
            size = Size(boxW * 0.84f, tilePx * 0.34f),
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
        )
    } else {
        drawRoundRect(
            color = Color(Palette.SurfaceVariant),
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
    val bottomY = top + boxH

    drawOval(
        color = Color.Black.copy(alpha = 0.30f),
        topLeft = Offset(left + boxW * 0.08f, bottomY - tilePx * 0.25f),
        size = Size(boxW * 0.84f, tilePx * 0.35f),
    )

    if (bmp != null) {
        val targetH = (maxOf(boxW, boxH) * prop.visualScale).roundToInt().coerceAtLeast(24)
        val aspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()
        val targetW = (targetH * aspect).roundToInt().coerceAtLeast(24)
        val drawX = (cx - targetW * 0.5f).roundToInt()
        val drawY = (bottomY - targetH + prop.anchorYOffsetTiles * tilePx + tilePx * 0.08f).roundToInt()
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
