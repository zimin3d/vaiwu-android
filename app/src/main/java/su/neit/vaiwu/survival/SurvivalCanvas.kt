package su.neit.vaiwu.survival

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import su.neit.vaiwu.Emotion
import su.neit.vaiwu.LocalActiveHeroineId
import su.neit.vaiwu.Palette
import su.neit.vaiwu.characterIds
import su.neit.vaiwu.combat.elementColorArgb
import su.neit.vaiwu.emotionIds
import su.neit.vaiwu.loadAssetBitmap
import su.neit.vaiwu.resolveDownloadedHeroineFrames
import su.neit.vaiwu.resolveDownloadedHeroineWalkFrames
import su.neit.vaiwu.resolveSpriteFrames
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

private const val WORLD_TILE_SIZE = 128f
private const val JOYSTICK_MAX_RADIUS_PX = 132f
private const val JOYSTICK_DEADZONE_PX = 14f

internal fun pickupAssetName(kind: SurvivalPickupKind): String = when (kind) {
    SurvivalPickupKind.XpGem -> "survival_pickup_xp.png"
    SurvivalPickupKind.LargeXpGem -> "survival_pickup_xp_large.png"
    SurvivalPickupKind.Coin -> "survival_pickup_coin.png"
    SurvivalPickupKind.Heart -> "survival_pickup_heart.png"
    SurvivalPickupKind.Magnet -> "survival_pickup_magnet.png"
    SurvivalPickupKind.Chest -> "survival_pickup_chest.png"
}

/**
 * Full-bleed 60 FPS Compose Canvas for Survival mode.
 *
 * Renders the infinite scrolling arena, obstacles, pickups, enemies, heroine,
 * projectiles, combat FX, and the floating touch joystick.
 */
