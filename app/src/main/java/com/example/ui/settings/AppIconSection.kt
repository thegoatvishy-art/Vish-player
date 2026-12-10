package com.example.ui.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AppLauncherIcon
import com.example.ui.icons.VishIcons
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.LocalIsAmoledBlack

private val QuickRowIcons = listOf(
    AppLauncherIcon.MINIMAL_MATERIAL,
    AppLauncherIcon.ORIGINAL_PREMIUM,
    AppLauncherIcon.LIQUID_CRYSTAL
)

/**
 * Compact Phase 1 App Icon selector displaying 4 choices in one horizontal row:
 * 3 built-in icons + 1 Custom Icon option that opens a picker containing all 11
 * existing built-in adaptive launcher icons (reusing existing artwork & aliases).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CompactAppIconRowSection(
    selectedIcon: AppLauncherIcon,
    onSelectIcon: (AppLauncherIcon) -> Unit,
    reducedMotion: Boolean = false
) {
    var showCustomPicker by remember { mutableStateOf(false) }
    val isCustomSelection = selectedIcon !in QuickRowIcons

    DetailGroupCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stringResource(R.string.settings_app_icon_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = selectedIcon.label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("appearance_app_icon_group")
        ) {
            QuickRowIcons.forEach { icon ->
                val shortLabel = when (icon) {
                    AppLauncherIcon.MINIMAL_MATERIAL -> "Minimal"
                    AppLauncherIcon.ORIGINAL_PREMIUM -> "Classic"
                    AppLauncherIcon.LIQUID_CRYSTAL -> "Crystal"
                    else -> icon.label
                }
                CompactQuickIconTile(
                    label = shortLabel,
                    fullLabel = icon.label,
                    isSelected = selectedIcon == icon,
                    reducedMotion = reducedMotion,
                    onClick = { onSelectIcon(icon) },
                    testTag = "app_icon_${icon.name.lowercase()}",
                    modifier = Modifier.weight(1f)
                ) {
                    AppLauncherIconPreview(icon = icon, size = 44.dp)
                }
            }

            CompactQuickIconTile(
                label = "Custom",
                fullLabel = "Custom Icon",
                isSelected = isCustomSelection,
                reducedMotion = reducedMotion,
                onClick = { showCustomPicker = true },
                testTag = "app_icon_custom_option",
                modifier = Modifier.weight(1f)
            ) {
                if (isCustomSelection) {
                    AppLauncherIconPreview(icon = selectedIcon, size = 44.dp)
                } else {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(percent = 26),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = VishIcons.Palette,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCustomPicker) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val isAmoledBlack = LocalIsAmoledBlack.current
        ModalBottomSheet(
            onDismissRequest = { showCustomPicker = false },
            sheetState = sheetState,
            containerColor = if (isAmoledBlack) AmoledBlack else MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
                    .testTag("app_icon_custom_sheet")
            ) {
                Text(
                    text = "Choose App Icon",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )

                val materialIcons = listOf(
                    AppLauncherIcon.MATERIAL_PREMIUM_1,
                    AppLauncherIcon.MATERIAL_PREMIUM_2,
                    AppLauncherIcon.ORIGINAL_PREMIUM,
                    AppLauncherIcon.MINIMAL_MATERIAL,
                    AppLauncherIcon.SOFT_GRADIENT,
                    AppLauncherIcon.MONOCHROME
                )
                val glassIcons = listOf(
                    AppLauncherIcon.GLASS_PREMIUM_1,
                    AppLauncherIcon.GLASS_PREMIUM_2,
                    AppLauncherIcon.LIQUID_CRYSTAL,
                    AppLauncherIcon.FROSTED_OBSIDIAN,
                    AppLauncherIcon.AURORA_PRISM
                )

                Text(
                    text = "Material Theme",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary
                )
                materialIcons.chunked(2).forEach { rowIcons ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        rowIcons.forEach { icon ->
                            AppIconOptionCard(
                                icon = icon,
                                isSelected = selectedIcon == icon,
                                reducedMotion = reducedMotion,
                                onClick = {
                                    onSelectIcon(icon)
                                    showCustomPicker = false
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (rowIcons.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }

                Text(
                    text = "Glass Theme",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp)
                )
                glassIcons.chunked(2).forEach { rowIcons ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        rowIcons.forEach { icon ->
                            AppIconOptionCard(
                                icon = icon,
                                isSelected = selectedIcon == icon,
                                reducedMotion = reducedMotion,
                                onClick = {
                                    onSelectIcon(icon)
                                    showCustomPicker = false
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (rowIcons.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.settings_app_icon_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CompactQuickIconTile(
    label: String,
    fullLabel: String,
    isSelected: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    iconContent: @Composable () -> Unit
) {
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = if (reducedMotion) tween(0) else tween(180),
        label = "quick_icon_bg"
    )
    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.05f else 1.0f,
        animationSpec = if (reducedMotion) tween(0) else spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "quick_icon_scale"
    )
    val border = if (isSelected) {
        BorderStroke(1.6.dp, MaterialTheme.colorScheme.primary)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(18.dp),
        border = border,
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 90.dp)
            .semantics {
                role = Role.RadioButton
                selected = isSelected
                contentDescription = fullLabel
            }
            .testTag(testTag)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 10.dp)
        ) {
            Box(
                modifier = Modifier.graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
            ) {
                iconContent()
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
internal fun AppIconSelectionCard(
    selectedIcon: AppLauncherIcon,
    onSelectIcon: (AppLauncherIcon) -> Unit,
    reducedMotion: Boolean = false
) {
    CompactAppIconRowSection(
        selectedIcon = selectedIcon,
        onSelectIcon = onSelectIcon,
        reducedMotion = reducedMotion
    )
}

@Composable
private fun AppIconOptionCard(
    icon: AppLauncherIcon,
    isSelected: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = if (reducedMotion) tween(0) else tween(200),
        label = "app_icon_card_bg"
    )
    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.04f else 1.0f,
        animationSpec = if (reducedMotion) tween(0) else spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "app_icon_preview_scale"
    )
    val titleColor = if (isSelected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val subtitleColor = if (isSelected) {
        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val border = if (isSelected) {
        BorderStroke(1.8.dp, MaterialTheme.colorScheme.primary)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(20.dp),
        border = border,
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 128.dp)
            .semantics {
                role = Role.RadioButton
                selected = isSelected
                contentDescription = "${icon.label}, ${icon.subtitle}"
            }
            .testTag("app_icon_${icon.name.lowercase()}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp)
        ) {
            if (isSelected) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                AppLauncherIconPreview(
                    icon = icon,
                    size = 56.dp,
                    modifier = Modifier.graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = icon.label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold
                        ),
                        color = titleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = icon.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = subtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

/**
 * Renders a crisp adaptive squircle preview matching the exact XML vector
 * paths of each selectable [AppLauncherIcon].
 */
