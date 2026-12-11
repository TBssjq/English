package com.ssjq.english.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * 棱镜光学层。
 *
 * 借鉴 obsidian-prism 的做法：玻璃本身只负责模糊与折射，色散、镜面高光与焦散
 * 全部作为独立的绘制层叠加在表面之上，并且只跟随触点出现。
 * 触点之外的地方保持干净的边框，靠近之后边缘依次亮起白、钴蓝、鸢尾紫、珊瑚红、琥珀黄。
 */

/** 棱镜四色：暗色与亮色各一套，取自参考实现的 --ag-prism-* 变量 */
@Immutable
data class PrismColors(
    val cobalt: Color,
    val iris: Color,
    val coral: Color,
    val amber: Color,
)

private val DarkPrismColors = PrismColors(
    cobalt = Color(0xFF4285F4),
    iris = Color(0xFF9B72CB),
    coral = Color(0xFFEA4335),
    amber = Color(0xFFFBBC04),
)

private val LightPrismColors = PrismColors(
    cobalt = Color(0xFF2563EB),
    iris = Color(0xFF7C3AED),
    coral = Color(0xFFEA4335),
    amber = Color(0xFFD97706),
)

fun prismColors(isDark: Boolean): PrismColors = if (isDark) DarkPrismColors else LightPrismColors

/** 色散边缘的作用半径：触点离表面超过这个距离就整圈不画 */
private val RimReach = 240.dp

/** 焦散扫光时长与缓动，对应参考实现里的 cubic-bezier(.22,1,.36,1) */
private const val CausticDurationMillis = 880
private val CausticEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/** 焦散薄膜的倾斜角：参考实现里是 115 度的线性渐变 */
private const val CausticTiltDegrees = 115.0

/**
 * 单个玻璃面启用的棱镜光学项。
 *
 * 静态项（顶部柔光与顶边高光）由 [GlassQuality.prismEnabled] 统一控制，这里只描述跟随触点的三项。
 */
@Immutable
data class PrismSpec(
    /** 触点附近的色散边缘 */
    val rim: Boolean = true,
    /** 按下时整圈亮起的锥形棱镜环 */
    val ring: Boolean = false,
    /** 按下瞬间从左扫到右的焦散光带 */
    val caustic: Boolean = false,
    /** 抬手后从触点扩散开的液态涟漪 */
    val ripple: Boolean = false,
) {
    companion object {
        val None = PrismSpec(rim = false, ring = false, caustic = false, ripple = false)
    }
}

/**
 * 单个玻璃面的棱镜焦点。
 *
 * 触点落在本面上时记录本地坐标并点亮色散边缘，按下瞬间跑一次焦散扫光，抬手后边缘淡出。
 * 焦点只在本面范围内更新，别的玻璃面不会跟着重绘。
 */
class PrismFocus(private val animationScope: CoroutineScope) {

    private val intensityAnimation = Animatable(0f)
    private val causticAnimation = Animatable(0f)
    private val rippleAnimation = Animatable(0f)

    private var point by mutableStateOf(Offset.Zero)

    /** 触点在本面坐标系里的位置 */
    val pointer: Offset get() = point

    /** 色散边缘强度：0 为完全熄灭，1 为完全点亮 */
    val intensity: Float get() = intensityAnimation.value

    /** 焦散扫光进度：0 与 1 都不绘制，中途为光带所在位置 */
    val caustic: Float get() = causticAnimation.value

    /** 液态涟漪进度：抬手后 0 到 1 扩散一次 */
    val ripple: Float get() = rippleAnimation.value

    /**
     * 在 Initial 阶段旁路观察本面收到的指针事件。
     *
     * 不消费任何事件，子节点的点击、拖动与列表滚动都照常工作。
     */
    suspend fun track(scope: PointerInputScope) {
        scope.awaitPointerEventScope {
            var pressed = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull() ?: continue
                if (!change.pressed) {
                    if (pressed) {
                        pressed = false
                        animationScope.launch {
                            intensityAnimation.animateTo(0f, tween(360, easing = LinearOutSlowInEasing))
                        }
                        animationScope.launch {
                            rippleAnimation.snapTo(0f)
                            rippleAnimation.animateTo(
                                1f,
                                tween(620, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)),
                            )
                        }
                    }
                    continue
                }
                point = change.position
                if (!pressed) {
                    pressed = true
                    animationScope.launch {
                        intensityAnimation.animateTo(1f, tween(160, easing = FastOutSlowInEasing))
                    }
                    animationScope.launch {
                        causticAnimation.snapTo(0f)
                        causticAnimation.animateTo(
                            1f,
                            tween(CausticDurationMillis, easing = CausticEasing),
                        )
                    }
                }
            }
        }
    }
}