@Composable
fun SurvivalCanvas(
    snapshot: SurvivalSnapshot,
    onJoystickInput: (Float, Float) -> Unit,
    onViewportChanged: (Float, Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activeHeroineId = LocalActiveHeroineId.current
    val bitmaps = remember { mutableStateMapOf<String, Bitmap>() }
    val characterSlug = characterIds.getOrElse(snapshot.characterId) { characterIds.first() }

    val enemyFramesByKind = remember(characterSlug) {
        val available = runCatching { context.assets.list("")?.toSet().orEmpty() }.getOrDefault(emptySet())
        SurvivalEnemyKind.entries.associateWith { kind ->
            val base = kind.assetFile.removeSuffix(".png")
            resolveSpriteFrames(base, available).ifEmpty { listOf(kind.assetFile) }
        }
    }
    val heroFramesByEmotion = remember(characterSlug, activeHeroineId) {
        val available = runCatching { context.assets.list("")?.toSet().orEmpty() }.getOrDefault(emptySet())
        listOf(Emotion.Idle, Emotion.Sad, Emotion.Happy, Emotion.Dead).associateWith { emo ->
            val emoSlug = emotionIds[emo]
            val customFrames = activeHeroineId?.let { resolveDownloadedHeroineFrames(context, it, emoSlug) }
            if (!customFrames.isNullOrEmpty()) {
                customFrames
            } else {
                val base = "sprite_${characterSlug}_$emoSlug"
                resolveSpriteFrames(base, available).ifEmpty { listOf("$base.png") }
            }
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
    val assetNames = remember(characterSlug, snapshot.mapKind, activeHeroineId) {
        buildList {
            heroFramesByEmotion.values.forEach { addAll(it) }
            addAll(heroWalkFrames)
            enemyFramesByKind.values.forEach { addAll(it) }
            snapshot.mapKind.obstaclePool.forEach { add(it.assetFile) }
            addAll(snapshot.mapKind.floorTiles)
            SurvivalPickupKind.entries.forEach { add(pickupAssetName(it)) }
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
    val currentOnInput by rememberUpdatedState(onJoystickInput)
    val currentOnViewport by rememberUpdatedState(onViewportChanged)
    val isRunning by rememberUpdatedState(snapshot.phase == SurvivalPhase.Running)

    LaunchedEffect(snapshot.phase) {
        if (snapshot.phase != SurvivalPhase.Running) {
            stickOrigin = null
            stickKnob = null
            currentOnInput(0f, 0f)
        }
    }

    val textPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }

    val floorBitmaps = snapshot.mapKind.floorTiles.map { bitmaps[it] }
    val featheredFloorImages = remember(snapshot.mapKind, floorBitmaps) {
        floorBitmaps.mapIndexed { idx, bmp ->
            if (bmp == null) {
                null
            } else if (idx == 0) {
                bmp.asImageBitmap()
            } else {
                createFeatheredFloorBitmap(bmp).asImageBitmap()
            }
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { sz ->
                if (sz.width > 0 && sz.height > 0) {
                    val worldScale = computeWorldScale(sz.width.toFloat(), sz.height.toFloat())
                    currentOnViewport(
                        sz.width / (2f * worldScale),
                        sz.height / (2f * worldScale),
                    )
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!isRunning) return@awaitEachGesture
                    val origin = down.position
                    stickOrigin = origin
                    stickKnob = origin
                    currentOnInput(0f, 0f)

                    while (isRunning) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                            ?: event.changes.firstOrNull()
                        if (change == null || !change.pressed || !isRunning) {
                            break
                        }
                        val delta = change.position - origin
                        val dist = hypot(delta.x, delta.y)
                        if (dist > JOYSTICK_DEADZONE_PX) {
                            val clamped = dist.coerceAtMost(JOYSTICK_MAX_RADIUS_PX)
                            val nx = delta.x / dist
                            val ny = delta.y / dist
                            val mag = (clamped / JOYSTICK_MAX_RADIUS_PX).coerceIn(0f, 1f)
                            stickKnob = Offset(origin.x + nx * clamped, origin.y + ny * clamped)
                            currentOnInput(nx * mag, ny * mag)
                        } else {
                            stickKnob = change.position
                            currentOnInput(0f, 0f)
                        }
                        change.consume()
                    }

                    stickOrigin = null
                    stickKnob = null
                    currentOnInput(0f, 0f)
                }
            },
    ) {
        val worldScale = computeWorldScale(size.width, size.height)
        val shakePx = if (snapshot.screenShake > 0.01f) {
            sin(snapshot.elapsedSec * 58f) * snapshot.screenShake * 10f
        } else {
            0f
        }
        val centerX = size.width * 0.5f + shakePx
        val centerY = size.height * 0.5f - shakePx * 0.5f
        val camX = snapshot.playerX
        val camY = snapshot.playerY

        fun toScreen(wx: Float, wy: Float): Offset = Offset(
            centerX + (wx - camX) * worldScale,
            centerY + (wy - camY) * worldScale,
        )

        // 1. Infinite multi-texture tiled arena ground with soft radial-feathered variant overlays
        drawInfiniteFloor(
            camX = camX,
            camY = camY,
            centerX = centerX,
            centerY = centerY,
            worldScale = worldScale,
            floorImages = featheredFloorImages,
            fallbackTileA = Color(snapshot.mapKind.fallbackTileA),
            fallbackTileB = Color(snapshot.mapKind.fallbackTileB),
            worldSeed = snapshot.worldSeed,
        )

        // 1b. Biome terrain features: TwilightForest winding rivers + wooden bridges, or AncientLabyrinth stone walls
        if (snapshot.mapKind.hasRiver) {
            drawForestRiversAndBridges(
                camX = camX,
                camY = camY,
                centerX = centerX,
                centerY = centerY,
                worldScale = worldScale,
                worldSeed = snapshot.worldSeed,
                elapsedSec = snapshot.elapsedSec,
            )
        }
        if (snapshot.mapKind.hasLabyrinthWalls) {
            drawLabyrinthWalls(
                camX = camX,
                camY = camY,
                centerX = centerX,
                centerY = centerY,
                worldScale = worldScale,
                worldSeed = snapshot.worldSeed,
            )
        }

        // 2. Boss telegraphs & fire aura underneath actors
        if (snapshot.fireAuraRadius > 0f) {
            val p = toScreen(snapshot.playerX, snapshot.playerY)
            val r = snapshot.fireAuraRadius * worldScale
            val pulse = 0.88f + 0.12f * sin(snapshot.elapsedSec * 8f)
            drawCircle(
                color = Color(Palette.Warning).copy(alpha = 0.14f),
                radius = r * pulse,
                center = p,
            )
            drawCircle(
                color = Color(Palette.Warning).copy(alpha = 0.55f),
                radius = r * pulse,
                center = p,
                style = Stroke(width = 3f),
            )
        }

        for (fx in snapshot.effects) {
            if (fx.kind == SurvivalEffectKind.BossTelegraph) {
                val p = toScreen(fx.x, fx.y)
                val r = fx.radius * worldScale
                drawCircle(
                    color = Color(Palette.Danger).copy(alpha = 0.18f),
                    radius = r,
                    center = p,
                )
                drawCircle(
                    color = Color(Palette.Danger).copy(alpha = 0.40f),
                    radius = r * fx.progress,
                    center = p,
                )
                drawCircle(
                    color = Color(Palette.Danger).copy(alpha = 0.85f),
                    radius = r,
                    center = p,
                    style = Stroke(width = 3f),
                )
            }
        }

        // 3. Pickups
        for (pickup in snapshot.pickups) {
            val p = toScreen(pickup.x, pickup.y)
            drawPickup(p, pickup.id, pickup.kind, worldScale, snapshot.elapsedSec, bitmaps[pickupAssetName(pickup.kind)])
        }

        // 4. Obstacles (sorted by Y for natural canopy & pillar depth)
        val sortedObstacles = snapshot.obstacles.sortedBy { it.y }
        for (obs in sortedObstacles) {
            val p = toScreen(obs.x, obs.y)
            val rPx = obs.radius * worldScale
            drawOval(
                color = Color.Black.copy(alpha = 0.32f),
                topLeft = Offset(p.x - rPx * 1.0f, p.y + rPx * 0.35f),
                size = Size(rPx * 2.0f, rPx * 0.70f),
            )
            val bmp = bitmaps[obs.kind.assetFile]
            if (bmp != null) {
                val drawCenter = Offset(p.x, p.y + rPx * obs.kind.anchorYOffsetFactor)
                drawBitmapCentered(
                    bitmap = bmp,
                    center = drawCenter,
                    targetHeightPx = rPx * obs.kind.visualHeightFactor,
                    flipX = false,
                    alpha = 0.98f,
                )
            } else {
                drawCircle(Color(Palette.SurfaceVariant), radius = rPx, center = p)
                drawCircle(Color(Palette.Outline), radius = rPx, center = p, style = Stroke(2f))
            }
        }

        // 5. Enemies (sorted by Y for depth)
        val sortedEnemies = snapshot.enemies.sortedBy { it.y }
        for (enemy in sortedEnemies) {
            val p = toScreen(enemy.x, enemy.y)
            val rPx = enemy.radius * worldScale
            val enemyFrames = enemyFramesByKind[enemy.kind].orEmpty()
            val hasMultiFrame = enemyFrames.size > 1
            val anim = enemyAnimationPose(enemy, snapshot.elapsedSec, worldScale, hasMultiFrame)
            val shadowScale = anim.shadowScale
            // Shadow (reacts to hop / hover altitude)
            drawOval(
                color = Color.Black.copy(alpha = 0.34f),
                topLeft = Offset(p.x - rPx * 0.85f * shadowScale, p.y + rPx * 0.55f),
                size = Size(rPx * 1.7f * shadowScale, rPx * 0.55f * shadowScale),
            )
            // Status halo
            if (enemy.telegraphArmed && !enemy.isBoss) {
                drawCircle(
                    color = Color(Palette.Danger).copy(alpha = 0.55f + 0.35f * sin(snapshot.elapsedSec * 28f)),
                    radius = rPx * 1.25f,
                    center = p,
                    style = Stroke(width = 3.5f),
                )
            } else if (enemy.isBoss || enemy.isElite) {
                drawCircle(
                    color = Color(if (enemy.isBoss) Palette.Danger else Palette.Accent).copy(alpha = 0.35f),
                    radius = rPx * 1.18f,
                    center = p,
                    style = Stroke(width = if (enemy.isBoss) 4f else 2.5f),
                )
            } else if (enemy.stunned) {
                drawCircle(
                    color = Color(Palette.Warning).copy(alpha = 0.65f),
                    radius = rPx * 1.1f,
                    center = p,
                    style = Stroke(width = 2.5f),
                )
            } else if (enemy.slowed) {
                drawCircle(
                    color = Color(Palette.Info).copy(alpha = 0.55f),
                    radius = rPx * 1.08f,
                    center = p,
                    style = Stroke(width = 2f),
                )
            }

            val enemyFrameAsset = if (hasMultiFrame && !enemy.stunned) {
                val frameRate = if (enemy.slowed) 3.6f else 6.2f
                val idx = ((snapshot.elapsedSec * frameRate + (enemy.id % 11) * 0.63f).toInt().coerceAtLeast(0)) % enemyFrames.size
                enemyFrames[idx]
            } else {
                enemy.kind.assetFile
            }
            val bmp = bitmaps[enemyFrameAsset] ?: bitmaps[enemy.kind.assetFile]
            if (bmp != null) {
                drawBitmapAnimated(
                    bitmap = bmp,
                    center = Offset(p.x + anim.offsetXPx, p.y + anim.offsetYPx),
                    targetHeightPx = rPx * 2.35f,
                    flipX = enemy.facingLeft,
                    scaleX = anim.scaleX,
                    scaleY = anim.scaleY,
                    rotationDeg = anim.rotationDeg,
                    alpha = if (enemy.hitFlash) 0.60f else 1f,
                )
            } else {
                drawCircle(
                    color = if (enemy.hitFlash) Color.White else Color(Palette.Danger),
                    radius = rPx,
                    center = p,
                )
            }

            // Compact HP bar for damaged / elite / boss enemies
            if (enemy.hp < enemy.maxHp || enemy.isElite || enemy.isBoss) {
                val barW = rPx * 1.8f
                val barH = if (enemy.isBoss) 6f else 4f
                val frac = (enemy.hp.toFloat() / max(1, enemy.maxHp)).coerceIn(0f, 1f)
                val barTopLeft = Offset(p.x - barW * 0.5f, p.y - rPx * 1.35f)
                drawRoundRect(
                    color = Color(Palette.Background).copy(alpha = 0.85f),
                    topLeft = barTopLeft,
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(barH * 0.5f),
                )
                drawRoundRect(
                    color = Color(if (enemy.isBoss) Palette.Danger else Palette.Warning),
                    topLeft = barTopLeft,
                    size = Size(barW * frac, barH),
                    cornerRadius = CornerRadius(barH * 0.5f),
                )
            }
        }

        // 6. Player heroine (clean upright sprite + subtle vertical step hop, no wobble/squash)
        val playerScreen = toScreen(snapshot.playerX, snapshot.playerY)
        val playerRadiusPx = SurvivalCatalog.PLAYER_RADIUS * worldScale
        val heroPose = heroAnimationPose(
            isMoving = snapshot.isMoving,
            walkCycleSec = snapshot.walkCycleSec,
            worldScale = worldScale,
        )
        val bobPx = heroPose.bobPx
        val heroShadowScale = heroPose.shadowScale
        drawOval(
            color = Color.Black.copy(alpha = 0.38f),
            topLeft = Offset(playerScreen.x - playerRadiusPx * 0.9f * heroShadowScale, playerScreen.y + playerRadiusPx * 0.65f),
            size = Size(playerRadiusPx * 1.8f * heroShadowScale, playerRadiusPx * 0.55f * heroShadowScale),
        )
        if (snapshot.speedBoostActive) {
            drawCircle(
                color = Color(Palette.Secondary).copy(alpha = 0.32f),
                radius = playerRadiusPx * 1.35f,
                center = playerScreen,
                style = Stroke(width = 3f),
            )
        }
        val emotion = when {
            snapshot.hp <= 0 -> Emotion.Dead
            snapshot.hurtFlash || snapshot.hp.toFloat() / max(1, snapshot.maxHp) < 0.30f -> Emotion.Sad
            else -> Emotion.Idle
        }
        val emoFrames = heroFramesByEmotion[emotion].orEmpty()
        val heroAsset = if (snapshot.isMoving && emotion == Emotion.Idle && heroWalkFrames.isNotEmpty()) {
            val walkIndex = ((snapshot.walkCycleSec * 4.8f).toInt().coerceAtLeast(0)) % heroWalkFrames.size
            heroWalkFrames[walkIndex]
        } else {
            val frameIndex = if (emoFrames.size > 1) {
                val frameRate = if (snapshot.isMoving) 5.5f else 2.4f
                ((snapshot.elapsedSec * frameRate).toInt()) % emoFrames.size
            } else {
                0
            }
            emoFrames.getOrElse(frameIndex) { "sprite_${characterSlug}_${emotionIds[emotion]}.png" }
        }
        val heroBmp = bitmaps[heroAsset]
            ?: heroFramesByEmotion[Emotion.Idle]?.firstOrNull()?.let { bitmaps[it] }
            ?: bitmaps["sprite_${characterSlug}_${emotionIds[Emotion.Idle]}.png"]
        val heroAlpha = when {
            snapshot.hurtFlash -> 0.55f
            snapshot.invulnerable -> if ((snapshot.elapsedSec * 16f).toInt() % 2 == 0) 0.65f else 1f
            else -> 1f
        }
        if (heroBmp != null) {
            drawBitmapAnimated(
                bitmap = heroBmp,
                center = Offset(playerScreen.x, playerScreen.y - bobPx),
                targetHeightPx = playerRadiusPx * 2.9f,
                flipX = snapshot.facingLeft,
                scaleX = heroPose.scaleX,
                scaleY = heroPose.scaleY,
                rotationDeg = heroPose.rotationDeg,
                alpha = heroAlpha,
            )
        } else {
            drawCircle(
                color = Color(Palette.Primary).copy(alpha = heroAlpha),
                radius = playerRadiusPx,
                center = playerScreen,
            )
        }

        // Player world-space mini HP bar under feet
        val hpBarW = playerRadiusPx * 2.2f
        val hpBarH = 6f
        val hpFrac = (snapshot.hp.toFloat() / max(1, snapshot.maxHp)).coerceIn(0f, 1f)
        val hpTopLeft = Offset(playerScreen.x - hpBarW * 0.5f, playerScreen.y + playerRadiusPx * 1.35f)
        drawRoundRect(
            color = Color(Palette.Background).copy(alpha = 0.85f),
            topLeft = hpTopLeft,
            size = Size(hpBarW, hpBarH),
            cornerRadius = CornerRadius(3f),
        )
        drawRoundRect(
            color = when {
                hpFrac < 0.30f -> Color(Palette.Danger)
                hpFrac < 0.60f -> Color(Palette.Warning)
                else -> Color(Palette.Secondary)
            },
            topLeft = hpTopLeft,
            size = Size(hpBarW * hpFrac, hpBarH),
            cornerRadius = CornerRadius(3f),
        )

        // 7. Orbitals
        for (orb in snapshot.orbitals) {
            val p = toScreen(orb.x, orb.y)
            val rPx = orb.radius * worldScale
            val c = Color(elementColorArgb(orb.element))
            drawCircle(c.copy(alpha = 0.30f), radius = rPx * 1.45f, center = p)
            drawCircle(c, radius = rPx, center = p)
            drawCircle(Color.White.copy(alpha = 0.8f), radius = rPx * 0.4f, center = p)
        }

        // 8. Projectiles
        for (proj in snapshot.projectiles) {
            val p = toScreen(proj.x, proj.y)
            val rPx = proj.radius * worldScale
            val c = if (proj.fromPlayer) Color(elementColorArgb(proj.element)) else Color(Palette.Danger)
            drawCircle(c.copy(alpha = 0.32f), radius = rPx * 1.55f, center = p)
            drawCircle(c, radius = rPx, center = p)
            drawCircle(Color.White.copy(alpha = 0.85f), radius = rPx * 0.45f, center = p)
        }

        // 9. Combat FX & floating damage numbers
        for (fx in snapshot.effects) {
            val alpha = (1f - fx.progress).coerceIn(0f, 1f)
            when (fx.kind) {
                SurvivalEffectKind.RingWave -> {
                    val p = toScreen(fx.x, fx.y)
                    val r = fx.radius * worldScale * (0.25f + 0.75f * fx.progress)
                    val c = Color(elementColorArgb(fx.element))
                    drawCircle(c.copy(alpha = alpha * 0.25f), radius = r, center = p)
                    drawCircle(c.copy(alpha = alpha * 0.85f), radius = r, center = p, style = Stroke(width = 4f))
                }
                SurvivalEffectKind.SlashArc -> {
                    val p = toScreen(fx.x, fx.y)
                    val r = fx.radius * worldScale
                    val sweepDeg = 108f
                    val startDeg = (fx.angleRad * 180f / PI.toFloat()) - sweepDeg * 0.5f
                    drawArc(
                        color = Color(Palette.Accent).copy(alpha = alpha * 0.85f),
                        startAngle = startDeg,
                        sweepAngle = sweepDeg,
                        useCenter = false,
                        topLeft = Offset(p.x - r, p.y - r),
                        size = Size(r * 2f, r * 2f),
                        style = Stroke(width = 14f * (1f - fx.progress * 0.5f), cap = StrokeCap.Round),
                    )
                }
                SurvivalEffectKind.LightningBolt -> {
                    val start = toScreen(fx.x, fx.y)
                    val end = toScreen(fx.targetX, fx.targetY)
                    val mid = Offset((start.x + end.x) * 0.5f + 14f, (start.y + end.y) * 0.5f)
                    val path = Path().apply {
                        moveTo(start.x, start.y)
                        lineTo(mid.x, mid.y)
                        lineTo(end.x, end.y)
                    }
                    drawPath(
                        path = path,
                        color = Color(Palette.Accent).copy(alpha = alpha),
                        style = Stroke(width = 5f, cap = StrokeCap.Round),
                    )
                    drawCircle(
                        color = Color(Palette.Info).copy(alpha = alpha * 0.45f),
                        radius = fx.radius * worldScale * fx.progress,
                        center = end,
                        style = Stroke(width = 3f),
                    )
                }
                SurvivalEffectKind.FloatingText -> {
                    val p = toScreen(fx.x, fx.y)
                    val label = if (fx.value < 0) "${fx.value}" else if (fx.element == su.neit.vaiwu.combat.Element.Light) "+${fx.value}" else "${fx.value}"
                    textPaint.textSize = (if (fx.isCrit) 26f else 19f) * worldScale.coerceIn(0.85f, 1.35f)
                    textPaint.color = when {
                        fx.value < 0 -> Palette.Danger.toInt()
                        fx.element == su.neit.vaiwu.combat.Element.Light -> Palette.Secondary.toInt()
                        fx.isCrit -> Palette.Accent.toInt()
                        else -> Palette.TextPrimary.toInt()
                    }
                    textPaint.alpha = (alpha * 255f).roundToInt().coerceIn(0, 255)
                    drawContext.canvas.nativeCanvas.drawText(label, p.x, p.y, textPaint)
                }
                SurvivalEffectKind.BossTelegraph -> Unit
            }
        }

        // 10. Floating virtual joystick indicator
        val origin = stickOrigin
        val knob = stickKnob
        if (origin != null && knob != null && snapshot.phase == SurvivalPhase.Running) {
            drawCircle(
                color = Color(Palette.Primary).copy(alpha = 0.14f),
                radius = JOYSTICK_MAX_RADIUS_PX,
                center = origin,
            )
            drawCircle(
                color = Color(Palette.Primary).copy(alpha = 0.42f),
                radius = JOYSTICK_MAX_RADIUS_PX,
                center = origin,
                style = Stroke(width = 3f),
            )
            drawCircle(
                color = Color(Palette.Primary).copy(alpha = 0.72f),
                radius = 34f,
                center = knob,
            )
        }
    }
}

private fun computeWorldScale(widthPx: Float, heightPx: Float): Float {
    val shortSide = minOf(widthPx, heightPx).coerceAtLeast(320f)
    return (shortSide / 460f).coerceIn(0.85f, 2.2f)
}

/**
 * Smooth radial alpha falloff `[0f..1f]` for secondary arena floor overlays so
 * biome patches (clover, forest earth, moss, runes) melt softly into the base
 * tile with zero harsh square grid seams.
 */
internal fun featherFloorOverlayAlpha(u: Float, v: Float): Float {
    val dx = (u - 0.5f) * 2f
    val dy = (v - 0.5f) * 2f
    val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
    val t = ((1f - dist) / 0.52f).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun createFeatheredFloorBitmap(src: Bitmap): Bitmap {
    val w = src.width
    val h = src.height
    val pixels = IntArray(w * h)
    src.getPixels(pixels, 0, w, 0, 0, w, h)
    for (y in 0 until h) {
        val v = (y + 0.5f) / h
        val row = y * w
        for (x in 0 until w) {
            val u = (x + 0.5f) / w
            val a = (featherFloorOverlayAlpha(u, v) * 255f).roundToInt().coerceIn(0, 255)
            pixels[row + x] = (a shl 24) or (pixels[row + x] and 0x00FFFFFF)
        }
    }
    return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
        setPixels(pixels, 0, w, 0, 0, w, h)
    }
}

private fun DrawScope.drawInfiniteFloor(
    camX: Float,
    camY: Float,
    centerX: Float,
    centerY: Float,
    worldScale: Float,
    floorImages: List<androidx.compose.ui.graphics.ImageBitmap?>,
    fallbackTileA: Color,
    fallbackTileB: Color,
    worldSeed: Long,
) {
    val tilePx = WORLD_TILE_SIZE * worldScale
    val minTx = floor((camX - centerX / worldScale) / WORLD_TILE_SIZE).toInt() - 1
    val maxTx = floor((camX + (size.width - centerX) / worldScale) / WORLD_TILE_SIZE).toInt() + 1
    val minTy = floor((camY - centerY / worldScale) / WORLD_TILE_SIZE).toInt() - 1
    val maxTy = floor((camY + (size.height - centerY) / worldScale) / WORLD_TILE_SIZE).toInt() + 1

    val primaryImg = floorImages.firstOrNull { it != null }
    val tileDrawSize = IntSize(tilePx.roundToInt() + 2, tilePx.roundToInt() + 2)
    val gridLine = Color(Palette.OutlineMuted).copy(alpha = 0.14f)

    // Pass 1: seamless primary ground layer across every visible tile
    for (ty in minTy..maxTy) {
        val screenY = centerY + (ty * WORLD_TILE_SIZE - camY) * worldScale
        for (tx in minTx..maxTx) {
            val screenX = centerX + (tx * WORLD_TILE_SIZE - camX) * worldScale
            if (primaryImg != null) {
                drawImage(
                    image = primaryImg,
                    dstOffset = IntOffset(screenX.roundToInt(), screenY.roundToInt()),
                    dstSize = tileDrawSize,
                )
            } else {
                val isEven = ((tx + ty) and 1) == 0
                drawRect(
                    color = if (isEven) fallbackTileA else fallbackTileB,
                    topLeft = Offset(screenX, screenY),
                    size = Size(tilePx + 1f, tilePx + 1f),
                )
                drawRect(
                    color = gridLine,
                    topLeft = Offset(screenX, screenY),
                    size = Size(tilePx, tilePx),
                    style = Stroke(width = 1f),
                )
            }
        }
    }

    // Pass 2: soft oversized radial-feathered variant patches (clover, forest earth, moss, runes)
    if (floorImages.size > 1 && primaryImg != null) {
        val overPx = (tilePx * 1.32f).roundToInt()
        val overSize = IntSize(overPx, overPx)
        val overPad = (overPx - tilePx) * 0.5f
        for (ty in minTy..maxTy) {
            val screenY = centerY + (ty * WORLD_TILE_SIZE - camY) * worldScale
            for (tx in minTx..maxTx) {
                val variantIdx = SurvivalCatalog.floorTileVariant(tx, ty, worldSeed, floorImages.size)
                if (variantIdx <= 0) continue
                val overlayImg = floorImages.getOrNull(variantIdx) ?: continue
                val screenX = centerX + (tx * WORLD_TILE_SIZE - camX) * worldScale
                drawImage(
                    image = overlayImg,
                    dstOffset = IntOffset((screenX - overPad).roundToInt(), (screenY - overPad).roundToInt()),
                    dstSize = overSize,
                )
            }
        }
    }
}

private fun DrawScope.drawForestRiversAndBridges(
    camX: Float,
    camY: Float,
    centerX: Float,
    centerY: Float,
    worldScale: Float,
    worldSeed: Long,
    elapsedSec: Float,
) {
    val minWorldX = camX - centerX / worldScale - 180f
    val maxWorldX = camX + (size.width - centerX) / worldScale + 180f
    val minWorldY = camY - centerY / worldScale - 140f
    val maxWorldY = camY + (size.height - centerY) / worldScale + 140f

    val minBand = floor((minWorldX - SurvivalCatalog.RIVER_OFFSET_X + SurvivalCatalog.RIVER_SPACING_X * 0.5f) / SurvivalCatalog.RIVER_SPACING_X).toInt() - 1
    val maxBand = floor((maxWorldX - SurvivalCatalog.RIVER_OFFSET_X + SurvivalCatalog.RIVER_SPACING_X * 0.5f) / SurvivalCatalog.RIVER_SPACING_X).toInt() + 1

    val stepY = 24f
    val bankColor = Color(0xFF284B3AL).copy(alpha = 0.85f)
    val shallowColor = Color(0xFF235D76L)
    val deepColor = Color(0xFF173D58L)
    val shimmerColor = Color(0xFF9BE6FFL).copy(alpha = 0.24f)

    val halfW = SurvivalCatalog.RIVER_HALF_WIDTH * worldScale
    val segH = stepY * worldScale + 3f

    for (band in minBand..maxBand) {
        val sampleX = SurvivalCatalog.riverCenterXForBand(band, camY, worldSeed)
        if (sampleX < minWorldX - 180f || sampleX > maxWorldX + 180f) continue

        // 1. River water channel (soft bank -> shallow turquoise -> deep twilight water -> ripples)
        var wy = floor(minWorldY / stepY) * stepY
        while (wy <= maxWorldY) {
            val rx = SurvivalCatalog.riverCenterXForBand(band, wy, worldSeed)
            val sx = centerX + (rx - camX) * worldScale
            val sy = centerY + (wy - camY) * worldScale
            drawRoundRect(bankColor, Offset(sx - halfW * 1.18f, sy), Size(halfW * 2.36f, segH), CornerRadius(halfW * 0.4f))
            drawRoundRect(shallowColor, Offset(sx - halfW * 1.02f, sy), Size(halfW * 2.04f, segH), CornerRadius(halfW * 0.35f))
            drawRoundRect(deepColor, Offset(sx - halfW * 0.78f, sy), Size(halfW * 1.56f, segH), CornerRadius(halfW * 0.3f))

            val ripplePhase = sin(elapsedSec * 2.4f + wy * 0.035f + band * 1.3f)
            val ripX = sx + ripplePhase * halfW * 0.35f
            drawRoundRect(
                color = shimmerColor,
                topLeft = Offset(ripX - halfW * 0.18f, sy + segH * 0.3f),
                size = Size(halfW * 0.36f, (3.2f * worldScale).coerceAtLeast(2f)),
                cornerRadius = CornerRadius(2f),
            )
            wy += stepY
        }

        // 2. Warm oak wooden bridges spanning the river at periodic intervals
        val minBridgeIdx = floor(minWorldY / SurvivalCatalog.BRIDGE_SPACING_Y).toInt()
        val maxBridgeIdx = floor(maxWorldY / SurvivalCatalog.BRIDGE_SPACING_Y).toInt() + 1
        val bridgeHalfH = SurvivalCatalog.BRIDGE_HALF_LENGTH * worldScale
        val bridgeHalfW = (SurvivalCatalog.RIVER_HALF_WIDTH + 22f) * worldScale
        val plankWood = Color(0xFF9E6B42L)
        val plankAlt = Color(0xFF8C5C36L)
        val railWood = Color(0xFF5D3A22L)
        val postCap = Color(0xFFC48E5BL)

        for (bIdx in minBridgeIdx..maxBridgeIdx) {
            val by = bIdx * SurvivalCatalog.BRIDGE_SPACING_Y
            if (by < minWorldY - 80f || by > maxWorldY + 80f) continue
            val bx = SurvivalCatalog.riverCenterXForBand(band, by, worldSeed)
            val sx = centerX + (bx - camX) * worldScale
            val sy = centerY + (by - camY) * worldScale
            val left = sx - bridgeHalfW
            val top = sy - bridgeHalfH
            val bw = bridgeHalfW * 2f
            val bh = bridgeHalfH * 2f

            // Bridge shadow on water
            drawRoundRect(Color.Black.copy(alpha = 0.34f), Offset(left + 4f, top + 6f), Size(bw, bh), CornerRadius(6f))
            // Base bridge deck
            drawRoundRect(railWood, Offset(left - 2f, top - 2f), Size(bw + 4f, bh + 4f), CornerRadius(6f))
            // Vertical wooden planks
            val plankCount = 7
            val plankW = bw / plankCount
            for (p in 0 until plankCount) {
                drawRect(
                    color = if (p % 2 == 0) plankWood else plankAlt,
                    topLeft = Offset(left + p * plankW + 1f, top + 2f),
                    size = Size((plankW - 2f).coerceAtLeast(1f), bh - 4f),
                )
            }
            // Top & bottom oak side railings + corner posts
            val railH = (7f * worldScale).coerceAtLeast(4f)
            drawRect(railWood, Offset(left, top), Size(bw, railH))
            drawRect(railWood, Offset(left, top + bh - railH), Size(bw, railH))
            val postSize = (10f * worldScale).coerceAtLeast(6f)
            drawRoundRect(postCap, Offset(left - 2f, top - 2f), Size(postSize, postSize), CornerRadius(2f))
            drawRoundRect(postCap, Offset(left + bw - postSize + 2f, top - 2f), Size(postSize, postSize), CornerRadius(2f))
            drawRoundRect(postCap, Offset(left - 2f, top + bh - postSize + 2f), Size(postSize, postSize), CornerRadius(2f))
            drawRoundRect(postCap, Offset(left + bw - postSize + 2f, top + bh - postSize + 2f), Size(postSize, postSize), CornerRadius(2f))
        }
    }
}

private fun DrawScope.drawLabyrinthWalls(
    camX: Float,
    camY: Float,
    centerX: Float,
    centerY: Float,
    worldScale: Float,
    worldSeed: Long,
) {
    val cell = SurvivalCatalog.MAZE_CELL_SIZE
    val half = SurvivalCatalog.MAZE_WALL_HALF
    val minCx = floor((camX - centerX / worldScale) / cell).toInt() - 1
    val maxCx = floor((camX + (size.width - centerX) / worldScale) / cell).toInt() + 1
    val minCy = floor((camY - centerY / worldScale) / cell).toInt() - 1
    val maxCy = floor((camY + (size.height - centerY) / worldScale) / cell).toInt() + 1

    val shadowColor = Color.Black.copy(alpha = 0.36f)
    val wallFront = Color(0xFF27213AL)
    val wallTop = Color(0xFF4B3F6BL)
    val wallBevel = Color(0xFF705E96L)
    val seamColor = Color(0xFF1D172DL).copy(alpha = 0.72f)

    val halfPx = half * worldScale
    val fullPx = halfPx * 2f
    val capLift = (14f * worldScale).coerceAtLeast(6f)

    for (cy in minCy..maxCy) {
        for (cx in minCx..maxCx) {
            if (!SurvivalCatalog.isLabyrinthWallCell(cx, cy, worldSeed)) continue
            val sx = centerX + (cx * cell - camX) * worldScale
            val sy = centerY + (cy * cell - camY) * worldScale
            val left = sx - halfPx
            val top = sy - halfPx

            // Soft cast shadow onto dungeon floor
            drawRoundRect(
                color = shadowColor,
                topLeft = Offset(left + 6f * worldScale, top + 8f * worldScale),
                size = Size(fullPx, fullPx),
                cornerRadius = CornerRadius(6f),
            )
            // Shaded lower stone masonry front face
            drawRoundRect(
                color = wallFront,
                topLeft = Offset(left, top),
                size = Size(fullPx, fullPx),
                cornerRadius = CornerRadius(5f),
            )
            // Raised 2.5D stone top cap
            val capH = (fullPx - capLift).coerceAtLeast(fullPx * 0.65f)
            drawRoundRect(
                color = wallTop,
                topLeft = Offset(left + 2f, top - capLift * 0.35f),
                size = Size(fullPx - 4f, capH),
                cornerRadius = CornerRadius(4f),
            )
            // Top stone bevel highlight + brick seam lines
            drawRect(
                color = wallBevel,
                topLeft = Offset(left + 4f, top - capLift * 0.35f + 2f),
                size = Size((fullPx - 8f).coerceAtLeast(2f), (3.5f * worldScale).coerceAtLeast(2f)),
            )
            drawLine(
                color = seamColor,
                start = Offset(left + 3f, top - capLift * 0.35f + capH * 0.5f),
                end = Offset(left + fullPx - 3f, top - capLift * 0.35f + capH * 0.5f),
                strokeWidth = 1.5f,
            )
            drawLine(
                color = seamColor,
                start = Offset(sx, top - capLift * 0.35f + 2f),
                end = Offset(sx, top - capLift * 0.35f + capH * 0.5f),
                strokeWidth = 1.5f,
            )
            drawRoundRect(
                color = seamColor,
                topLeft = Offset(left, top),
                size = Size(fullPx, fullPx),
                cornerRadius = CornerRadius(5f),
                style = Stroke(width = 2f),
            )
        }
    }
}

private fun DrawScope.drawPickup(
    center: Offset,
    pickupId: Int,
    kind: SurvivalPickupKind,
    worldScale: Float,
    elapsedSec: Float,
    sprite: Bitmap?,
) {
    val phase = elapsedSec * 5.2f + (pickupId % 17) * 0.55f
    val pulse = 1f + 0.09f * sin(phase)
    val bobY = -abs(sin(phase * 0.7f)) * 4.5f * worldScale
    val drawCenter = Offset(center.x, center.y + bobY)
    if (sprite != null) {
        val (sizeWorld, glowColor) = when (kind) {
            SurvivalPickupKind.XpGem -> 20f to Color(Palette.Info)
            SurvivalPickupKind.LargeXpGem -> 30f to Color(Palette.Primary)
            SurvivalPickupKind.Coin -> 22f to Color(Palette.Accent)
            SurvivalPickupKind.Heart -> 26f to Color(Palette.HeartTint)
            SurvivalPickupKind.Magnet -> 28f to Color(Palette.Secondary)
            SurvivalPickupKind.Chest -> 38f to Color(Palette.Accent)
        }
        val targetH = sizeWorld * worldScale * pulse
        drawCircle(
            color = glowColor.copy(alpha = 0.24f),
            radius = targetH * 0.56f,
            center = drawCenter,
        )
        drawBitmapCentered(
            bitmap = sprite,
            center = drawCenter,
            targetHeightPx = targetH,
            flipX = false,
            alpha = 1f,
        )
        return
    }
    when (kind) {
        SurvivalPickupKind.XpGem -> {
            val r = 7f * worldScale * pulse
            drawDiamond(center, r, Color(Palette.Info))
        }
        SurvivalPickupKind.LargeXpGem -> {
            val r = 11f * worldScale * pulse
            drawDiamond(center, r, Color(Palette.Primary))
        }
        SurvivalPickupKind.Coin -> {
            val r = 8f * worldScale
            drawCircle(Color(Palette.Accent), radius = r, center = center)
            drawCircle(Color(Palette.OnAccent), radius = r, center = center, style = Stroke(1.5f))
        }
        SurvivalPickupKind.Heart -> {
            val r = 9f * worldScale * pulse
            drawCircle(Color(Palette.HeartTint), radius = r, center = center)
            drawCircle(Color.White.copy(alpha = 0.7f), radius = r * 0.35f, center = Offset(center.x - r * 0.25f, center.y - r * 0.25f))
        }
        SurvivalPickupKind.Magnet -> {
            val r = 10f * worldScale * pulse
            drawCircle(Color(Palette.Secondary), radius = r, center = center, style = Stroke(width = 3.5f))
            drawCircle(Color(Palette.Info), radius = r * 0.45f, center = center)
        }
        SurvivalPickupKind.Chest -> {
            val w = 24f * worldScale * pulse
            val h = 18f * worldScale * pulse
            drawRoundRect(
                color = Color(Palette.Accent),
                topLeft = Offset(center.x - w * 0.5f, center.y - h * 0.5f),
                size = Size(w, h),
                cornerRadius = CornerRadius(4f),
            )
            drawRoundRect(
                color = Color(Palette.OnAccent),
                topLeft = Offset(center.x - w * 0.5f, center.y - h * 0.5f),
                size = Size(w, h),
                cornerRadius = CornerRadius(4f),
                style = Stroke(width = 2.5f),
            )
        }
    }
}

private fun DrawScope.drawDiamond(center: Offset, radius: Float, color: Color) {
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + radius * 0.78f, center.y)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - radius * 0.78f, center.y)
        close()
    }
    drawPath(path, color = color)
    drawPath(path, color = Color.White.copy(alpha = 0.55f), style = Stroke(width = 1.5f))
}

