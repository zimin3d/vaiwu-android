package su.neit.vaiwu.party

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import su.neit.vaiwu.Palette
import su.neit.vaiwu.combat.elementColorArgb
import su.neit.vaiwu.loadAssetBitmap
import su.neit.vaiwu.resolveSpriteFrames
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Side-view 60-FPS Compose Canvas for KonoSuba-style ATB Party Battles.
 *
 * Left side: enemy wave / boss (tap any enemy to target).
 * Right side: 3 active frontline heroines facing left with ATB/buff indicators.
 * Overlay: floating WEAK!/damage/heal numbers and dramatic anime Ultimate cut-in banner.
 */
@Composable
fun PartyBattleCanvas(
    snapshot: PartyBattleSnapshot,
    onSelectEnemy: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val bitmaps = remember { mutableStateMapOf<String, Bitmap>() }
    val currentSnapshot by rememberUpdatedState(snapshot)
    val currentOnSelect by rememberUpdatedState(onSelectEnemy)

    val enemyFramesByKind = remember(snapshot.stage) {
        val available = runCatching { context.assets.list("")?.toSet().orEmpty() }.getOrDefault(emptySet())
        snapshot.enemies.map { it.kind }.distinct().associateWith { kind ->
            val base = kind.assetFile.removeSuffix(".png")
            resolveSpriteFrames(base, available).ifEmpty { listOf(kind.assetFile) }
        }
    }

    val assetNames = remember(snapshot.stage, snapshot.frontline, snapshot.enemies) {
        buildList {
            add(snapshot.stage.floorAsset)
            snapshot.frontline.forEach {
                add("sprite_${it.slug}_idle.png")
                add("sprite_${it.slug}_happy.png")
                add("sprite_${it.slug}_dead.png")
            }
            snapshot.enemies.forEach { e ->
                val frames = enemyFramesByKind[e.kind].orEmpty()
                if (frames.isNotEmpty()) addAll(frames) else add(e.kind.assetFile)
            }
        }.distinct()
    }

    LaunchedEffect(assetNames) {
        for (name in assetNames) {
            if (bitmaps.containsKey(name)) continue
            val decoded = withContext(Dispatchers.IO) { loadAssetBitmap(context.applicationContext, name) }
            if (decoded != null) bitmaps[name] = decoded
        }
    }

    val textPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures { pos ->
                    val snap = currentSnapshot
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val hit = snap.enemies.minByOrNull { e ->
                        val c = enemySlotCenter(e.slotIndex, snap.enemies.size, w, h)
                        val dx = pos.x - c.x
                        val dy = pos.y - c.y
                        dx * dx + dy * dy
                    }
                    if (hit != null) {
                        val c = enemySlotCenter(hit.slotIndex, snap.enemies.size, w, h)
                        val dx = pos.x - c.x
                        val dy = pos.y - c.y
                        val maxR = minOf(w, h) * 0.24f
                        if (dx * dx + dy * dy <= maxR * maxR) {
                            currentOnSelect(hit.id)
                        }
                    }
                }
            },
    ) {
        val w = size.width
        val h = size.height
        val shakeX = if (snapshot.screenShake > 0.01f) sin(snapshot.elapsedSec * 65f) * snapshot.screenShake * 10f else 0f
        val shakeY = if (snapshot.screenShake > 0.01f) sin(snapshot.elapsedSec * 52f + 1.2f) * snapshot.screenShake * 6f else 0f

        // 1. Full widescreen anime JRPG stage backdrop (center-crop cover)
        val bgImg = bitmaps[snapshot.stage.floorAsset]?.asImageBitmap()
        if (bgImg != null && bgImg.width > 0 && bgImg.height > 0) {
            val scale = maxOf(w / bgImg.width.toFloat(), h / bgImg.height.toFloat())
            val drawW = (bgImg.width * scale).roundToInt()
            val drawH = (bgImg.height * scale).roundToInt()
            val offsetX = ((w - drawW) * 0.5f + shakeX * 0.35f).roundToInt()
            val offsetY = ((h - drawH) * 0.5f + shakeY * 0.35f).roundToInt()
            drawImage(
                image = bgImg,
                dstOffset = IntOffset(offsetX, offsetY),
                dstSize = IntSize(drawW, drawH),
            )
            // Subtle readability vignette at top & bottom edges
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0x550C0818L), Color.Transparent, Color(0x660C0818L)),
                    startY = 0f,
                    endY = h,
                ),
                topLeft = Offset.Zero,
                size = Size(w, h),
            )
        } else {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF141028L), Color(0xFF281F47L)),
                    startY = 0f,
                    endY = h,
                ),
                topLeft = Offset.Zero,
                size = Size(w, h),
            )
        }
            topLeft = Offset(0f, horizonY),
            size = Size(w, h * 0.14f),
        )

        // 2. Enemies on the left side
        val unitH = (minOf(w, h) * 0.26f).coerceIn(72f, 148f)
        for (enemy in snapshot.enemies.sortedBy { it.slotIndex }) {
            val basePos = enemySlotCenter(enemy.slotIndex, snapshot.enemies.size, w, h)
            val lungeX = if (enemy.attackAnim > 0f) sin((enemy.attackAnim / 0.28f) * PI).toFloat() * w * 0.06f else 0f
            val pos = Offset(basePos.x + lungeX + shakeX, basePos.y + shakeY)
            val spriteH = if (enemy.isBoss) unitH * 1.48f else unitH * 1.02f

            // Ground shadow
            drawOval(
                color = Color.Black.copy(alpha = 0.36f),
                topLeft = Offset(pos.x - spriteH * 0.36f, pos.y + spriteH * 0.36f),
                size = Size(spriteH * 0.72f, spriteH * 0.20f),
            )

            // Target reticle under selected enemy
            if (enemy.id == snapshot.selectedEnemyId) {
                val pulse = 1f + 0.08f * sin(snapshot.elapsedSec * 7f)
                drawOval(
                    color = Color(Palette.Warning).copy(alpha = 0.85f),
                    topLeft = Offset(pos.x - spriteH * 0.42f * pulse, pos.y + spriteH * 0.30f),
                    size = Size(spriteH * 0.84f * pulse, spriteH * 0.28f),
                    style = Stroke(width = 3f),
                )
            }

            val frames = enemyFramesByKind[enemy.kind].orEmpty()
            val frameName = if (frames.isNotEmpty()) {
                frames[((snapshot.elapsedSec * 5.2f).toInt() + enemy.slotIndex) % frames.size]
            } else {
                enemy.kind.assetFile
            }
            val bmp = bitmaps[frameName] ?: bitmaps[enemy.kind.assetFile]
            if (bmp != null && bmp.height > 0) {
                val aspect = bmp.width.toFloat() / bmp.height.toFloat()
                val drawW = (spriteH * aspect).roundToInt().coerceAtLeast(32)
                val drawH = spriteH.roundToInt().coerceAtLeast(32)
                val bob = sin(snapshot.elapsedSec * 3.4f + enemy.slotIndex * 1.4f) * 4f
                // Flip enemies horizontally to face right toward heroines
                scale(scaleX = -1f, scaleY = 1f, pivot = pos) {
                    drawImage(
                        image = bmp.asImageBitmap(),
                        dstOffset = IntOffset((pos.x - drawW * 0.5f).roundToInt(), (pos.y - drawH * 0.5f + bob).roundToInt()),
                        dstSize = IntSize(drawW, drawH),
                        alpha = if (enemy.hitFlash) 0.55f else 1f,
                    )
                }
            }

            // Enemy HP & ATB mini-bars
            val barW = if (enemy.isBoss) spriteH * 0.95f else spriteH * 0.78f
            val barTop = pos.y - spriteH * 0.56f
            drawMiniBar(
                left = pos.x - barW * 0.5f,
                top = barTop,
                width = barW,
                height = 7f,
                fraction = if (snapshot.mode == PartyBattleMode.DamageArena) 1f else (enemy.hp.toFloat() / max(1, enemy.maxHp)),
                fillColor = Color(Palette.Danger),
            )
            drawMiniBar(
                left = pos.x - barW * 0.5f,
                top = barTop + 9f,
                width = barW,
                height = 4f,
                fraction = enemy.atb,
                fillColor = Color(Palette.Warning),
            )
        }

        // 3. Frontline 3 heroines on the right side (facing left)
        for (hero in snapshot.frontline.sortedBy { it.slotIndex }) {
            val basePos = heroSlotCenter(hero.slotIndex, w, h)
            val lungeX = if (hero.attackAnim > 0f) -sin((hero.attackAnim / 0.28f) * PI).toFloat() * w * 0.065f else 0f
            val pos = Offset(basePos.x + lungeX + shakeX, basePos.y + shakeY)
            val spriteH = unitH * 1.15f

            drawOval(
                color = Color.Black.copy(alpha = 0.36f),
                topLeft = Offset(pos.x - spriteH * 0.30f, pos.y + spriteH * 0.38f),
                size = Size(spriteH * 0.60f, spriteH * 0.18f),
            )

            // Ready-to-act golden ring under active heroine
            if (hero.alive && hero.slotIndex == snapshot.activeHeroSlot) {
                val pulse = 1f + 0.08f * sin(snapshot.elapsedSec * 8f)
                drawOval(
                    color = Color(Palette.Accent).copy(alpha = 0.90f),
                    topLeft = Offset(pos.x - spriteH * 0.36f * pulse, pos.y + spriteH * 0.32f),
                    size = Size(spriteH * 0.72f * pulse, spriteH * 0.24f),
                    style = Stroke(width = 3.5f),
                )
            }

            // Buff aura glow
            if (hero.alive && (hero.atkBuffSec > 0f || hero.defBuffSec > 0f)) {
                val auraColor = if (hero.atkBuffSec > 0f) Color(0xFFFFB86CL) else Color(0xFF63B8FFL)
                drawCircle(auraColor.copy(alpha = 0.16f), radius = spriteH * 0.44f, center = pos)
            }

            val heroAsset = when {
                !hero.alive -> "sprite_${hero.slug}_dead.png"
                hero.attackAnim > 0f -> "sprite_${hero.slug}_happy.png"
                else -> "sprite_${hero.slug}_idle.png"
            }
            val bmp = bitmaps[heroAsset] ?: bitmaps["sprite_${hero.slug}_idle.png"]
            if (bmp != null && bmp.height > 0) {
                val aspect = bmp.width.toFloat() / bmp.height.toFloat()
                val drawW = (spriteH * aspect).roundToInt().coerceAtLeast(32)
                val drawH = spriteH.roundToInt().coerceAtLeast(32)
                val bob = if (hero.alive) sin(snapshot.elapsedSec * 3.0f + hero.slotIndex * 1.2f) * 3f else 0f
                scale(scaleX = -1f, scaleY = 1f, pivot = pos) {
                    drawImage(
                        image = bmp.asImageBitmap(),
                        dstOffset = IntOffset((pos.x - drawW * 0.5f).roundToInt(), (pos.y - drawH * 0.5f + bob).roundToInt()),
                        dstSize = IntSize(drawW, drawH),
                        alpha = when {
                            !hero.alive -> 0.42f
                            hero.hitFlash -> 0.55f
                            else -> 1f
                        },
                    )
                }
            }
        }

        // 4. Floating damage / WEAK! / heal text
        for (ft in snapshot.floatTexts) {
            val anchor = if (ft.isHeroSide) {
                heroSlotCenter(ft.slotIndex, w, h)
            } else {
                enemySlotCenter(ft.slotIndex, snapshot.enemies.size.coerceAtLeast(1), w, h)
            }
            val fy = anchor.y - unitH * 0.42f - ft.progress * 52f
            val alpha = ((1f - ft.progress) * 255f).roundToInt().coerceIn(0, 255)
            textPaint.textSize = if (ft.isBig) 34f else 25f
            textPaint.color = android.graphics.Color.argb(alpha, 0, 0, 0)
            drawContext.canvas.nativeCanvas.drawText(ft.text, anchor.x + 2f, fy + 2f, textPaint)
            val rgb = ft.colorArgb.toInt() and 0x00FFFFFF
            textPaint.color = (alpha shl 24) or rgb
            drawContext.canvas.nativeCanvas.drawText(ft.text, anchor.x, fy, textPaint)
        }

        // 5. Dramatic Anime Ultimate Cut-In Banner
        val cutIn = snapshot.cutIn
        if (cutIn != null) {
            val elemColor = Color(elementColorArgb(cutIn.element))
            val bandH = h * 0.34f
            val bandTop = (h - bandH) * 0.5f
            drawRect(Color.Black.copy(alpha = 0.58f), Offset.Zero, Size(w, h))
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color(0xFF140D26L), elemColor.copy(alpha = 0.85f), Color(0xFF140D26L)),
                ),
                topLeft = Offset(0f, bandTop),
                size = Size(w, bandH),
            )
            drawRect(elemColor, Offset(0f, bandTop), Size(w, 4f))
            drawRect(elemColor, Offset(0f, bandTop + bandH - 4f), Size(w, 4f))

            val slide = (1f - (cutIn.progress * 4f).coerceAtMost(1f)) * w * 0.25f
            val portrait = bitmaps["sprite_${cutIn.slug}_happy.png"] ?: bitmaps["sprite_${cutIn.slug}_idle.png"]
            if (portrait != null && portrait.height > 0) {
                val ph = (bandH * 1.18f).roundToInt()
                val pw = (ph * (portrait.width.toFloat() / portrait.height.toFloat())).roundToInt()
                drawImage(
                    image = portrait.asImageBitmap(),
                    dstOffset = IntOffset((w * 0.16f - pw * 0.5f - slide).roundToInt(), (bandTop + bandH * 0.5f - ph * 0.5f).roundToInt()),
                    dstSize = IntSize(pw, ph),
                )
            }
            val cutInLabel = context.getString(cutIn.skillNameRes)
            textPaint.textSize = (bandH * 0.28f).coerceIn(30f, 56f)
            textPaint.color = android.graphics.Color.BLACK
            drawContext.canvas.nativeCanvas.drawText(cutInLabel, w * 0.58f + slide + 3f, bandTop + bandH * 0.58f + 3f, textPaint)
            textPaint.color = android.graphics.Color.WHITE
            drawContext.canvas.nativeCanvas.drawText(cutInLabel, w * 0.58f + slide, bandTop + bandH * 0.58f, textPaint)
        }
    }
}