/** 每个玻璃面一份焦点，动画跑在当前组合的协程作用域里，随玻璃面一起取消 */
@Composable
fun rememberPrismFocus(): PrismFocus {
    val animationScope = rememberCoroutineScope()
    return remember(animationScope) { PrismFocus(animationScope) }
}

/** 把棱镜焦点挂到玻璃面上：只旁路观察指针，不拦截任何手势 */
fun Modifier.prismFocus(focus: PrismFocus): Modifier =
    this.pointerInput(focus) { focus.track(this) }

/**
 * 触点附近的色散边缘。
 *
 * 以触点为圆心画一圈径向渐变描边，靠近触点的边段依次呈现白、钴蓝、鸢尾紫、珊瑚红、琥珀黄。
 * 触点离表面超过作用半径时整圈不画，与参考实现一致。
 *
 * 玻璃层本身按形状裁切，描边落在形状上的那一半会被裁掉，所以线宽取参考值的两倍。
 */
fun DrawScope.drawPrismRim(
    shape: Shape,
    pointer: Offset,
    intensity: Float,
    colors: PrismColors,
    isDark: Boolean,
) {
    if (intensity <= 0.01f) return
    val radius = RimReach.toPx()
    val dx = max(0f, max(-pointer.x, pointer.x - size.width))
    val dy = max(0f, max(-pointer.y, pointer.y - size.height))
    if (dx * dx + dy * dy >= radius * radius) return

    val stops = rimStops(colors, isDark)
    val alpha = (if (isDark) intensity else intensity * 0.86f).coerceIn(0f, 1f)
    drawOutline(
        outline = shape.createOutline(size, layoutDirection, this),
        brush = Brush.radialGradient(*stops.toTypedArray(), center = pointer, radius = radius),
        alpha = alpha,
        style = Stroke(width = (if (isDark) 2.9.dp else 3.1.dp).toPx()),
    )
    // 触点附近的一小团柔光，让边缘亮起时表面也有一圈淡淡的折射感
    val glowRadius = radius * 0.34f
    drawCircle(
        brush = Brush.radialGradient(
            0f to Color.White.copy(alpha = 0.11f * intensity),
            0.55f to Color.White.copy(alpha = 0.03f * intensity),
            1f to Color.Transparent,
            center = pointer,
            radius = glowRadius,
        ),
        radius = glowRadius,
        center = pointer,
    )
}

/** 色散边缘的色标：暗色从白起步，亮色从青蓝起步，终点都是琥珀色淡出 */
private fun rimStops(colors: PrismColors, isDark: Boolean): List<Pair<Float, Color>> =
    if (isDark) {
        listOf(
            0f to Color.White.copy(alpha = 0.96f),
            0.24f to colors.cobalt,
            0.5f to colors.iris,
            0.74f to colors.coral,
            0.92f to colors.amber,
            1f to colors.amber.copy(alpha = 0f),
        )
    } else {
        listOf(
            0f to Color(0xFF0EA5E9),
            0.24f to colors.cobalt,
            0.5f to colors.iris,
            0.76f to Color(0xFFE11D48),
            0.92f to colors.amber,
            1f to colors.amber.copy(alpha = 0f),
        )
    }

/**
 * 按下时整圈亮起的锥形棱镜环。
 *
 * 参考实现里是 from 225deg 的锥形渐变；Compose 的 sweepGradient 从 3 点方向起算，
 * 这里按 5 度一格采样并做相邻色标插值，起点与色相过渡都与参考实现一致。
 */
