package com.example.ui.settings

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.icons.VishIcons
import com.example.ui.theme.LocalIsAmoledBlack
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaSansFontFamily
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class ExpressiveBadgeStyle {
    SCALLOPED_COOKIE,
    CLOVER,
    STARBURST,
    SOFT_FLOWER,
    PEBBLE,
    SQUIRCLE
}

enum class ExpressiveIconMotion {
    GENTLE_SPIN,
    BREATHE_PULSE,
    PENDULUM_TILT,
    FLOAT_BOB
}

/**
 * Generates authentic Material 3 Expressive organic container silhouettes:
 * - [CLOVER]: Plump 4-leaf clover (exact 4-circle outer envelope with crisp rounded waists)
 * - [STARBURST]: Smooth 12-lobe wavy seal (Dock Customization / Codecs / Updates)
 * - [SCALLOPED_COOKIE]: Smooth 10-lobe scalloped seal (Player / Music Player)
 * - [SOFT_FLOWER]: Plump 8-petal flower (Audio / Gestures / Coffee)
 * - [PEBBLE]: Organic tilted oval pebble (About)
 * - [SQUIRCLE]: Superellipse squircle (Subtitles)
 */
class ExpressiveOrganicShape(
    private val style: ExpressiveBadgeStyle
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val baseR = min(w, h) * 0.5f
        val path = Path()

        val steps = 144
        for (i in 0..steps) {
            val theta = (2.0 * PI * i) / steps
            val ct = cos(theta)
            val st = sin(theta)

            val r = when (style) {
                ExpressiveBadgeStyle.CLOVER -> {
                    // Authentic plump 4-leaf clover via outer envelope of 4 corner circles
                    // placed at (±offset, ±offset) plus subtle waist fillet smoothing.
                    val offset = baseR * 0.355
                    val lobeR = baseR * 0.505
                    val dSq = 2.0 * offset * offset
                    var maxR = baseR * 0.62
                    val signs = arrayOf(
                        1.0 to 1.0,
                        -1.0 to 1.0,
                        -1.0 to -1.0,
                        1.0 to -1.0
                    )
                    for ((sx, sy) in signs) {
                        val dx = sx * offset
                        val dy = sy * offset
                        val proj = dx * ct + dy * st
                        val disc = proj * proj - (dSq - lobeR * lobeR)
                        if (disc > 0.0) {
                            val ray = proj + sqrt(disc)
                            if (ray > maxR) maxR = ray
                        }
                    }
                    // Soft roundness lift right at the 4 cardinal waist valleys so pinches feel organic
                    val cardinalPinch = abs(cos(2.0 * theta)).pow(6.0)
                    (maxR + baseR * 0.055 * cardinalPinch).toFloat()
                }
                ExpressiveBadgeStyle.STARBURST -> {
                    // 12-lobe smooth wavy seal (like Dock Customization in the reference)
                    baseR * (0.895f + 0.10f * cos(12.0 * theta).toFloat())
                }
                ExpressiveBadgeStyle.SCALLOPED_COOKIE -> {
                    // 10-lobe plump scalloped seal (like Player in the reference)
                    baseR * (0.89f + 0.105f * cos(10.0 * theta).toFloat())
                }
                ExpressiveBadgeStyle.SOFT_FLOWER -> {
                    // 8-petal plump rounded flower (like Audio & Gestures in the reference)
                    val offset = baseR * 0.39
                    val lobeR = baseR * 0.56
                    val dSq = offset * offset
                    var maxR = baseR * 0.72
                    for (k in 0 until 8) {
                        val angle = k * (PI / 4.0)
                        val dx = offset * cos(angle)
                        val dy = offset * sin(angle)
                        val proj = dx * ct + dy * st
                        val disc = proj * proj - (dSq - lobeR * lobeR)
                        if (disc > 0.0) {
                            val ray = proj + sqrt(disc)
                            if (ray > maxR) maxR = ray
                        }
                    }
                    maxR.toFloat().coerceAtMost(baseR)
                }
                ExpressiveBadgeStyle.PEBBLE -> {
                    val rot = theta - PI / 6.0
                    val rx = baseR * 0.98f
                    val ry = baseR * 0.80f
                    val c = cos(rot).toFloat()
                    val s = sin(rot).toFloat()
                    val xLocal = rx * c
                    val yLocal = ry * s
                    val cosA = cos(PI / 6.0).toFloat()
                    val sinA = sin(PI / 6.0).toFloat()
                    val x = cx + xLocal * cosA - yLocal * sinA
                    val y = cy + xLocal * sinA + yLocal * cosA
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    continue
                }
                ExpressiveBadgeStyle.SQUIRCLE -> {
                    val absC = abs(ct)
                    val absS = abs(st)
                    val n = 4.2
                    val denom = (absC.pow(n) + absS.pow(n)).pow(1.0 / n)
                    (baseR * 0.96 / denom.coerceAtLeast(0.001)).toFloat()
                }
            }
            val x = cx + r * ct.toFloat()
            val y = cy + r * st.toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return Outline.Generic(path)
    }
}

