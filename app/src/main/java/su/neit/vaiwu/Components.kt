package su.neit.vaiwu

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Default percentage scale and RPG bar ceiling for stat meters. */
private const val STAT_PERCENT_SCALE = 100f
private const val RPG_STAT_BAR_MAX = 50f

/** Status chip backdrop and border opacities over the dark surface palette. */
private const val STATUS_CHIP_BG_ALPHA = 0.16f
private const val STATUS_CHIP_BORDER_ALPHA = 0.45f
private val CHIP_HORIZONTAL_PADDING = 10.dp
private val COIN_DOT_SIZE = 12.dp
private val COIN_DOT_GAP = 6.dp

/**
 * Adds a subtle tactile scale-down (`0.97x`) while pressed without shifting layout bounds.
 * Automatically disabled when system reduced-motion is active.
 */
internal fun Modifier.pressScale(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
): Modifier = composed {
    val reducedMotion = LocalReducedMotion.current
    val pressed by interactionSource.collectIsPressedAsState()
    val target = if (pressed && enabled && !reducedMotion) VaiwuMotion.PressScale else 1f
    val scale by animateFloatAsState(
        targetValue = target,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            tween(durationMillis = VaiwuMotion.PressDurationMs, easing = VaiwuMotion.EaseOut)
        },
        label = "press-scale",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Shared UI components from `docs/ui-spec.md` (section 4). Screens compose
 * these instead of re-styling Material widgets by hand.
 */

/**
 * Tactile JRPG / tamagotchi 3D button surface: soft vertical gradient cap,
 * subtle top sheen highlight, gradient rim border, and a bottom 3D lip that
 * physically compresses when pressed (respecting [LocalReducedMotion]).
 */
@Composable
internal fun TactileButtonSurface(
    onClick: () -> Unit,
    topColor: Color,
    bottomColor: Color,
    lipColor: Color,
    borderTopColor: Color,
    borderBottomColor: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    lipDepth: Dp = 3.dp,
    shape: Shape = RoundedCornerShape(VaiwuRadius.field),
    contentPadding: PaddingValues = PaddingValues(horizontal = VaiwuSpacing.large, vertical = VaiwuSpacing.small),
    content: @Composable BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = LocalReducedMotion.current
    val effectiveDepth = if (enabled) lipDepth else 1.dp
    val pressOffset by animateDpAsState(
        targetValue = if (pressed && enabled) effectiveDepth else 0.dp,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 80, easing = VaiwuMotion.EaseOut),
        label = "tactile-press",
    )

    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.48f)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        // 3D bottom lip base
        Box(
            modifier = Modifier
                .matchParentSize()
                .padding(top = effectiveDepth)
                .clip(shape)
                .background(lipColor),
        )
        // Raised glossy cap that slides down into the lip when pressed
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = effectiveDepth)
                .offset(y = pressOffset)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(topColor, bottomColor)))
                .border(
                    width = 1.25.dp,
                    brush = Brush.verticalGradient(listOf(borderTopColor, borderBottomColor)),
                    shape = shape,
                )
                .drawWithContent {
                    drawContent()
                    // Soft top specular highlight line
                    drawLine(
                        color = Color.White.copy(alpha = if (enabled) 0.24f else 0.08f),
                        start = Offset(size.width * 0.08f, 2f),
                        end = Offset(size.width * 0.92f, 2f),
                        strokeWidth = 2f,
                    )
                }
                .padding(contentPadding),
            contentAlignment = Alignment.Center,
            content = content,
        )
    }
}

/** Recessed dark-violet icon medallion used inside JRPG care & navigation buttons. */
@Composable
internal fun IconMedallion(
    iconRes: Int,
    modifier: Modifier = Modifier,
    containerSize: Dp = 44.dp,
    iconSize: Dp = 34.dp,
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .size(containerSize)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(Palette.Background).copy(alpha = 0.72f),
                        Color(Palette.PrimaryContainer).copy(alpha = 0.45f),
                    ),
                ),
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color(Palette.Primary).copy(alpha = 0.42f),
                        Color(Palette.OutlineMuted).copy(alpha = 0.30f),
                    ),
                ),
                shape = shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(iconRes),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(iconSize),
        )
    }
}