@Composable
fun AppLauncherIconPreview(
    icon: AppLauncherIcon,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(percent = 26)
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    Surface(
        shape = shape,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.size(size)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            when (icon) {
                AppLauncherIcon.ORIGINAL_PREMIUM -> drawOriginalPremiumIcon()
                AppLauncherIcon.MINIMAL_MATERIAL -> drawMinimalMaterialIcon()
                AppLauncherIcon.SOFT_GRADIENT -> drawSoftGradientIcon()
                AppLauncherIcon.MONOCHROME -> drawMonochromeIcon()
                AppLauncherIcon.LIQUID_CRYSTAL -> drawLiquidCrystalIcon()
                AppLauncherIcon.FROSTED_OBSIDIAN -> drawFrostedObsidianIcon()
                AppLauncherIcon.AURORA_PRISM -> drawAuroraPrismIcon()
                AppLauncherIcon.MATERIAL_PREMIUM_1 -> drawMaterialPremium1Icon()
                AppLauncherIcon.MATERIAL_PREMIUM_2 -> drawMaterialPremium2Icon()
                AppLauncherIcon.GLASS_PREMIUM_1 -> drawGlassPremium1Icon()
                AppLauncherIcon.GLASS_PREMIUM_2 -> drawGlassPremium2Icon()
            }
        }
    }
}

