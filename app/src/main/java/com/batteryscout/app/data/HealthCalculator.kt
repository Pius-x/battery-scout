package com.batteryscout.app.data

/**
 * 电池健康度计算：满电容量 ÷ 设计容量。
 *
 * 与原型 `healthPct(design) = Math.round((FCC / design) * 1000) / 10` 一致，
 * 保留 1 位小数（如 2900 / 3200 → 90.6，2900 / 3600 → 80.6）。
 */
object HealthCalculator {
    /** 健康度百分比（保留 1 位小数）；设计容量非正时返回 0。 */
    fun percent(fcc: Int, designCapacity: Int): Double {
        if (designCapacity <= 0) return 0.0
        return Math.round(fcc / designCapacity.toDouble() * 1000) / 10.0
    }

    /** 未取整的健康度百分比，用于环进度、配色与阈值判定。 */
    fun rawPercent(fcc: Int, designCapacity: Int): Double {
        if (designCapacity <= 0) return 0.0
        return fcc / designCapacity.toDouble() * 100.0
    }

    /**
     * 按原始百分比（未取整）给出评级。
     *
     * 与概览页 / 设置页 / 原型一致：先取 [rawPercent] 再判定，
     * 避免 79.96% 被 [percent] 取整成 80.0% 后错误升档为「尚可」。
     */
    fun rating(fcc: Int, designCapacity: Int): ThresholdVerdict =
        ThresholdRules.health(rawPercent(fcc, designCapacity))
}