internal data class HeroAnimPose(
    val bobPx: Float,
    val scaleX: Float,
    val scaleY: Float,
    val rotationDeg: Float,
    val shadowScale: Float,
)

internal fun heroAnimationPose(
    isMoving: Boolean,
    walkCycleSec: Float,
    worldScale: Float,
): HeroAnimPose {
    // Keep the heroine upright without tilt or rubbery squash/stretch;
    // only apply a subtle vertical footstep lift while walking.
    val step = if (isMoving) abs(sin(walkCycleSec * 10f)) else 0f
    val bobPx = step * 2.4f * worldScale
    val shadowScale = (1f - step * 0.08f).coerceIn(0.88f, 1f)
    return HeroAnimPose(
        bobPx = bobPx,
        scaleX = 1f,
        scaleY = 1f,
        rotationDeg = 0f,
        shadowScale = shadowScale,
    )
}

private data class EnemyAnimPose(
    val offsetXPx: Float,
    val offsetYPx: Float,
    val scaleX: Float,
    val scaleY: Float,
    val rotationDeg: Float,
    val shadowScale: Float,
)

private fun enemyAnimationPose(
    enemy: SurvivalEnemyView,
    elapsedSec: Float,
    worldScale: Float,
    hasMultiFrame: Boolean = false,
): EnemyAnimPose {
    val phase = elapsedSec * (if (enemy.slowed) 4.2f else 8.5f) + (enemy.id % 19) * 0.63f
    var offsetX = 0f
    var offsetY = 0f
    var sx = 1f
    var sy = 1f
    var rot = 0f
    var shadow = 1f

    if (hasMultiFrame) {
        // Multi-frame sprites carry their own drawn motion: keep clean aspect
        // ratio (no ugly squash/stretch deformation), adding only subtle hover
        // altitude for flying spirits.
        when (enemy.kind) {
            SurvivalEnemyKind.Bat,
            SurvivalEnemyKind.Moth,
            SurvivalEnemyKind.Ghost,
            SurvivalEnemyKind.Wisp,
            SurvivalEnemyKind.Grimoire,
            SurvivalEnemyKind.Frostling,
            -> {
                val hover = sin(phase * 0.65f)
                offsetY = (-4.0f + hover * 3.0f) * worldScale
                shadow = 0.88f + hover * 0.08f
            }
            else -> Unit
        }
    } else {
        when (enemy.kind) {
            SurvivalEnemyKind.Bat,
            SurvivalEnemyKind.Moth,
            SurvivalEnemyKind.Ghost,
            SurvivalEnemyKind.Wisp,
            SurvivalEnemyKind.Grimoire,
            SurvivalEnemyKind.Frostling,
            -> {
                val hover = sin(phase * 0.72f)
                offsetY = (-4.5f + hover * 3.5f) * worldScale
                shadow = 0.88f + hover * 0.08f
            }
            else -> {
                val hop = abs(sin(phase * 0.75f))
                offsetY = -hop * 2.5f * worldScale
                shadow = 1f - hop * 0.10f
            }
        }
    }

    // Armed PuffBomb shakes right before exploding
    if (enemy.telegraphArmed && !enemy.isBoss) {
        offsetX += sin(elapsedSec * 60f) * 3.5f * worldScale
    }

    // Stunned wobble
    if (enemy.stunned) {
        offsetX += sin(elapsedSec * 42f + enemy.id) * 2.2f * worldScale
    }

    return EnemyAnimPose(offsetX, offsetY, sx, sy, rot, shadow.coerceIn(0.65f, 1.15f))
}

