// Inspired by mochi-compose's Regular / Thick / Frosted material tiers.
// Copyright 2026, mochi-compose contributors
// SPDX-License-Identifier: Apache-2.0

package com.ssjq.english.ui.glass

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 玻璃材质档位：正文卡片使用 Regular，主面板使用 Thick，浮层与菜单使用 Frosted。 */
enum class MochiGlassTier {
    Regular,
    Thick,
    Frosted,
}

data class MochiGlassTierSpec(
    val blurRadius: Dp,
    val lensHeight: Dp,
    val lensAmount: Dp,
    val surfaceAlphaMultiplier: Float,
)

object MochiGlassTiers {

    fun spec(tier: MochiGlassTier): MochiGlassTierSpec = when (tier) {
        MochiGlassTier.Regular -> MochiGlassTierSpec(
            blurRadius = 6.dp,
            lensHeight = 14.dp,
            lensAmount = 26.dp,
            surfaceAlphaMultiplier = 1f,
        )

        MochiGlassTier.Thick -> MochiGlassTierSpec(
            blurRadius = 10.dp,
            lensHeight = 20.dp,
            lensAmount = 36.dp,
            surfaceAlphaMultiplier = 1.55f,
        )

        MochiGlassTier.Frosted -> MochiGlassTierSpec(
            blurRadius = 14.dp,
            lensHeight = 22.dp,
            lensAmount = 42.dp,
            surfaceAlphaMultiplier = 2f,
        )
    }
}