fun DrawScope.drawPrismRing(
    shape: Shape,
    alpha: Float,
    colors: PrismColors,
    isDark: Boolean,
) {
    if (alpha <= 0.01f) return
    val cssStops = if (isDark) {
        listOf(
            0f to colors.cobalt.copy(alpha = 0.32f),
            68f to colors.cobalt,
            138f to colors.iris,
            208f to colors.coral,
            274f to colors.amber,
            326f to Color.White,
            360f to colors.cobalt.copy(alpha = 0.32f),
        )
    } else {
        listOf(
            0f to colors.cobalt.copy(alpha = 0.34f),
            72f to colors.cobalt,
            152f to colors.iris,
            232f to Color(0xFFDC2626),
            308f to colors.amber,
            360f to colors.cobalt.copy(alpha = 0.34f),
        )
    }
    val ringStops = conicStops(cssStops, startDeg = 225f)
    drawOutline(
        outline = shape.createOutline(size, layoutDirection, this),
        brush = Brush.sweepGradient(
            *ringStops.toTypedArray(),
            center = Offset(size.width / 2f, size.height / 2f),
        ),
        alpha = alpha.coerceIn(0f, 1f),
        style = Stroke(width = 3.dp.toPx()),
    )
}

/**
 * 把 CSS 的 conic-gradient 色标换算成 Compose 的 sweepGradient 色标。
 *
 * CSS 的角度从 12 点方向起算、顺时针为正；Compose 的 sweepGradient 从 3 点方向起算。
 */
private fun conicStops(
    cssStops: List<Pair<Float, Color>>,
    startDeg: Float,
    samples: Int = 72,
): List<Pair<Float, Color>> {
    val stops = ArrayList<Pair<Float, Color>>(samples + 1)
    val step = 360f / samples
    for (index in 0..samples) {
        val cssDeg = (index * step + 90f - startDeg).mod(360f)
        stops += (index.toFloat() / samples) to colorAt(cssStops, cssDeg)
    }
    return stops
}

private fun colorAt(stops: List<Pair<Float, Color>>, deg: Float): Color {
    if (deg <= stops.first().first) return stops.first().second
    if (deg >= stops.last().first) return stops.last().second
    for (index in 0 until stops.lastIndex) {
        val (from, fromColor) = stops[index]
        val (to, toColor) = stops[index + 1]
        if (deg in from..to) {
            return lerpColor(fromColor, toColor, ((deg - from) / (to - from)).coerceIn(0f, 1f))
        }
    }
    return stops.last().second
}

/**
 * 焦散扫光。
 *
 * 一条占表面宽度 38% 的光带从左扫到右：顶边一条亮线，加一层 115 度倾斜的色散薄膜。
 * 进度为 0 与 1 时光带整体落在表面之外，不绘制任何内容。
 */
fun DrawScope.drawPrismCaustic(
    progress: Float,
    colors: PrismColors,
    isDark: Boolean,
) {
    if (progress <= 0f || progress >= 1f) return
    val bandWidth = size.width * 0.38f
    val wash = causticWash(colors, isDark)
    val line = causticLine(colors, isDark)
    val tilt = Math.toRadians(CausticTiltDegrees)
    val directionX = sin(tilt).toFloat()
    val directionY = -cos(tilt).toFloat()
    val length = bandWidth * abs(directionX) + size.height * abs(directionY)
    val centerX = bandWidth / 2f
    val centerY = size.height / 2f
    translate(lerp(-bandWidth, size.width, progress), 0f) {
        drawRect(
            brush = Brush.linearGradient(
                *wash.toTypedArray(),
                start = Offset(centerX - directionX * length / 2f, centerY - directionY * length / 2f),
                end = Offset(centerX + directionX * length / 2f, centerY + directionY * length / 2f),
            ),
            size = Size(bandWidth, size.height),
        )
        drawRect(
            brush = Brush.horizontalGradient(*line.toTypedArray(), startX = 0f, endX = bandWidth),
            size = Size(bandWidth, 1.dp.toPx()),
        )
    }
}

private fun causticWash(colors: PrismColors, isDark: Boolean): List<Pair<Float, Color>> {
    val mid = if (isDark) {
        listOf(
            colors.cobalt.copy(alpha = 0.18f),
            colors.iris.copy(alpha = 0.20f),
            Color.White.copy(alpha = 0.24f),
            colors.coral.copy(alpha = 0.16f),
            colors.amber.copy(alpha = 0.18f),
        )
    } else {
        listOf(
            colors.cobalt.copy(alpha = 0.22f),
            colors.iris.copy(alpha = 0.24f),
            // 亮色模式下没有白色高光可借，用一段清透的青色补足中间色标
            Color(0xFF7DD3FC).copy(alpha = 0.30f),
            colors.coral.copy(alpha = 0.20f),
            colors.amber.copy(alpha = 0.22f),
        )
    }
    return listOf(
        0.08f to Color.Transparent,
        0.28f to mid[0],
        0.40f to mid[1],
        0.50f to mid[2],
        0.62f to mid[3],
        0.74f to mid[4],
        0.92f to Color.Transparent,
    )
}

