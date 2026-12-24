package com.batteryscout.app.ui.theme

import androidx.compose.ui.graphics.Color
import com.batteryscout.app.data.ThresholdRules
import com.batteryscout.app.data.ThresholdVerdict

/** 健康度评级 + 配色。 */
data class HealthStyle(
    val verdict: ThresholdVerdict,
    val color: Color,
)

/** 评级使用未取整的原始百分比，避免展示舍入导致跨档。 */
fun healthStyle(rawPercent: Double): HealthStyle {
    val verdict = ThresholdRules.health(rawPercent)
    return HealthStyle(verdict = verdict, color = verdict.color())
}