private fun DrawScope.px(x: Float, y: Float): Offset =
    Offset((x / 108f) * size.width, (y / 108f) * size.height)

private fun DrawScope.outerPlayPath(): Path {
    val w = size.width
    val h = size.height
    fun sx(v: Float) = (v / 108f) * w
    fun sy(v: Float) = (v / 108f) * h
    return Path().apply {
        moveTo(sx(33f), sy(47.5f))
        lineTo(sx(33f), sy(72.5f))
        cubicTo(sx(33f), sy(77.2f), sx(38f), sy(79.8f), sx(42.1f), sy(77.6f))
        lineTo(sx(75.8f), sy(58.6f))
        cubicTo(sx(80.1f), sy(56.2f), sx(80.1f), sy(51.8f), sx(75.8f), sy(49.4f))
        lineTo(sx(42.1f), sy(30.4f))
        cubicTo(sx(38f), sy(28.2f), sx(33f), sy(30.8f), sx(33f), sy(35.5f))
        lineTo(sx(33f), sy(41.0f))
        lineTo(sx(43.8f), sy(57.5f))
        lineTo(sx(53.0f), sy(43.2f))
        lineTo(sx(55.8f), sy(45.0f))
        lineTo(sx(43.8f), sy(63.6f))
        close()
    }
}

private fun DrawScope.drawOriginalPremiumIcon() {
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFF141C16), Color(0xFF0E130F), Color(0xFF090D0A)),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
    )
    drawPath(outerPlayPath(), color = Color(0xFFA5D6A7))

    val leftLower = Path().apply {
        val a = px(33f, 47.5f); val b = px(43.8f, 63.6f); val c = px(51f, 52.5f)
        val d = px(51f, 65.5f); val e = px(38.5f, 78.5f); val f = px(33f, 72.5f)
        moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y)
        lineTo(d.x, d.y); lineTo(e.x, e.y); lineTo(f.x, f.y); close()
    }
    drawPath(leftLower, color = Color(0xFF5EA36D))

    val innerCavity = Path().apply {
        val a = px(51f, 52.5f); val b = px(55.8f, 45f); val c = px(64.5f, 54f); val d = px(43.8f, 63.6f)
        moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); lineTo(d.x, d.y); close()
    }
    drawPath(innerCavity, color = Color(0xFF3D7C4B))

    val midLower = Path().apply {
        val a = px(43.8f, 63.6f); val b = px(64.5f, 54f); val c = px(51f, 65.5f); val d = px(38.5f, 78.5f)
        moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); lineTo(d.x, d.y); close()
    }
    drawPath(midLower, color = Color(0xFF4E935D))

    val upperFold = Path().apply {
        val a = px(48.5f, 38f); val b = px(53f, 43.2f); val c = px(43.8f, 57.5f)
        moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); close()
    }
    drawPath(upperFold, color = Color(0xFF529761))
}

private fun DrawScope.drawMinimalMaterialIcon() {
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFFF1F8F1), Color(0xFFE1EFE2)),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
    )
    drawPath(outerPlayPath(), color = Color(0xFF1F642E))
    val vRibbon = Path().apply {
        val a = px(33f, 41f); val b = px(43.8f, 57.5f); val c = px(53f, 43.2f)
        val d = px(55.8f, 45f); val e = px(43.8f, 63.6f); val f = px(33f, 47.5f)
        moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y)
        lineTo(d.x, d.y); lineTo(e.x, e.y); lineTo(f.x, f.y); close()
    }
    drawPath(vRibbon, color = Color(0xFF7CD088))
}

