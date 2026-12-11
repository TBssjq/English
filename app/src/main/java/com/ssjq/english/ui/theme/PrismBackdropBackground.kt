package com.ssjq.english.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.ssjq.english.ui.glass.GlassQuality
import com.ssjq.english.ui.glass.PrismColors
import com.ssjq.english.ui.glass.prismColors
import kotlin.math.max

/**
 * 应用全局背景。
 *
 * 借鉴 obsidian-prism 的光学语言：烟熏黑曜石底色上悬浮数块切割晶体，
 * 晶体只提供低饱和的明暗切面，棱镜四色沿着切面边缘以细线渗透，
 * 极光晕藏在晶体背后，形成「光从玻璃内部透出」的层次。
 *
 * 全部由 Compose Canvas 绘制，不依赖图片资源：
 * 底层渐变 → 极光晕 → 晶体切面 → 晶体内部刻面 → 棱镜接缝 → 顶部光照 → 暗角。
 * 晶体切面为玻璃采样层提供可折射的明暗边界，避免液态玻璃落在纯色背景上时失去层次。
 * 静态绘制，只在主题或特效档位变化时重绘，不产生持续帧开销。
 */
@Composable
fun PrismBackdropBackground(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    val prism = prismColors(isDark)
    val prismOn = GlassQuality.prismEnabled

    Canvas(modifier.fillMaxSize()) {
        val width = size.width
        val height = size.height
        val tone = backdropTone(isDark)

        drawBaseGradient(width, height, tone)
        drawAurora(width, height, isDark, scheme.primary, scheme.tertiary, prism)
        drawCrystalField(width, height, isDark, prism, prismOn)
        drawTopLight(width, height, isDark)
        drawVignette(width, height, tone)
    }
}

/** 每个主题档位的一组底色，集中在这里便于整体调整明暗关系。 */
private data class BackdropTone(
    val top: Color,
    val middle: Color,
    val bottom: Color,
    val vignette: Color,
    val shardFill: Color,
    val shardSheen: Color,
)

private fun backdropTone(isDark: Boolean): BackdropTone = if (isDark) {
    BackdropTone(
        top = Color(0xFF07080B),
        middle = Color(0xFF0B0D13),
        bottom = Color(0xFF11141D),
        vignette = Color(0xFF04050A).copy(alpha = 0.62f),
        shardFill = Color.White,
        shardSheen = Color(0xFF9BB8FF),
    )
} else {
    BackdropTone(
        top = Color(0xFFFBFDFF),
        middle = Color(0xFFF0F5FB),
        bottom = Color(0xFFE5EDF8),
        vignette = Color(0xFF0F172A).copy(alpha = 0.10f),
        shardFill = Color.White,
        shardSheen = Color(0xFF6E8BC4),
    )
}

private fun DrawScope.drawBaseGradient(width: Float, height: Float, tone: BackdropTone) {
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(tone.top, tone.middle, tone.bottom),
            start = Offset(0f, 0f),
            end = Offset(width * 0.72f, height),
        ),
        size = Size(width, height),
    )
    // 一条很淡的对角光轴，让底色不是均匀的色块
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.035f),
                Color.Transparent,
                Color.Transparent,
            ),
            start = Offset(width * 0.18f, 0f),
            end = Offset(width * 0.92f, height),
        ),
        size = Size(width, height),
    )
}

private fun DrawScope.drawAurora(
    width: Float,
    height: Float,
    isDark: Boolean,
    primary: Color,
    tertiary: Color,
    prism: PrismColors,
) {
    val screen = if (isDark) BlendMode.Screen else BlendMode.SrcOver
    val primaryAlpha = if (isDark) 0.30f else 0.20f
    val irisAlpha = if (isDark) 0.22f else 0.12f
    val amberAlpha = if (isDark) 0.10f else 0.09f
    val coralAlpha = if (isDark) 0.07f else 0.045f

    drawCircle(
        brush = Brush.radialGradient(
            0f to primary.copy(alpha = primaryAlpha),
            0.42f to primary.copy(alpha = primaryAlpha * 0.42f),
            1f to Color.Transparent,
            center = Offset(width * 0.06f, height * 0.10f),
            radius = max(width, height) * 0.62f,
        ),
        radius = max(width, height) * 0.62f,
        center = Offset(width * 0.06f, height * 0.10f),
        blendMode = screen,
    )
    drawCircle(
        brush = Brush.radialGradient(
            0f to prism.iris.copy(alpha = irisAlpha),
            0.46f to prism.iris.copy(alpha = irisAlpha * 0.36f),
            1f to Color.Transparent,
            center = Offset(width * 1.02f, height * 0.34f),
            radius = max(width, height) * 0.58f,
        ),
        radius = max(width, height) * 0.58f,
        center = Offset(width * 1.02f, height * 0.34f),
        blendMode = screen,
    )
    drawCircle(
        brush = Brush.radialGradient(
            0f to prism.amber.copy(alpha = amberAlpha),
            0.50f to prism.amber.copy(alpha = amberAlpha * 0.30f),
            1f to Color.Transparent,
            center = Offset(width * 0.14f, height * 1.02f),
            radius = max(width, height) * 0.50f,
        ),
        radius = max(width, height) * 0.50f,
        center = Offset(width * 0.14f, height * 1.02f),
        blendMode = screen,
    )
    drawCircle(
        brush = Brush.radialGradient(
            0f to prism.coral.copy(alpha = coralAlpha),
            0.55f to prism.coral.copy(alpha = coralAlpha * 0.26f),
            1f to Color.Transparent,
            center = Offset(width * 0.92f, height * 0.94f),
            radius = max(width, height) * 0.42f,
        ),
        radius = max(width, height) * 0.42f,
        center = Offset(width * 0.92f, height * 0.94f),
        blendMode = screen,
    )
    // 底部一层淡淡的青色反光，托住整块晶体
    drawCircle(
        brush = Brush.radialGradient(
            0f to tertiary.copy(alpha = if (isDark) 0.09f else 0.10f),
            1f to Color.Transparent,
            center = Offset(width * 0.48f, height * 1.04f),
            radius = max(width, height) * 0.36f,
        ),
        radius = max(width, height) * 0.36f,
        center = Offset(width * 0.48f, height * 1.04f),
        blendMode = screen,
    )
}

