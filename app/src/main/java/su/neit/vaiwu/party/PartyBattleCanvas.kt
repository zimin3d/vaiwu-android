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

    val availableAssets = remember {
        runCatching { context.assets.list("")?.toSet().orEmpty() }.getOrDefault(emptySet())
    }
    val enemyFramesByKind = remember(snapshot.stage) {
        snapshot.enemies.map { it.kind }.distinct().associateWith { kind ->
            val base = kind.assetFile.removeSuffix(".png")
            resolveSpriteFrames(base, availableAssets).ifEmpty { listOf(kind.assetFile) }
        }
    }
    val heroBattleIdleBySlug = remember(snapshot.frontline) {
        snapshot.frontline.map { it.slug }.distinct().associateWith { slug ->
            resolveSpriteFrames("sprite_${slug}_battle_idle", availableAssets)
        }
    }
    val heroBattleAttackBySlug = remember(snapshot.frontline) {
        snapshot.frontline.map { it.slug }.distinct().associateWith { slug ->
            resolveSpriteFrames("sprite_${slug}_battle_attack", availableAssets)
        }
    }

    val assetNames = remember(snapshot.stage, snapshot.frontline, snapshot.enemies) {
        buildList {
            add(snapshot.stage.floorAsset)
            snapshot.frontline.forEach {
                add("sprite_${it.slug}_idle.png")
                add("sprite_${it.slug}_happy.png")
                add("sprite_${it.slug}_dead.png")
                addAll(heroBattleIdleBySlug[it.slug].orEmpty())
                addAll(heroBattleAttackBySlug[it.slug].orEmpty())
            }
            snapshot.enemies.forEach { e ->
                val frames = enemyFramesByKind[e.kind].orEmpty()
                if (frames.isNotEmpty()) addAll(frames) else add(e.kind.assetFile)
            }
            PartyVfxKind.entries.forEach { add(it.assetFile) }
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
                    val tapGeom = computePartyStageGeometry(w, h)
                    val hit = snap.enemies.minByOrNull { e ->
                        val f = enemySlotFoot(e.slotIndex, snap.enemies.size, w, tapGeom)
                        val cy = f.y - tapGeom.unitH * 0.5f
                        val dx = pos.x - f.x
                        val dy = pos.y - cy
                        dx * dx + dy * dy
                    }
                    if (hit != null) {
                        val f = enemySlotFoot(hit.slotIndex, snap.enemies.size, w, tapGeom)
                        val cy = f.y - tapGeom.unitH * 0.5f
                        val dx = pos.x - f.x
                        val dy = pos.y - cy
                        val maxR = tapGeom.unitH * 0.95f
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

        // 1. Full widescreen anime JRPG stage backdrop (bottom-weighted cover so floor is always visible)
        val bgImg = bitmaps[snapshot.stage.floorAsset]?.asImageBitmap()
        val geom = computePartyStageGeometry(
            canvasW = w,
            canvasH = h,
            imgW = bgImg?.width ?: 960,
            imgH = bgImg?.height ?: 540,
        )
        if (bgImg != null && bgImg.width > 0 && bgImg.height > 0) {
            drawImage(
                image = bgImg,
                dstOffset = IntOffset((geom.bgLeft + shakeX * 0.35f).roundToInt(), (geom.bgTop + shakeY * 0.35f).roundToInt()),
                dstSize = IntSize(geom.bgW.roundToInt(), geom.bgH.roundToInt()),
            )
            // Subtle readability vignette at top & bottom edges
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0x550C0818L), Color.Transparent, Color(0x550C0818L)),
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

        // 2. Enemies on the left side (grounded on actual backdrop floor & sorted by depth Y)
        val unitH = geom.unitH
        for (enemy in snapshot.enemies.sortedBy { enemySlotFoot(it.slotIndex, snapshot.enemies.size, w, geom).y }) {
            val baseFoot = enemySlotFoot(enemy.slotIndex, snapshot.enemies.size, w, geom)
            val depthScale = enemySlotDepthScale(enemy.slotIndex, snapshot.enemies.size)
            val lungeX = if (enemy.attackAnim > 0f) sin((enemy.attackAnim / 0.28f) * PI).toFloat() * w * 0.06f else 0f
            val foot = Offset(baseFoot.x + lungeX + shakeX, baseFoot.y + shakeY)
            val spriteH = (if (enemy.isBoss) unitH * 1.38f else unitH * 0.96f) * depthScale

            // Grounded contact shadow right at the feet
            drawOval(
                color = Color.Black.copy(alpha = 0.42f),
                topLeft = Offset(foot.x - spriteH * 0.38f, foot.y - spriteH * 0.10f),
                size = Size(spriteH * 0.76f, spriteH * 0.20f),
            )

            // Target reticle under selected enemy
            if (enemy.id == snapshot.selectedEnemyId) {
                val pulse = 1f + 0.08f * sin(snapshot.elapsedSec * 7f)
                drawOval(
                    color = Color(Palette.Warning).copy(alpha = 0.88f),
                    topLeft = Offset(foot.x - spriteH * 0.44f * pulse, foot.y - spriteH * 0.13f * pulse),
                    size = Size(spriteH * 0.88f * pulse, spriteH * 0.26f * pulse),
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
                val bob = sin(snapshot.elapsedSec * 3.4f + enemy.slotIndex * 1.4f) * 3f
                // Flip enemies horizontally to face right toward heroines, anchored at feet
                scale(scaleX = -1f, scaleY = 1f, pivot = Offset(foot.x, foot.y - drawH * 0.5f)) {
                    drawImage(
                        image = bmp.asImageBitmap(),
                        dstOffset = IntOffset((foot.x - drawW * 0.5f).roundToInt(), (foot.y - drawH + bob).roundToInt()),
                        dstSize = IntSize(drawW, drawH),
                        alpha = if (enemy.hitFlash) 0.55f else 1f,
                    )
                }
            }

            // Enemy HP & ATB mini-bars above head
            val barW = if (enemy.isBoss) spriteH * 0.92f else spriteH * 0.78f
            val barTop = foot.y - spriteH - 16f
            drawMiniBar(
                left = foot.x - barW * 0.5f,
                top = barTop,
                width = barW,
                height = 7f,
                fraction = if (snapshot.mode == PartyBattleMode.DamageArena) 1f else (enemy.hp.toFloat() / max(1, enemy.maxHp)),
                fillColor = Color(Palette.Danger),
            )
            drawMiniBar(
                left = foot.x - barW * 0.5f,
                top = barTop + 9f,
                width = barW,
                height = 4f,
                fraction = enemy.atb,
                fillColor = Color(Palette.Warning),
            )
        }

        // 3. Frontline 3 heroines on the right side (grounded by feet & sorted by depth Y)
        for (hero in snapshot.frontline.sortedBy { heroSlotFoot(it.slotIndex, w, geom).y }) {
            val baseFoot = heroSlotFoot(hero.slotIndex, w, geom)
            val depthScale = heroSlotDepthScale(hero.slotIndex)
            val attackProgress = if (hero.attackAnim > 0f) {
                (1f - hero.attackAnim / PartyBattleEngine.HERO_ATTACK_ANIM_SEC).coerceIn(0f, 1f)
            } else {
                0f
            }
            val lungeX = if (hero.attackAnim > 0f) -sin(attackProgress * PI).toFloat() * w * 0.065f else 0f
            val foot = Offset(baseFoot.x + lungeX + shakeX, baseFoot.y + shakeY)
            val spriteH = unitH * 1.08f * depthScale

            // Grounded contact shadow right at the feet
            drawOval(
                color = Color.Black.copy(alpha = 0.42f),
                topLeft = Offset(foot.x - spriteH * 0.32f, foot.y - spriteH * 0.09f),
                size = Size(spriteH * 0.64f, spriteH * 0.18f),
            )

            // Ready-to-act golden ring under active heroine
            if (hero.alive && hero.slotIndex == snapshot.activeHeroSlot) {
                val pulse = 1f + 0.08f * sin(snapshot.elapsedSec * 8f)
                drawOval(
                    color = Color(Palette.Accent).copy(alpha = 0.92f),
                    topLeft = Offset(foot.x - spriteH * 0.38f * pulse, foot.y - spriteH * 0.12f * pulse),
                    size = Size(spriteH * 0.76f * pulse, spriteH * 0.24f * pulse),
                    style = Stroke(width = 3.5f),
                )
            }

            // Buff aura glow centered on heroine body
            if (hero.alive && (hero.atkBuffSec > 0f || hero.defBuffSec > 0f)) {
                val auraColor = if (hero.atkBuffSec > 0f) Color(0xFFFFB86CL) else Color(0xFF63B8FFL)
                drawCircle(auraColor.copy(alpha = 0.16f), radius = spriteH * 0.44f, center = Offset(foot.x, foot.y - spriteH * 0.48f))
            }

            val battleAttackFrames = heroBattleAttackBySlug[hero.slug].orEmpty()
            val battleIdleFrames = heroBattleIdleBySlug[hero.slug].orEmpty()
            val isMultiFrameAnim = hero.alive && (
                (hero.attackAnim > 0f && battleAttackFrames.isNotEmpty()) ||
                    (hero.attackAnim <= 0f && battleIdleFrames.isNotEmpty())
                )
            val heroAsset = when {
                !hero.alive -> "sprite_${hero.slug}_dead.png"
                hero.attackAnim > 0f && battleAttackFrames.isNotEmpty() -> {
                    val fIdx = (attackProgress * battleAttackFrames.size).toInt().coerceIn(0, battleAttackFrames.lastIndex)
                    battleAttackFrames[fIdx]
                }
                hero.attackAnim > 0f -> "sprite_${hero.slug}_happy.png"
                battleIdleFrames.isNotEmpty() -> {
                    val fIdx = ((snapshot.elapsedSec * 7.5f).toInt() + hero.slotIndex * 2) % battleIdleFrames.size
                    battleIdleFrames[fIdx]
                }
                else -> "sprite_${hero.slug}_idle.png"
            }
            val bmp = bitmaps[heroAsset] ?: bitmaps["sprite_${hero.slug}_idle.png"]
            if (bmp != null && bmp.height > 0) {
                val aspect = bmp.width.toFloat() / bmp.height.toFloat()
                // Multi-frame animation frames include ~15% motion margin around the character
                val effectiveH = if (isMultiFrameAnim) spriteH * 1.18f else spriteH
                val footPadY = if (isMultiFrameAnim) effectiveH * 0.055f else 0f
                val drawW = (effectiveH * aspect).roundToInt().coerceAtLeast(32)
                val drawH = effectiveH.roundToInt().coerceAtLeast(32)
                val bob = if (hero.alive && !isMultiFrameAnim) sin(snapshot.elapsedSec * 3.0f + hero.slotIndex * 1.2f) * 2.5f else 0f
                scale(scaleX = -1f, scaleY = 1f, pivot = Offset(foot.x, foot.y - drawH * 0.5f)) {
                    drawImage(
                        image = bmp.asImageBitmap(),
                        dstOffset = IntOffset((foot.x - drawW * 0.5f).roundToInt(), (foot.y - drawH + footPadY + bob).roundToInt()),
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

        // 3b. Animated Skill VFX Overlays
        for (vfx in snapshot.vfxList) {
            val vfxBmp = bitmaps[vfx.kind.assetFile]?.asImageBitmap() ?: continue
            val anchor = if (vfx.isAoe) {
                val midY = (geom.floorBackY + geom.floorFrontY) * 0.5f - unitH * 0.45f
                if (vfx.isHeroSide) Offset(w * 0.74f, midY) else Offset(w * 0.25f, midY)
            } else {
                val f = if (vfx.isHeroSide) {
                    heroSlotFoot(vfx.slotIndex, w, geom)
                } else {
                    enemySlotFoot(vfx.slotIndex, snapshot.enemies.size.coerceAtLeast(1), w, geom)
                }
                Offset(f.x, f.y - unitH * 0.52f)
            }
            val baseSize = when {
                vfx.isUltimate -> unitH * 2.2f
                vfx.isAoe -> unitH * 1.85f
                else -> unitH * 1.30f
            }
            val expand = 0.65f + vfx.progress * 0.65f
            val drawSz = (baseSize * expand).roundToInt().coerceAtLeast(48)
            val alpha = (1f - vfx.progress * vfx.progress).coerceIn(0f, 1f)
            drawImage(
                image = vfxBmp,
                dstOffset = IntOffset((anchor.x - drawSz * 0.5f).roundToInt(), (anchor.y - drawSz * 0.5f).roundToInt()),
                dstSize = IntSize(drawSz, drawSz),
                alpha = alpha,
            )
        }

        // 4. Floating damage / WEAK! / heal text
        for (ft in snapshot.floatTexts) {
            val foot = if (ft.isHeroSide) {
                heroSlotFoot(ft.slotIndex, w, geom)
            } else {
                enemySlotFoot(ft.slotIndex, snapshot.enemies.size.coerceAtLeast(1), w, geom)
            }
            val fy = foot.y - unitH * 0.95f - ft.progress * 52f
            val alpha = ((1f - ft.progress) * 255f).roundToInt().coerceIn(0, 255)
            textPaint.textSize = if (ft.isBig) 34f else 25f
            textPaint.color = android.graphics.Color.argb(alpha, 0, 0, 0)
            drawContext.canvas.nativeCanvas.drawText(ft.text, foot.x + 2f, fy + 2f, textPaint)
            val rgb = ft.colorArgb.toInt() and 0x00FFFFFF
            textPaint.color = (alpha shl 24) or rgb
            drawContext.canvas.nativeCanvas.drawText(ft.text, foot.x, fy, textPaint)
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

/**
 * Single-source-of-truth backdrop & ground-plane geometry for [PartyBattleCanvas].
 * Anchors the widescreen stage backdrop toward the bottom edge so the battleground
 * floor is always visible in both portrait and landscape orientations.
 */
internal data class PartyStageGeometry(
    val bgLeft: Float,
    val bgTop: Float,
    val bgW: Float,
    val bgH: Float,
    val floorBackY: Float,
    val floorFrontY: Float,
    val unitH: Float,
)

internal fun computePartyStageGeometry(
    canvasW: Float,
    canvasH: Float,
    imgW: Int = 960,
    imgH: Int = 540,
): PartyStageGeometry {
    val w = canvasW.coerceAtLeast(1f)
    val h = canvasH.coerceAtLeast(1f)
    val iw = imgW.coerceAtLeast(1).toFloat()
    val ih = imgH.coerceAtLeast(1).toFloat()
    val scale = maxOf(w / iw, h / ih)
    val bgW = iw * scale
    val bgH = ih * scale
    val bgLeft = (w - bgW) * 0.5f
    // Bottom-weighted vertical crop: keeps the lower floor plane visible even in wide landscape
    val bgTop = (h - bgH) * 0.88f

    // In all 3 battle backdrops, the walkable battleground spans ~70%..95% of bgH
    val floorBackY = (bgTop + bgH * 0.72f).coerceIn(h * 0.60f, h * 0.78f)
    val floorFrontY = (bgTop + bgH * 0.94f).coerceIn(max(floorBackY + h * 0.14f, h * 0.84f), h * 0.96f)
    val isLandscape = w > h
    val unitH = if (isLandscape) {
        minOf(h * 0.44f, w * 0.20f).coerceAtLeast(96f)
    } else {
        minOf(h * 0.34f, w * 0.28f).coerceAtLeast(96f)
    }
    return PartyStageGeometry(
        bgLeft = bgLeft,
        bgTop = bgTop,
        bgW = bgW,
        bgH = bgH,
        floorBackY = floorBackY,
        floorFrontY = floorFrontY,
        unitH = unitH,
    )
}

internal fun heroSlotFoot(slotIndex: Int, w: Float, geom: PartyStageGeometry): Offset {
    val span = geom.floorFrontY - geom.floorBackY
    return when (slotIndex) {
        0 -> Offset(w * 0.67f, geom.floorBackY + span * 0.15f)
        1 -> Offset(w * 0.83f, geom.floorBackY + span * 0.55f)
        else -> Offset(w * 0.70f, geom.floorBackY + span * 0.96f)
    }
}

private fun heroSlotDepthScale(slotIndex: Int): Float = when (slotIndex) {
    0 -> 0.90f
    1 -> 1.00f
    else -> 1.10f
}

internal fun enemySlotFoot(slotIndex: Int, enemyCount: Int, w: Float, geom: PartyStageGeometry): Offset {
    val span = geom.floorFrontY - geom.floorBackY
    if (enemyCount <= 1) return Offset(w * 0.25f, geom.floorBackY + span * 0.72f)
    if (enemyCount == 2) {
        return when (slotIndex) {
            0 -> Offset(w * 0.21f, geom.floorBackY + span * 0.22f)
            else -> Offset(w * 0.30f, geom.floorBackY + span * 0.86f)
        }
    }
    return when (slotIndex) {
        0 -> Offset(w * 0.19f, geom.floorBackY + span * 0.15f)
        1 -> Offset(w * 0.31f, geom.floorBackY + span * 0.55f)
        else -> Offset(w * 0.22f, geom.floorBackY + span * 0.96f)
    }
}

private fun enemySlotDepthScale(slotIndex: Int, enemyCount: Int): Float {
    if (enemyCount <= 1) return 1.12f
    if (enemyCount == 2) return if (slotIndex == 0) 0.92f else 1.06f
    return when (slotIndex) {
        0 -> 0.90f
        1 -> 1.00f
        else -> 1.10f
    }
}