private fun DrawScope.drawSoftGradientIcon() {
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFF0A231B), Color(0xFF15503D), Color(0xFF1D6769)),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
    )
    drawPath(
        path = outerPlayPath(),
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFFECFFF0), Color(0xFF9FEBB6), Color(0xFF56D2C2)),
            start = px(33f, 30f),
            end = px(80f, 78f)
        )
    )
    val facetHighlight = Path().apply {
        val a = px(53f, 43.2f); val b = px(75.8f, 54f); val c = px(55.8f, 45f)
        moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); close()
    }
    drawPath(facetHighlight, color = Color(0x38FFFFFF))
}

private fun DrawScope.drawMonochromeIcon() {
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFF191B19), Color(0xFF0D0F0D)),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
    )
    drawPath(outerPlayPath(), color = Color(0xFFF4F6F4))
}

private fun DrawScope.drawGlassBackdropPlate(
    plateTint: Color,
    rimHighlight: Color
) {
    val inset = size.width * 0.14f
    val corner = CornerRadius(size.width * 0.22f, size.height * 0.22f)
    val plateSize = Size(size.width - inset * 2f, size.height - inset * 2f)
    drawRoundRect(
        color = plateTint,
        topLeft = Offset(inset, inset),
        size = plateSize,
        cornerRadius = corner
    )
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(rimHighlight, Color.Transparent),
            startY = inset,
            endY = inset + plateSize.height * 0.55f
        ),
        topLeft = Offset(inset, inset),
        size = plateSize,
        cornerRadius = corner
    )
    drawRoundRect(
        color = rimHighlight.copy(alpha = 0.65f),
        topLeft = Offset(inset, inset),
        size = plateSize,
        cornerRadius = corner,
        style = Stroke(width = (size.width * 0.018f).coerceAtLeast(1f))
    )
}

private fun DrawScope.drawLiquidCrystalIcon() {
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFF0C3B2E), Color(0xFF1A6E58), Color(0xFF38A3A5)),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
    )
    drawGlassBackdropPlate(
        plateTint = Color(0x30E4FFF7),
        rimHighlight = Color(0x70FFFFFF)
    )
    drawPath(
        path = outerPlayPath(),
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFFFFFFFF), Color(0xFFC8FFF0), Color(0xFF7BE8D8)),
            start = px(33f, 28f),
            end = px(80f, 80f)
        )
    )
}

private fun DrawScope.drawFrostedObsidianIcon() {
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFF171C22), Color(0xFF0B0E12), Color(0xFF050709)),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
    )
    drawGlassBackdropPlate(
        plateTint = Color(0x28DCE6F2),
        rimHighlight = Color(0x55E2EDF8)
    )
    drawPath(
        path = outerPlayPath(),
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFFF4F8FC), Color(0xFFB5C4D6), Color(0xFF7A8B9E)),
            start = px(33f, 28f),
            end = px(80f, 80f)
        )
    )
}

private fun DrawScope.drawAuroraPrismIcon() {
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFF1E1642), Color(0xFF134E5E), Color(0xFF2F9E8F)),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
    )
    drawGlassBackdropPlate(
        plateTint = Color(0x2EF0ECFF),
        rimHighlight = Color(0x70C8FFF4)
    )
    drawPath(
        path = outerPlayPath(),
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFFFFF5FF), Color(0xFFC7B8FF), Color(0xFF7BF2DC)),
            start = px(33f, 28f),
            end = px(80f, 80f)
        )
    )
}

private fun DrawScope.drawMaterialPremium1Icon() {
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFF0C2C22), Color(0xFF154D3B), Color(0xFF1F6F55)),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
    )
    val inset = size.width * 0.16f
    val tileSize = Size(size.width - inset * 2f, size.height - inset * 2f)
    val corner = CornerRadius(size.width * 0.22f, size.height * 0.22f)
    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFF236E55), Color(0xFF144535)),
            start = Offset(inset, inset),
            end = Offset(size.width - inset, size.height - inset)
        ),
        topLeft = Offset(inset, inset),
        size = tileSize,
        cornerRadius = corner
    )
    drawRoundRect(
        color = Color(0x45A8F5D4),
        topLeft = Offset(inset, inset),
        size = tileSize,
        cornerRadius = corner,
        style = Stroke(width = (size.width * 0.016f).coerceAtLeast(1f))
    )
    drawPath(
        path = outerPlayPath(),
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFFECFFF7), Color(0xFF8DF7C8), Color(0xFF49DE9E)),
            start = px(33f, 28f),
            end = px(80f, 80f)
        )
    )
}

