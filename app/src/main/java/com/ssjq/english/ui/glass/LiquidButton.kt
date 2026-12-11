package com.ssjq.english.ui.glass

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceAtMost
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tanh

@Composable
fun LiquidButton(
    onClick: () -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    isInteractive: Boolean = true,
    enabled: Boolean = true,
    tint: Color = Color.Unspecified,
    surfaceColor: Color = Color.Unspecified,
    height: Dp = 48.dp,
    content: @Composable RowScope.() -> Unit
) {
    val animationScope = rememberCoroutineScope()

    val interactiveHighlight = remember(animationScope) {
        InteractiveHighlight(
            animationScope = animationScope
        )
    }
    val palette = LocalGlassPalette.current
    val prismOn = GlassQuality.prismEnabled
    val prismPalette = prismColors(palette.isDark)
    val prismFocus = rememberPrismFocus()
    val glass = remember(
        backdrop, interactiveHighlight, isInteractive, tint, surfaceColor,
        palette, prismOn, prismPalette, prismFocus,
    ) {
        Modifier
            .then(if (prismOn) Modifier.prismFocus(prismFocus) else Modifier)
            .drawBackdrop(
            backdrop = backdrop,
            shape = GlassShapes.PillBlock,
            effects = {
                if (GlassQuality.vibrancyEnabled) colorControls(saturation = 1.5f)
                blur(2f.dp.toPx() * GlassQuality.blurRadiusPxFactor)
                if (GlassQuality.lensEnabled) {
                    lens(12f.dp.toPx(), 24f.dp.toPx(), depthEffect = false, chromaticAberration = false)
                }
            },
            highlight = null,
            shadow = null,
            innerShadow = null,
            layerBlock = if (isInteractive) {
                {
                    val width = size.width
                    val height = size.height

                    val progress = interactiveHighlight.pressProgress
                    val scale = lerp(1f, 1f + 4f.dp.toPx() / size.height, progress)

                    val maxOffset = size.minDimension
                    val initialDerivative = 0.05f
                    val offset = interactiveHighlight.offset
                    translationX = maxOffset * tanh(initialDerivative * offset.x / maxOffset)
                    translationY = maxOffset * tanh(initialDerivative * offset.y / maxOffset)

                    val maxDragScale = 4f.dp.toPx() / size.height
                    val offsetAngle = atan2(offset.y, offset.x)
                    scaleX =
                        scale +
                                maxDragScale * abs(cos(offsetAngle) * offset.x / size.maxDimension) *
                                (width / height).fastCoerceAtMost(1f)
                    scaleY =
                        scale +
                                maxDragScale * abs(sin(offsetAngle) * offset.y / size.maxDimension) *
                                (height / width).fastCoerceAtMost(1f)
                }
            } else {
                null
            },
            onDrawSurface = {
                if (tint.isSpecified) {
                    drawRect(tint, blendMode = BlendMode.Hue)
                    drawRect(tint.copy(alpha = 0.75f))
                }
                if (surfaceColor.isSpecified) {
                    drawRect(surfaceColor)
                }
                if (prismOn) {
                    drawPrismSpecular(palette.isDark)
                    drawPrismRim(
                        shape = GlassShapes.PillBlock(),
                        pointer = prismFocus.pointer,
                        intensity = prismFocus.intensity,
                        colors = prismPalette,
                        isDark = palette.isDark,
                    )
                    drawPrismRing(
                        shape = GlassShapes.PillBlock(),
                        alpha = prismFocus.intensity,
                        colors = prismPalette,
                        isDark = palette.isDark,
                    )
                    drawPrismCaustic(
                        progress = prismFocus.caustic,
                        colors = prismPalette,
                        isDark = palette.isDark,
                    )
                    drawPrismRipple(
                        center = prismFocus.pointer,
                        progress = prismFocus.ripple,
                        colors = prismPalette,
                        isDark = palette.isDark,
                    )
                }
            },
        )
    }
    Row(
        modifier
            .alpha(if (enabled) 1f else 0.45f)
            .then(glass)
            .clickable(
                enabled = enabled,
                interactionSource = null,
                indication = if (isInteractive) null else LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            )
            .then(
                if (isInteractive && enabled) {
                    Modifier
                        .then(interactiveHighlight.modifier)
                        .then(interactiveHighlight.gestureModifier)
                } else {
                    Modifier
                }
            )
            .heightIn(min = height)
            .padding(horizontal = 16f.dp),
        horizontalArrangement = Arrangement.spacedBy(8f.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}