@Immutable
data class ExpressiveTileColors(
    val containerTop: Color,
    val containerBottom: Color,
    val badge: Color,
    val iconTint: Color,
    val titleColor: Color,
    val valueColor: Color,
    val borderColor: Color
)

/**
 * Living animated Material 3 Expressive organic icon badge.
 * Uses GPU-only [graphicsLayer] transforms and automatically pauses when Reduce Motion is enabled.
 */
@Composable
fun ExpressiveAnimatedIconBadge(
    icon: ImageVector,
    badgeStyle: ExpressiveBadgeStyle,
    motion: ExpressiveIconMotion,
    badgeColor: Color,
    iconTint: Color,
    sizeDp: Dp = 50.dp,
    iconSizeDp: Dp = 24.dp,
    reducedMotion: Boolean = LocalReducedMotion.current,
    phaseOffsetMs: Int = 0
) {
    val shape = remember(badgeStyle) { ExpressiveOrganicShape(badgeStyle) }

    val badgeRotation: Float
    val badgeScale: Float
    val iconScale: Float
    val iconRotation: Float
    val iconTranslationY: Float

    if (reducedMotion) {
        badgeRotation = 0f
        badgeScale = 1f
        iconScale = 1f
        iconRotation = 0f
        iconTranslationY = 0f
    } else {
        val infinite = rememberInfiniteTransition(label = "expressive_badge_motion")
        val stagger = phaseOffsetMs % 1100

        when (motion) {
            ExpressiveIconMotion.GENTLE_SPIN -> {
                val rot by infinite.animateFloat(
                    initialValue = 0f,
                    targetValue = 360f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 7600 + stagger, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart
                    ),
                    label = "badge_spin"
                )
                val pulse by infinite.animateFloat(
                    initialValue = 0.92f,
                    targetValue = 1.09f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 1900 + (stagger / 2), easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "spin_pulse"
                )
                badgeRotation = rot
                badgeScale = 0.97f + (pulse - 0.92f) * 0.28f
                iconScale = pulse
                iconRotation = 0f
                iconTranslationY = 0f
            }
            ExpressiveIconMotion.BREATHE_PULSE -> {
                val pulse by infinite.animateFloat(
                    initialValue = 0.90f,
                    targetValue = 1.11f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 1850 + (stagger / 2), easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "breathe_scale"
                )
                val gentleTurn by infinite.animateFloat(
                    initialValue = -18f,
                    targetValue = 18f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 2600 + stagger, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "breathe_turn"
                )
                badgeRotation = gentleTurn
                badgeScale = 0.94f + (pulse - 0.90f) * 0.45f
                iconScale = pulse
                iconRotation = gentleTurn * 0.35f
                iconTranslationY = 0f
            }
            ExpressiveIconMotion.PENDULUM_TILT -> {
                val tilt by infinite.animateFloat(
                    initialValue = -14f,
                    targetValue = 14f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 1800 + (stagger / 2), easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "pendulum_tilt"
                )
                val badgeSway by infinite.animateFloat(
                    initialValue = -20f,
                    targetValue = 20f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 2400 + stagger, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "badge_sway"
                )
                val pop by infinite.animateFloat(
                    initialValue = 0.95f,
                    targetValue = 1.07f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 1800 + (stagger / 2), easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "pendulum_pop"
                )
                badgeRotation = badgeSway
                badgeScale = pop
                iconScale = pop
                iconRotation = tilt
                iconTranslationY = 0f
            }
            ExpressiveIconMotion.FLOAT_BOB -> {
                val bob by infinite.animateFloat(
                    initialValue = -3.8f,
                    targetValue = 3.8f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 1650 + (stagger / 2), easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "float_bob"
                )
                val spin by infinite.animateFloat(
                    initialValue = -22f,
                    targetValue = 22f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 2700 + stagger, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "float_badge_rot"
                )
                val pulse by infinite.animateFloat(
                    initialValue = 0.94f,
                    targetValue = 1.06f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 2100, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "float_pulse"
                )
                badgeRotation = spin
                badgeScale = pulse
                iconScale = pulse
                iconRotation = 0f
                iconTranslationY = bob
            }
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(sizeDp)
    ) {
        Box(
            modifier = Modifier
                .size(sizeDp)
                .graphicsLayer {
                    rotationZ = badgeRotation
                    scaleX = badgeScale
                    scaleY = badgeScale
                }
                .clip(shape)
                .background(badgeColor)
        )
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier
                .size(iconSizeDp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                    rotationZ = iconRotation
                    translationY = iconTranslationY.dp.toPx()
                }
        )
    }
}