private fun DrawScope.drawCrystalField(
    width: Float,
    height: Float,
    isDark: Boolean,
    prism: PrismColors,
    prismOn: Boolean,
) {
    val tone = backdropTone(isDark)

    val leftShard = Path().apply {
        moveTo(-width * 0.18f, -height * 0.10f)
        lineTo(width * 0.70f, height * 0.02f)
        lineTo(width * 0.44f, height * 0.54f)
        lineTo(-width * 0.10f, height * 0.38f)
        close()
    }
    val rightShard = Path().apply {
        moveTo(width * 0.72f, height * 0.07f)
        lineTo(width * 1.14f, -height * 0.06f)
        lineTo(width * 1.10f, height * 0.62f)
        lineTo(width * 0.60f, height * 0.46f)
        close()
    }
    val bottomShard = Path().apply {
        moveTo(-width * 0.12f, height * 0.66f)
        lineTo(width * 0.36f, height * 0.50f)
        lineTo(width * 0.86f, height * 0.66f)
        lineTo(width * 1.12f, height * 1.06f)
        lineTo(-width * 0.12f, height * 1.06f)
        close()
    }
    val topFacet = Path().apply {
        moveTo(width * 0.30f, -height * 0.05f)
        lineTo(width * 0.56f, -height * 0.04f)
        lineTo(width * 0.43f, height * 0.20f)
        lineTo(width * 0.245f, height * 0.13f)
        close()
    }
    val rightFacet = Path().apply {
        moveTo(width * 0.80f, height * 0.63f)
        lineTo(width * 1.08f, height * 0.53f)
        lineTo(width * 1.06f, height * 0.88f)
        lineTo(width * 0.77f, height * 0.84f)
        close()
    }

    // 每块晶体的主填充：低饱和冷色向底部收暗，让切面有体积
    drawShard(
        path = leftShard,
        brush = Brush.linearGradient(
            colors = listOf(
                tone.shardFill.copy(alpha = if (isDark) 0.075f else 0.62f),
                prism.cobalt.copy(alpha = if (isDark) 0.035f else 0.055f),
                Color.Transparent,
            ),
            start = Offset(0f, 0f),
            end = Offset(width * 0.48f, height * 0.46f),
        ),
        edge = if (isDark) Color.White.copy(alpha = 0.10f) else prism.cobalt.copy(alpha = 0.16f),
    )
    drawShard(
        path = rightShard,
        brush = Brush.linearGradient(
            colors = listOf(
                Color.Transparent,
                prism.iris.copy(alpha = if (isDark) 0.055f else 0.06f),
                prism.cobalt.copy(alpha = if (isDark) 0.035f else 0.04f),
                Color.Transparent,
            ),
            start = Offset(width * 0.62f, height * 0.06f),
            end = Offset(width * 1.06f, height * 0.58f),
        ),
        edge = if (isDark) Color.White.copy(alpha = 0.08f) else prism.cobalt.copy(alpha = 0.13f),
    )
    drawShard(
        path = bottomShard,
        brush = Brush.linearGradient(
            colors = listOf(
                Color.Transparent,
                tone.shardFill.copy(alpha = if (isDark) 0.035f else 0.45f),
                tone.shardSheen.copy(alpha = if (isDark) 0.045f else 0.10f),
            ),
            start = Offset(width * 0.30f, height * 0.52f),
            end = Offset(width * 0.72f, height * 1.02f),
        ),
        edge = if (isDark) Color.White.copy(alpha = 0.07f) else prism.cobalt.copy(alpha = 0.11f),
    )
    drawShard(
        path = topFacet,
        brush = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isDark) 0.09f else 0.85f),
                prism.cobalt.copy(alpha = if (isDark) 0.05f else 0.07f),
                Color.Transparent,
            ),
            start = Offset(width * 0.30f, 0f),
            end = Offset(width * 0.44f, height * 0.20f),
        ),
        edge = Color.White.copy(alpha = if (isDark) 0.16f else 0.90f),
    )
    drawShard(
        path = rightFacet,
        brush = Brush.linearGradient(
            colors = listOf(
                Color.Transparent,
                prism.amber.copy(alpha = if (isDark) 0.04f else 0.06f),
                Color.White.copy(alpha = if (isDark) 0.05f else 0.55f),
            ),
            start = Offset(width * 0.80f, height * 0.60f),
            end = Offset(width * 1.06f, height * 0.86f),
        ),
        edge = Color.White.copy(alpha = if (isDark) 0.08f else 0.55f),
    )

    // 左晶体内部的一条斜向刻面，用裁切保证不越出晶体轮廓
    clipPath(leftShard) {
        val facet = Path().apply {
            moveTo(width * 0.02f, height * 0.02f)
            lineTo(width * 0.52f, height * 0.07f)
            lineTo(width * 0.30f, height * 0.42f)
            close()
        }
        drawPath(
            path = facet,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (isDark) 0.035f else 0.30f),
                    Color.Transparent,
                ),
                start = Offset(width * 0.06f, 0f),
                end = Offset(width * 0.36f, height * 0.34f),
            ),
        )
        drawPath(
            path = facet,
            color = Color.White.copy(alpha = if (isDark) 0.05f else 0.42f),
            style = Stroke(width = 0.6.dp.toPx()),
        )
    }

    if (!prismOn) return

    drawSeam(prism, isDark, width, height)
    drawPrismEdge(
        start = Offset(width * 0.30f, -height * 0.05f),
        end = Offset(width * 0.43f, height * 0.20f),
        color = prism.cobalt.copy(alpha = if (isDark) 0.20f else 0.14f),
    )
    drawPrismEdge(
        start = Offset(width * 0.43f, height * 0.20f),
        end = Offset(width * 0.245f, height * 0.13f),
        color = prism.iris.copy(alpha = if (isDark) 0.16f else 0.12f),
    )
    drawPrismEdge(
        start = Offset(width * 0.60f, height * 0.46f),
        end = Offset(width * 1.10f, height * 0.62f),
        color = prism.amber.copy(alpha = if (isDark) 0.10f else 0.09f),
    )
}