/** High-emphasis tactile JRPG action button meeting the minimum primary touch height. */
@Composable
fun VaiwuPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    TactileButtonSurface(
        onClick = onClick,
        topColor = Color(Palette.PrimaryLight),
        bottomColor = Color(Palette.Primary),
        lipColor = Color(Palette.PrimaryShadow),
        borderTopColor = Color.White.copy(alpha = 0.65f),
        borderBottomColor = Color(Palette.PrimaryShadow),
        modifier = modifier.heightIn(min = VaiwuSizes.primaryButtonHeight),
        enabled = enabled,
        lipDepth = 3.5.dp,
        shape = RoundedCornerShape(VaiwuRadius.field),
        contentPadding = PaddingValues(horizontal = VaiwuSpacing.large, vertical = VaiwuSpacing.medium),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = Color(Palette.OnPrimary),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Medium-emphasis tactile velvet-indigo action button for secondary actions. */
@Composable
fun VaiwuSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    TactileButtonSurface(
        onClick = onClick,
        topColor = Color(Palette.SurfaceVariant),
        bottomColor = Color(Palette.Surface),
        lipColor = Color(Palette.SurfaceShadow),
        borderTopColor = Color(Palette.Primary).copy(alpha = 0.55f),
        borderBottomColor = Color(Palette.OutlineMuted),
        modifier = modifier.heightIn(min = VaiwuSizes.secondaryButtonHeight),
        enabled = enabled,
        lipDepth = 3.dp,
        shape = RoundedCornerShape(VaiwuRadius.field),
        contentPadding = PaddingValues(horizontal = VaiwuSpacing.large, vertical = VaiwuSpacing.small),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = Color(Palette.TextPrimary),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Resolves a semantic [StatTone] to its theme color (danger/warning/healthy). */
@Composable
fun toneColor(tone: StatTone): Color = when (tone) {
    StatTone.Danger -> MaterialTheme.colorScheme.error
    StatTone.Warning -> VaiwuColors.warning
    StatTone.Healthy -> MaterialTheme.colorScheme.secondary
}

/**
 * A labelled stat row with a numeric value and a colour-coded bar. The
 * numeric value is required by the spec: the bar alone is not enough.
 */
@Composable
fun StatMeter(
    label: String,
    value: Float,
    modifier: Modifier = Modifier,
    max: Float = STAT_PERCENT_SCALE,
) {
    val safeMax = if (max <= 0f) STAT_PERCENT_SCALE else max
    val fraction = (value / safeMax).coerceIn(0f, 1f)
    val points = fraction * STAT_PERCENT_SCALE
    val color = toneColor(statTone(points))
    val reducedMotion = LocalReducedMotion.current
    val animated by animateFloatAsState(
        targetValue = fraction,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            tween(durationMillis = VaiwuMotion.BarDurationMs, easing = VaiwuMotion.EaseOut)
        },
        label = "stat-$label",
    )
    val description = stringResource(R.string.stat_a11y, label, points.toInt())

    Column(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = description
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = points.toInt().toString(),
                style = MaterialTheme.typography.labelMedium,
                color = color,
            )
        }
        Spacer(Modifier.height(VaiwuSpacing.xs))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(VaiwuSizes.statBarHeight)
                .clip(RoundedCornerShape(VaiwuSizes.statBarHeight / 2))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animated)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(VaiwuSizes.statBarHeight / 2))
                    .background(color),
            )
        }
    }
}

/**
 * Neutral progress row for RPG attributes (STR, VIT, AGI, MAG, LUCK).
 * Unlike [StatMeter], low starter values do not flash red Danger warnings.
 */