/**
 * Clean Material 3 Expressive section label above each Settings bento group.
 */
@Composable
fun ExpressiveSettingsSectionHeader(
    title: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = title,
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp)
    )
}

/**
 * Tall asymmetric hero bento tile (left column of UI & Appearance, right column of Media & Decoding).
 * Matches the reference's sculpted tall portrait card: oversized organic badge at top-left,
 * serene open space in the middle, and bold geometric title + clean subtitle at bottom-left.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ExpressiveSettingsTallHeroTile(
    title: String,
    valueSummary: String,
    icon: ImageVector,
    badgeStyle: ExpressiveBadgeStyle,
    motion: ExpressiveIconMotion,
    colors: ExpressiveTileColors,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    reducedMotion: Boolean = LocalReducedMotion.current,
    phaseOffsetMs: Int = 0,
    badgeSizeDp: Dp = 50.dp,
    iconSizeDp: Dp = 24.dp,
    titleSizeSp: Float = 19.5f,
    minHeightDp: Dp = 182.dp,
    cornerRadiusDp: Dp = 24.dp,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) 0.97f else 1f,
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.72f, stiffness = 520f),
        label = "settings_hero_tile_scale"
    )
    val shape = RoundedCornerShape(cornerRadiusDp)
    val gradient = remember(colors.containerTop, colors.containerBottom) {
        Brush.verticalGradient(listOf(colors.containerTop, colors.containerBottom))
    }

    Surface(
        color = Color.Transparent,
        shape = shape,
        border = null,
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(gradient)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = androidx.compose.foundation.LocalIndication.current,
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = minHeightDp)
                .padding(horizontal = 15.dp, vertical = 14.dp)
        ) {
            ExpressiveAnimatedIconBadge(
                icon = icon,
                badgeStyle = badgeStyle,
                motion = motion,
                badgeColor = colors.badge,
                iconTint = colors.iconTint,
                sizeDp = badgeSizeDp,
                iconSizeDp = iconSizeDp,
                reducedMotion = reducedMotion,
                phaseOffsetMs = phaseOffsetMs
            )

            Spacer(Modifier.height(10.dp))

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = titleSizeSp.sp,
                    lineHeight = (titleSizeSp + 4f).sp,
                    letterSpacing = (-0.3).sp,
                    color = colors.titleColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (valueSummary.isNotBlank()) {
                    Text(
                        text = valueSummary,
                        fontFamily = PlusJakartaSansFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = colors.valueColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Compact Material 3 Expressive bento tile (Dock Customization, Player Layout, Audio, Gestures, etc.)
 * with sculpted tonal gradient, crisp organic animated badge, optional top-right chevron, and minimal text.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ExpressiveSettingsGridTile(
    title: String,
    valueSummary: String,
    icon: ImageVector,
    badgeStyle: ExpressiveBadgeStyle,
    motion: ExpressiveIconMotion,
    colors: ExpressiveTileColors,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    reducedMotion: Boolean = LocalReducedMotion.current,
    phaseOffsetMs: Int = 0,
    highlightBadgeText: String? = null,
    showChevron: Boolean = false,
    minHeightDp: Dp = 86.dp,
    badgeSizeDp: Dp = 40.dp,
    iconSizeDp: Dp = 19.dp,
    cornerRadiusDp: Dp = 24.dp,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) 0.96f else 1f,
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.72f, stiffness = 520f),
        label = "settings_tile_scale"
    )
    val shape = RoundedCornerShape(cornerRadiusDp)
    val gradient = remember(colors.containerTop, colors.containerBottom) {
        Brush.verticalGradient(listOf(colors.containerTop, colors.containerBottom))
    }

    Surface(
        color = Color.Transparent,
        shape = shape,
        border = null,
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(gradient)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = androidx.compose.foundation.LocalIndication.current,
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = minHeightDp)
                .padding(horizontal = 13.dp, vertical = 11.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                ExpressiveAnimatedIconBadge(
                    icon = icon,
                    badgeStyle = badgeStyle,
                    motion = motion,
                    badgeColor = colors.badge,
                    iconTint = colors.iconTint,
                    sizeDp = badgeSizeDp,
                    iconSizeDp = iconSizeDp,
                    reducedMotion = reducedMotion,
                    phaseOffsetMs = phaseOffsetMs
                )
                if (!highlightBadgeText.isNullOrBlank()) {
                    Surface(
                        color = colors.badge,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = highlightBadgeText,
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = colors.iconTint,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                } else if (showChevron) {
                    Icon(
                        imageVector = VishIcons.ChevronRight,
                        contentDescription = null,
                        tint = colors.valueColor.copy(alpha = 0.85f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.5.sp,
                    lineHeight = 19.sp,
                    letterSpacing = (-0.2).sp,
                    color = colors.titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (valueSummary.isNotBlank()) {
                    Text(
                        text = valueSummary,
                        fontFamily = PlusJakartaSansFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                        color = colors.valueColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Wide expressive horizontal banner tile (Player, Library, Check for Update) matching
 * the soft horizontal pill-banner silhouette in the reference mockup.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ExpressiveSettingsWideTile(
    title: String,
    valueSummary: String,
    icon: ImageVector,
    badgeStyle: ExpressiveBadgeStyle,
    motion: ExpressiveIconMotion,
    colors: ExpressiveTileColors,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    reducedMotion: Boolean = LocalReducedMotion.current,
    phaseOffsetMs: Int = 0,
    trailingBadgeText: String? = null,
    minHeightDp: Dp = 74.dp,
    badgeSizeDp: Dp = 46.dp,
    iconSizeDp: Dp = 22.dp,
    cornerRadiusDp: Dp = 24.dp,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) 0.97f else 1f,
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.72f, stiffness = 520f),
        label = "settings_wide_tile_scale"
    )
    val shape = RoundedCornerShape(cornerRadiusDp)
    val gradient = remember(colors.containerTop, colors.containerBottom) {
        Brush.verticalGradient(listOf(colors.containerTop, colors.containerBottom))
    }

    Surface(
        color = Color.Transparent,
        shape = shape,
        border = null,
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(gradient)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = androidx.compose.foundation.LocalIndication.current,
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = minHeightDp)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            ExpressiveAnimatedIconBadge(
                icon = icon,
                badgeStyle = badgeStyle,
                motion = motion,
                badgeColor = colors.badge,
                iconTint = colors.iconTint,
                sizeDp = badgeSizeDp,
                iconSizeDp = iconSizeDp,
                reducedMotion = reducedMotion,
                phaseOffsetMs = phaseOffsetMs
            )

            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = title,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    lineHeight = 21.sp,
                    letterSpacing = (-0.2).sp,
                    color = colors.titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (valueSummary.isNotBlank()) {
                    Text(
                        text = valueSummary,
                        fontFamily = PlusJakartaSansFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.5.sp,
                        lineHeight = 16.sp,
                        color = colors.valueColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (!trailingBadgeText.isNullOrBlank()) {
                Surface(
                    color = colors.badge,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = trailingBadgeText,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = colors.iconTint,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            Icon(
                imageVector = VishIcons.ChevronRight,
                contentDescription = null,
                tint = colors.valueColor.copy(alpha = 0.85f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Sleek full-capsule pill tile (used for compact About bar so the screen has genuine silhouette variety).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ExpressiveSettingsCapsuleTile(
    title: String,
    trailingText: String,
    icon: ImageVector,
    badgeStyle: ExpressiveBadgeStyle,
    motion: ExpressiveIconMotion,
    colors: ExpressiveTileColors,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    reducedMotion: Boolean = LocalReducedMotion.current,
    phaseOffsetMs: Int = 0,
    minHeightDp: Dp = 58.dp,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) 0.97f else 1f,
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.72f, stiffness = 520f),
        label = "settings_capsule_tile_scale"
    )
    val shape = RoundedCornerShape(50)
    val gradient = remember(colors.containerTop, colors.containerBottom) {
        Brush.verticalGradient(listOf(colors.containerTop, colors.containerBottom))
    }

    Surface(
        color = Color.Transparent,
        shape = shape,
        border = null,
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(gradient)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = androidx.compose.foundation.LocalIndication.current,
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = minHeightDp)
                .padding(horizontal = 14.dp, vertical = 9.dp)
        ) {
            ExpressiveAnimatedIconBadge(
                icon = icon,
                badgeStyle = badgeStyle,
                motion = motion,
                badgeColor = colors.badge,
                iconTint = colors.iconTint,
                sizeDp = 38.dp,
                iconSizeDp = 18.dp,
                reducedMotion = reducedMotion,
                phaseOffsetMs = phaseOffsetMs
            )

            Text(
                text = title,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = colors.titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            if (trailingText.isNotBlank()) {
                Text(
                    text = trailingText,
                    fontFamily = PlusJakartaSansFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 13.sp,
                    color = colors.valueColor,
                    maxLines = 1
                )
            }

            Icon(
                imageVector = VishIcons.ChevronRight,
                contentDescription = null,
                tint = colors.valueColor.copy(alpha = 0.85f),
                modifier = Modifier.size(19.dp)
            )
        }
    }
}