/** 晶体切面：主填充 + 一圈细边，边缘比填充亮一档形成厚度。 */
private fun DrawScope.drawShard(
    path: Path,
    brush: Brush,
    edge: Color,
) {
    drawPath(path = path, brush = brush)
    drawPath(
        path = path,
        color = edge,
        style = Stroke(width = 0.9.dp.toPx()),
    )
}

/** 晶体切面之间的棱镜接缝：一条宽而淡的辉光加一条窄而亮的芯线。 */
private fun DrawScope.drawSeam(
    prism: PrismColors,
    isDark: Boolean,
    width: Float,
    height: Float,
) {
    val alphaScale = if (isDark) 1f else 0.72f
    val seams = listOf(
        Triple(
            Offset(-width * 0.02f, height * 0.40f),
            Offset(width * 0.72f, height * 0.03f),
            prism.cobalt,
        ),
        Triple(
            Offset(width * 0.44f, height * 0.54f),
            Offset(width * 0.34f, height * 0.58f),
            prism.iris,
        ),
        Triple(
            Offset(width * 0.70f, height * 0.02f),
            Offset(width * 0.44f, height * 0.54f),
            prism.coral,
        ),
        Triple(
            Offset(width * 0.86f, height * 0.66f),
            Offset(width * 0.36f, height * 0.50f),
            prism.amber,
        ),
    )
    seams.forEachIndexed { index, (start, end, color) ->
        val baseAlpha = when (index) {
            0 -> 0.22f
            1 -> 0.16f
            2 -> 0.18f
            else -> 0.14f
        } * alphaScale
        drawLine(
            color = color.copy(alpha = baseAlpha * 0.30f),
            start = start,
            end = end,
            strokeWidth = 3.2.dp.toPx(),
        )
        drawLine(
            color = color.copy(alpha = baseAlpha),
            start = start,
            end = end,
            strokeWidth = 0.8.dp.toPx(),
        )
    }
}

private fun DrawScope.drawPrismEdge(start: Offset, end: Offset, color: Color) {
    drawLine(color = color.copy(alpha = color.alpha * 0.28f), start = start, end = end, strokeWidth = 3.dp.toPx())
    drawLine(color = color, start = start, end = end, strokeWidth = 0.7.dp.toPx())
}

private fun DrawScope.drawTopLight(width: Float, height: Float, isDark: Boolean) {
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isDark) 0.045f else 0.55f),
                Color.Transparent,
            ),
            startY = 0f,
            endY = height * 0.34f,
        ),
        size = Size(width, height * 0.34f),
    )
}

private fun DrawScope.drawVignette(width: Float, height: Float, tone: BackdropTone) {
    val radius = max(width, height) * 0.78f
    val center = Offset(width * 0.5f, height * 0.44f)
    drawRect(
        brush = Brush.radialGradient(
            0f to Color.Transparent,
            0.58f to Color.Transparent,
            1f to tone.vignette,
            center = center,
            radius = radius,
        ),
        size = Size(width, height),
    )
}