@Composable
fun RpgStatRow(
    label: String,
    value: Int,
    modifier: Modifier = Modifier,
    max: Float = RPG_STAT_BAR_MAX,
) {
    val safeMax = if (max <= 0f) RPG_STAT_BAR_MAX else max
    val fraction = (value / safeMax).coerceIn(0f, 1f)
    val reducedMotion = LocalReducedMotion.current
    val animated by animateFloatAsState(
        targetValue = fraction,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            tween(durationMillis = VaiwuMotion.BarDurationMs, easing = VaiwuMotion.EaseOut)
        },
        label = "rpg-stat-$label",
    )
    val description = stringResource(R.string.stat_a11y, label, value)
    val barColor = MaterialTheme.colorScheme.primary

    Column(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = description
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = barColor,
            )
        }
        Spacer(Modifier.height(VaiwuSpacing.xs))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(VaiwuSizes.statBarHeight)
                .clip(RoundedCornerShape(VaiwuSizes.statBarHeight / 2))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animated)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(VaiwuSizes.statBarHeight / 2))
                    .background(barColor),
            )
        }
    }
}

/** Compact pill badge tinted by [tone] for status flags like Sleeping or Sick. */
@Composable
fun StatusChip(
    text: String,
    tone: StatTone,
    modifier: Modifier = Modifier,
) {
    val color = toneColor(tone)
    val shape = RoundedCornerShape(VaiwuRadius.pill)
    Text(
        text = text,
        modifier = modifier
            .clip(shape)
            .background(color.copy(alpha = STATUS_CHIP_BG_ALPHA))
            .border(1.dp, color.copy(alpha = STATUS_CHIP_BORDER_ALPHA), shape)
            .padding(horizontal = CHIP_HORIZONTAL_PADDING, vertical = VaiwuSpacing.xs),
        color = color,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
    )
}

/** Pill displaying the player's current coin balance with an accent coin dot. */
@Composable
fun CoinChip(
    coins: Int,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(VaiwuRadius.pill)
    val description = stringResource(R.string.coins, coins)
    Row(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = CHIP_HORIZONTAL_PADDING, vertical = VaiwuSpacing.xs)
            .semantics(mergeDescendants = true) {
                contentDescription = description
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(COIN_DOT_SIZE)
                .clip(CircleShape)
                .background(VaiwuColors.accent),
        )
        Spacer(Modifier.width(COIN_DOT_GAP))
        Text(
            text = coins.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = VaiwuColors.accent,
            maxLines = 1,
        )
    }
}

/** Bordered surface card grouping related content under an optional [title]. */
@Composable
fun SectionCard(
    title: String?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium)
            .padding(VaiwuSpacing.cardPadding),
        verticalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
    ) {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        content()
    }
}

/** Centered placeholder message with an optional call-to-action button for empty lists. */
@Composable
fun EmptyState(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(VaiwuSpacing.sectionGap),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(VaiwuSpacing.medium),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            VaiwuSecondaryButton(text = actionLabel, onClick = onAction)
        }
    }
}

/**
 * A care action of the home screen: icon plus caption, at least 64 dp tall
 * so that both the tap target and the label stay comfortable at font scale 1.3
 * (UI-CMP-09).
 */
@Composable
fun CareActionButton(
    iconRes: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    TactileButtonSurface(
        onClick = onClick,
        topColor = Color(Palette.SurfaceElevated),
        bottomColor = Color(Palette.Surface),
        lipColor = Color(Palette.SurfaceShadow),
        borderTopColor = Color(Palette.Primary).copy(alpha = 0.50f),
        borderBottomColor = Color(Palette.OutlineMuted),
        modifier = modifier.heightIn(min = VaiwuSizes.minTouchTarget),
        enabled = enabled,
        lipDepth = 3.dp,
        shape = MaterialTheme.shapes.medium,
        contentPadding = PaddingValues(horizontal = VaiwuSpacing.medium, vertical = VaiwuSpacing.small),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
        ) {
            IconMedallion(
                iconRes = iconRes,
                containerSize = 38.dp,
                iconSize = 28.dp,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = Color(Palette.TextPrimary),
                textAlign = TextAlign.Start,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * Confirmation dialog for destructive actions. The confirm button names the
 * action ("Выйти", "Удалить"), not a neutral "ОК" (UI-CMP-11).
 */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