private fun causticLine(colors: PrismColors, isDark: Boolean): List<Pair<Float, Color>> =
    if (isDark) {
        listOf(
            0f to Color.Transparent,
            0.38f to Color(0xFF8CE0FF).copy(alpha = 0.8f),
            0.5f to Color.White.copy(alpha = 0.96f),
            0.62f to colors.amber.copy(alpha = 0.7f),
            1f to Color.Transparent,
        )
    } else {
        listOf(
            0f to Color.Transparent,
            0.32f to colors.cobalt.copy(alpha = 0.88f),
            0.46f to colors.iris.copy(alpha = 0.92f),
            0.6f to colors.coral.copy(alpha = 0.88f),
            0.72f to colors.amber.copy(alpha = 0.88f),
            1f to Color.Transparent,
        )
    }

/**
 * 顶部柔光：模拟光从上方打在玻璃上。
 *
 * 参考实现把它铺在接近不透明的面板上，这里的玻璃是半透明的，
 * 强度按透明度等比收窄，避免把下层内容洗白。
 */
fun DrawScope.drawPrismSheen(isDark: Boolean) {
    val span = size.height * if (isDark) 0.52f else 0.6f
    val stops = if (isDark) {
        listOf(
            0f to Color(0xFFB6CEFF).copy(alpha = 0.06f),
            0.22f / 0.52f to Color.White.copy(alpha = 0.015f),
            1f to Color.Transparent,
        )
    } else {
        listOf(
            0f to Color.White.copy(alpha = 0.26f),
            0.32f / 0.6f to Color.White.copy(alpha = 0.09f),
            1f to Color.Transparent,
        )
    }
    drawRect(
        brush = Brush.verticalGradient(*stops.toTypedArray(), startY = 0f, endY = span),
        size = Size(size.width, span),
    )
}

/** 顶边的一像素高光：玻璃厚度感的关键，参考实现里是 inset 0 1px 0 的白色细线 */
fun DrawScope.drawPrismSpecular(isDark: Boolean) {
    drawRect(
        color = Color.White.copy(alpha = if (isDark) 0.094f else 0.94f),
        size = Size(size.width, 1.dp.toPx()),
    )
}

/**
 * 抬手涟漪：两道从触点扩散的细环，外层取棱镜色，内层取白色高光。
 * 半径按表面长边扩散，透明度随进度衰减，绘制在玻璃裁切范围内。
 */
fun DrawScope.drawPrismRipple(
    center: Offset,
    progress: Float,
    colors: PrismColors,
    isDark: Boolean,
) {
    if (progress <= 0.01f || progress >= 0.99f) return
    val maxRadius = max(size.width, size.height) * 0.62f
    val fade = (1f - progress)
    val radius = maxRadius * progress
    drawCircle(
        color = Color.White.copy(alpha = (if (isDark) 0.42f else 0.55f) * fade),
        radius = radius,
        center = center,
        style = Stroke(width = 1.4.dp.toPx()),
    )
    drawCircle(
        color = colors.cobalt.copy(alpha = (if (isDark) 0.34f else 0.24f) * fade),
        radius = radius * 0.92f,
        center = center,
        style = Stroke(width = 1.dp.toPx()),
    )
}

/**
 * 玻璃面表面上的整层棱镜光学。
 *
 * 在 `drawBackdrop` 的 `onDrawSurface` 里调用：静态项无条件绘制，跟随触点的项目按 [spec] 取舍。
 */
fun DrawScope.drawPrismLayers(
    shape: Shape,
    focus: PrismFocus?,
    spec: PrismSpec,
    colors: PrismColors,
    isDark: Boolean,
) {
    drawPrismSheen(isDark)
    drawPrismSpecular(isDark)
    if (focus == null) return
    if (spec.rim) drawPrismRim(shape, focus.pointer, focus.intensity, colors, isDark)
    if (spec.ring) drawPrismRing(shape, focus.intensity, colors, isDark)
    if (spec.caustic) drawPrismCaustic(focus.caustic, colors, isDark)
    if (spec.ripple) drawPrismRipple(focus.pointer, focus.ripple, colors, isDark)
}
