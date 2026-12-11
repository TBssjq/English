// Adapted from mochi-compose (https://github.com/feice11/mochi-compose)
// Copyright 2026, mochi-compose contributors
// SPDX-License-Identifier: Apache-2.0

package com.ssjq.english.ui.motion

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import kotlin.math.PI
import kotlin.math.pow

/**
 * Mochi 的编排 token：位置与尺寸使用弹簧，透明度使用独立的短时长。
 * 同一层变化里的组件共用同一档，避免各自使用不同阻尼与时长。
 */
object MochiMotionTokens {

    /** 页面级：侧推、页签切换、进度值。临界阻尼，response 0.42s。 */
    val Page: FiniteAnimationSpec<Float> = token(0.42f, 1f)

    /** 浮层出现：面板、Toast。response 0.42s，阻尼比 0.86。 */
    val Present: FiniteAnimationSpec<Float> = token(0.42f, 0.86f)

    /** 小浮层弹出：对话框、气泡。response 0.36s，阻尼比 0.78。 */
    val Pop: FiniteAnimationSpec<Float> = token(0.36f, 0.78f)

    /** 控件位移：滑动行、拖动排序、编辑态切换。response 0.34s，阻尼比 0.86。 */
    val Control: FiniteAnimationSpec<Float> = token(0.34f, 0.86f)

    /** 收起与落定：高度、箭头、勾选。response 0.28s，临界阻尼。 */
    val Settle: FiniteAnimationSpec<Float> = token(0.28f, 1f)

    /** 明显回弹：角标、选中框、弹一下。response 0.34s，阻尼比 0.55。 */
    val Bounce: FiniteAnimationSpec<Float> = token(0.34f, 0.55f)

    /** 按下：response 0.22s，阻尼比 0.62。 */
    val PressDown: FiniteAnimationSpec<Float> = token(0.22f, 0.62f)

    /** 松开：response 0.38s，阻尼比 0.62。 */
    val PressRelease: FiniteAnimationSpec<Float> = token(0.38f, 0.62f)

    /** 透明度淡入：150ms。 */
    val Fade: FiniteAnimationSpec<Float> = tween(150, easing = FastOutSlowInEasing)

    /** 透明度淡出：120ms，比淡入短。 */
    val FadeOut: FiniteAnimationSpec<Float> = tween(120, easing = FastOutLinearInEasing)

    private fun token(response: Float, damping: Float): FiniteAnimationSpec<Float> =
        spring(
            dampingRatio = damping,
            stiffness = stiffnessFor(response),
            visibilityThreshold = 0.0005f,
        )

    /** SwiftUI 的 response（一个周期多少秒）换算刚度：k = (2π / response)²。 */
    private fun stiffnessFor(response: Float): Float =
        (2f * PI.toFloat() / response).pow(2)
}