private fun DrawScope.drawMaterialPremium2Icon() {
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFF111A3D), Color(0xFF1E306E), Color(0xFF2E4799)),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
    )
    val radius = size.minDimension * 0.34f
    drawCircle(
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFF2B428F), Color(0xFF19285E)),
            start = Offset(center.x - radius, center.y - radius),
            end = Offset(center.x + radius, center.y + radius)
        ),
        radius = radius,
        center = center
    )
    drawCircle(
        color = Color(0x459DBBFF),
        radius = radius,
        center = center,
        style = Stroke(width = (size.width * 0.016f).coerceAtLeast(1f))
    )
    drawPath(
        path = outerPlayPath(),
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFFFFFFFF), Color(0xFFDCE7FF)),
            start = px(33f, 28f),
            end = px(80f, 80f)
        )
    )
    // Warm coral-amber V fold accent matching vector XML
    val accentFold = Path().apply {
        val p1 = px(36f, 36f)
        val p2 = px(54f, 44f)
        val p3 = px(46f, 56f)
        val p4 = px(36f, 42f)
        moveTo(p1.x, p1.y)
        lineTo(p2.x, p2.y)
        lineTo(p3.x, p3.y)
        lineTo(p4.x, p4.y)
        close()
    }
    drawPath(
        path = accentFold,
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFFFFC178), Color(0xFFFF8964)),
            start = px(36f, 34f),
            end = px(54f, 56f)
        )
    )
}

private fun DrawScope.drawGlassPremium1Icon() {
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFF061923), Color(0xFF0D3E4E), Color(0xFF156C72)),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0x6658F7E8), Color(0x00061923)),
            center = Offset(size.width * 0.46f, size.height * 0.42f),
            radius = size.minDimension * 0.46f
        )
    )
    drawGlassBackdropPlate(
        plateTint = Color(0x3CDDFDFF),
        rimHighlight = Color(0x98FFFFFF)
    )
    drawPath(
        path = outerPlayPath(),
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFFFFFFFF), Color(0xFFD6FCFF), Color(0xFF9CFFE9)),
            start = px(33f, 28f),
            end = px(80f, 80f)
        )
    )
}

private fun DrawScope.drawGlassPremium2Icon() {
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFF0C0C26), Color(0xFF1E1B59), Color(0xFF3E257E)),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0x669E82FF), Color(0x000C0C26)),
            center = Offset(size.width * 0.54f, size.height * 0.44f),
            radius = size.minDimension * 0.46f
        )
    )
    val radius = size.minDimension * 0.35f
    drawCircle(
        brush = Brush.linearGradient(
            colors = listOf(Color(0x52E2D8FF), Color(0x2E8FA8FF), Color(0x466646C4)),
            start = Offset(center.x - radius, center.y - radius),
            end = Offset(center.x + radius, center.y + radius)
        ),
        radius = radius,
        center = center
    )
    drawCircle(
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xA8FFFFFF), Color(0x30B4C8FF), Color(0x6CE0C8FF)),
            startY = center.y - radius,
            endY = center.y + radius
        ),
        radius = radius,
        center = center,
        style = Stroke(width = (size.width * 0.018f).coerceAtLeast(1f))
    )
    drawPath(
        path = outerPlayPath(),
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFFFFFFFF), Color(0xFFE5E4FF), Color(0xFFB3D8FF)),
            start = px(33f, 28f),
            end = px(80f, 80f)
        )
    )
}