private fun DrawScope.drawBitmapCentered(
    bitmap: Bitmap,
    center: Offset,
    targetHeightPx: Float,
    flipX: Boolean,
    alpha: Float,
) {
    drawBitmapAnimated(
        bitmap = bitmap,
        center = center,
        targetHeightPx = targetHeightPx,
        flipX = flipX,
        scaleX = 1f,
        scaleY = 1f,
        rotationDeg = 0f,
        alpha = alpha,
    )
}

private fun DrawScope.drawBitmapAnimated(
    bitmap: Bitmap,
    center: Offset,
    targetHeightPx: Float,
    flipX: Boolean,
    scaleX: Float,
    scaleY: Float,
    rotationDeg: Float,
    alpha: Float,
) {
    if (bitmap.height <= 0 || bitmap.width <= 0) return
    val aspect = bitmap.width.toFloat() / bitmap.height.toFloat()
    val drawH = targetHeightPx.roundToInt().coerceAtLeast(16)
    val drawW = (targetHeightPx * aspect).roundToInt().coerceAtLeast(16)
    val dstOffset = IntOffset(
        (center.x - drawW * 0.5f).roundToInt(),
        (center.y - drawH * 0.5f).roundToInt(),
    )
    val dstSize = IntSize(drawW, drawH)
    val finalScaleX = if (flipX) -scaleX else scaleX
    rotate(degrees = rotationDeg, pivot = center) {
        scale(scaleX = finalScaleX, scaleY = scaleY, pivot = center) {
            drawImage(
                image = bitmap.asImageBitmap(),
                dstOffset = dstOffset,
                dstSize = dstSize,
                alpha = alpha,
            )
        }
    }
}