private fun DrawScope.drawMiniBar(
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    fraction: Float,
    fillColor: Color,
) {
    drawRoundRect(
        color = Color(Palette.Background).copy(alpha = 0.85f),
        topLeft = Offset(left, top),
        size = Size(width, height),
        cornerRadius = CornerRadius(height * 0.5f),
    )
    drawRoundRect(
        color = fillColor,
        topLeft = Offset(left, top),
        size = Size(width * fraction.coerceIn(0f, 1f), height),
        cornerRadius = CornerRadius(height * 0.5f),
    )
}

private fun heroSlotCenter(slotIndex: Int, w: Float, h: Float): Offset = when (slotIndex) {
    0 -> Offset(w * 0.74f, h * 0.48f)
    1 -> Offset(w * 0.83f, h * 0.65f)
    else -> Offset(w * 0.72f, h * 0.81f)
}

private fun enemySlotCenter(slotIndex: Int, enemyCount: Int, w: Float, h: Float): Offset {
    if (enemyCount <= 1) return Offset(w * 0.27f, h * 0.64f)
    if (enemyCount == 2) {
        return when (slotIndex) {
            0 -> Offset(w * 0.24f, h * 0.54f)
            else -> Offset(w * 0.30f, h * 0.76f)
        }
    }
    return when (slotIndex) {
        0 -> Offset(w * 0.24f, h * 0.48f)
        1 -> Offset(w * 0.30f, h * 0.65f)
        else -> Offset(w * 0.22f, h * 0.81f)
    }
}
