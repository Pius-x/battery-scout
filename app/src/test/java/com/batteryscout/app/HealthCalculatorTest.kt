package com.batteryscout.app

import com.batteryscout.app.data.HealthCalculator
import org.junit.Assert.assertEquals
import org.junit.Test

/** 健康度计算：FCC 2900 mAh 在不同设计容量下的百分比与评级。 */
class HealthCalculatorTest {

    @Test
    fun defaultDesignCapacity3200Gives906Percent() {
        // 2900 / 3200 = 90.625% → 保留 1 位小数 90.6%
        assertEquals(90.6, HealthCalculator.percent(2900, 3200), 1e-9)
        assertEquals(90.625, HealthCalculator.rawPercent(2900, 3200), 1e-9)

        val rating = HealthCalculator.rating(2900, 3200)
        assertEquals("ok", rating.level)
        assertEquals("健康", rating.label)
    }

    @Test
    fun designCapacity3600Gives806PercentAndFairRating() {
        // 2900 / 3600 = 80.555...% → 80.6%
        assertEquals(80.6, HealthCalculator.percent(2900, 3600), 1e-9)
        assertEquals(80.55555555555556, HealthCalculator.rawPercent(2900, 3600), 1e-6)

        val rating = HealthCalculator.rating(2900, 3600)
        assertEquals("caution", rating.level)
        assertEquals("尚可", rating.label)
    }

    @Test
    fun percentRoundsHalfUpToOneDecimal() {
        // 2900 / 2900 = 100.0；2900 / 4000 = 72.5；2900 / 5800 = 50.0
        assertEquals(100.0, HealthCalculator.percent(2900, 2900), 1e-9)
        assertEquals(72.5, HealthCalculator.percent(2900, 4000), 1e-9)
        assertEquals(50.0, HealthCalculator.percent(2900, 5800), 1e-9)
    }

    @Test
    fun ratingUsesRawPercentNotRoundedDisplayValue() {
        // 2900 / 3627 = 79.955...%：展示值取整为 80.0%，但原始百分比 < 80，评级应为「明显衰减」
        assertEquals(80.0, HealthCalculator.percent(2900, 3627), 1e-9)
        assertEquals(79.9559, HealthCalculator.rawPercent(2900, 3627), 1e-3)

        val rating = HealthCalculator.rating(2900, 3627)
        assertEquals("warn", rating.level)
        assertEquals("明显衰减", rating.label)
    }

    @Test
    fun nonPositiveDesignCapacityDoesNotCrash() {
        assertEquals(0.0, HealthCalculator.percent(2900, 0), 0.0)
        assertEquals(0.0, HealthCalculator.rawPercent(2900, 0), 0.0)
        assertEquals("数据不足", HealthCalculator.rating(2900, 0).label)
    }
}
