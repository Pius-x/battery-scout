package com.batteryscout.app

import com.batteryscout.app.data.ThresholdRules
import com.batteryscout.app.data.ThresholdRules.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ThresholdRulesTest {
    private fun labels(kind: Kind, vararg cases: Pair<Number, String>) {
        for ((value, label) in cases) {
            assertEquals("$kind: $value", label, ThresholdRules.judge(kind, value)?.label)
        }
    }

    @Test
    fun everyMetricHasAnExplanationAndRejectsMissingValues() {
        for (kind in Kind.entries) {
            val bands = ThresholdRules.bands(kind)
            assertEquals(bands.size, bands.map { it.range }.toSet().size)
            assertNotEquals("", kind.description)
            assertNull(ThresholdRules.judge(kind, null))
            assertNull(ThresholdRules.judge(kind, Double.NaN))
            assertNull(ThresholdRules.judge(kind, Double.POSITIVE_INFINITY))
        }
    }

    @Test
    fun healthAndConfidenceAreIndependent() {
        labels(Kind.HEALTH, 0 to "数据不足", 69.9 to "严重衰减", 70 to "明显衰减", 79.99 to "明显衰减",
            80 to "尚可", 85 to "良好", 90 to "健康", 95 to "优秀", 105 to "优秀", 105.01 to "核对容量")
        assertEquals("数据不足", ThresholdRules.healthConfidence(0).label)
        assertEquals("初步估算", ThresholdRules.healthConfidence(2).label)
        assertEquals("多次估算", ThresholdRules.healthConfidence(3).label)
    }

    @Test
    fun cycleCountAloneNeverDiagnosesFailure() {
        labels(Kind.CYCLE, 0 to "低循环", 100 to "低循环", 101 to "较低循环", 301 to "中等循环",
            501 to "较高循环", 801 to "高循环", 1000 to "高循环", 1314 to "超高循环")
        for (band in ThresholdRules.bands(Kind.CYCLE)) assertNotEquals(ThresholdRules.LEVEL_BAD, band.verdict.level)
    }

    @Test
    fun resistanceRequiresComparableSamples() {
        labels(Kind.RESISTANCE, 50 to "很低", 100 to "较低", 150 to "中等", 200 to "偏高", 300 to "较高", 301 to "显著偏高")
        labels(Kind.RESISTANCE_CHANGE, -20 to "稳定", 10 to "稳定", 20 to "轻微上升", 40 to "明显上升", 60 to "大幅上升", 61 to "建议检测")
        assertEquals("可信度较低", ThresholdRules.resistanceEstimate(310, 4).label)
        assertEquals("显著偏高", ThresholdRules.resistanceEstimate(310, 5).label)
    }

    @Test
    fun efficiencyRejectsImpossibleRatios() {
        labels(Kind.EFFICIENCY, 0 to "无效采样", 69.9 to "较低", 70 to "偏低", 80 to "一般", 85 to "良好",
            90 to "优秀", 95 to "很高", 100 to "很高", 1192.3 to "无效采样")
        assertEquals("样本较少", ThresholdRules.stableEfficiency(55.0, 3).label)
        assertEquals("优秀", ThresholdRules.stableEfficiency(90.55, 634).label)
    }

    @Test
    fun temperatureIncludesColdAndUsesSeparateDailyScale() {
        for (kind in listOf(Kind.CHARGE_TEMP, Kind.DISCHARGE_TEMP)) {
            labels(kind, -1 to "极低温", 0 to "低温", 10 to "偏凉", 20 to "舒适", 35 to "温热",
                40 to "偏热", 45 to "高温", 50 to "严重高温")
        }
        assertEquals(ThresholdRules.LEVEL_BAD, ThresholdRules.judge(Kind.CHARGE_TEMP, -5)?.level)
        assertEquals(ThresholdRules.LEVEL_INFO, ThresholdRules.judge(Kind.DISCHARGE_TEMP, -5)?.level)
        labels(Kind.DAILY_TEMP, 0 to "低温", 10 to "偏凉", 20 to "适宜", 30 to "较暖", 35 to "长期偏热", 40 to "持续高温")
    }

    @Test
    fun chargeLevelIncludesZeroAndInvalidReadings() {
        labels(Kind.SOC, -1 to "无效采样", 0 to "电量耗尽", 1 to "极低电量", 5 to "极低电量", 6 to "电量很低",
            10 to "电量很低", 11 to "低电量", 20 to "低电量", 21 to "正常", 79 to "正常", 80 to "高电量", 101 to "无效采样")
    }

    @Test
    fun powerBandsMatchDurationBuckets() {
        listOf(0.0, 0.3, 0.8, 2.0, 4.0, 7.0).forEachIndexed { index, watts ->
            assertEquals(index, ThresholdRules.loadIndex(watts))
            assertEquals(ThresholdRules.bands(Kind.LOAD_POWER)[index].verdict, ThresholdRules.judge(Kind.LOAD_POWER, watts))
        }
        labels(Kind.CHARGE_POWER, 4.9 to "低功率充电", 5 to "普通充电", 10 to "较快充电", 18 to "快充",
            33 to "高功率快充", 65 to "超高功率快充", 100 to "百瓦级快充")
    }
}
