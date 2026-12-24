package com.batteryscout.app

import com.batteryscout.app.data.BatteryAnalyzer
import com.batteryscout.app.data.model.LogFile
import com.batteryscout.app.data.TrendCalculator
import com.batteryscout.app.data.TrendMetric
import com.batteryscout.app.data.TrendSeedReader
import com.batteryscout.app.data.model.TrendDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/** [TrendCalculator]：范围粒度、点数、cycle 末值、均值聚合与区间摘要。 */
class TrendCalculatorTest {

    /** 构造连续 [count] 天的合成数据：fcc = i+1、cycle = i*10、charges = 2、eff = 90、tAvg = 20 + i*0.5。 */
    private fun syntheticDays(count: Int): List<TrendDay> {
        val start = LocalDate.of(2025, 1, 1)
        return (0 until count).map { i ->
            TrendDay(
                d = start.plusDays(i.toLong()).toString(),
                fcc = i + 1,
                cycle = i * 10,
                tAvg = 20.0 + i * 0.5,
                charges = 2,
                avgW = 1.0 + i * 0.01,
                eff = 90,
            )
        }
    }

    private fun seedFile(): File {
        val candidates = listOf(
            File("src/androidTest/assets/trend_seed.json"),
            File("app/src/androidTest/assets/trend_seed.json"),
            File("../app/src/androidTest/assets/trend_seed.json"),
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("trend_seed.json not found; cwd=${File("").absolutePath}")
    }

    private fun seedDays() = TrendSeedReader.parse(seedFile().readText(Charsets.UTF_8))

    @Test
    fun realDaysReplaceSeedEvenWhenFullCapacityIsMissing() {
        val dir = File(seedFile().parentFile, "sample_logs")
        org.junit.Assume.assumeTrue(dir.isDirectory)
        val logs = (21..24).map { day ->
            val file = File(dir, "mbattery_charger_log_2026_12_$day")
            LogFile(file.name, file.readText(Charsets.UTF_8))
        }
        val days = BatteryAnalyzer.analyze(logs, seedDays()).trend
        val result = TrendCalculator.calculate(days, 4, TrendMetric.FCC)
        assertEquals(listOf("2026-12-22"), result.series.map { it.d })
        assertEquals(1, result.validDays)
        assertEquals(4, TrendCalculator.calculate(days, 7, TrendMetric.FCC).validDays)

        val temperature = TrendCalculator.calculate(days, 4, TrendMetric.T_AVG)
        assertEquals(listOf(30.2, 29.2, 30.9, 29.1), temperature.series.map { it.y })
        assertEquals(4, temperature.summary.partialTemperatureDays)
        assertEquals(listOf(1.64, 1.46, 1.47, 1.26), TrendCalculator.series(days, 4, TrendMetric.AVG_W).map { it.y })
        assertEquals(listOf(1311.0, 1312.0, 1313.0, 1314.0), TrendCalculator.series(days, 4, TrendMetric.CYCLE).map { it.y })
    }

    @Test
    fun temperatureCoverageDistinguishesMissingPartialFullAndLegacyDays() {
        val days = syntheticDays(4)
        val samples = listOf(
            days[0].copy(tAvg = 99.0, coverageMinutes = 0),
            days[1].copy(tAvg = 0.0, coverageMinutes = 1),
            days[2].copy(tAvg = 25.0, coverageMinutes = 1440),
            days[3].copy(tAvg = 35.0, coverageMinutes = -1),
        )
        val result = TrendCalculator.calculate(samples, 7, TrendMetric.T_AVG)
        assertEquals(listOf(0.0, 25.0, 35.0), result.series.map { it.y })
        assertEquals(3, result.validDays)
        assertEquals(3, result.summary.temperatureDays)
        assertEquals(1, result.summary.partialTemperatureDays)
        assertEquals(1, result.summary.unknownCoverageDays)
        assertEquals(35.0, requireNotNull(result.summary.maxDayTemp), 0.0)
        val missing = TrendCalculator.calculate(samples.take(1), 7, TrendMetric.T_AVG)
        assertNull(missing.stats)
        assertNull(missing.summary.maxDayTemp)
        assertEquals(0, missing.validDays)
    }

    @Test
    fun baselineExcludesLatestReliableDayAndUsesAtMostThirtyPreviousReliableDays() {
        val days = syntheticDays(70).mapIndexed { i, day ->
            day.copy(resistance = if (i % 2 == 0) 100 + i / 2 else null)
        }
        assertNull(TrendCalculator.resistanceBaseline(days.take(10)))
        assertEquals(102.0, requireNotNull(TrendCalculator.resistanceBaseline(days.take(12))), 0.0)
        // 最新可靠值 134 不参与，之前 30 个可靠值为 104..133。
        assertEquals(118.5, requireNotNull(TrendCalculator.resistanceBaseline(days.reversed())), 0.0)
    }

    @Test
    fun rangesAndGranularityMapping() {
        assertEquals(listOf(7, 30, 90, 365), TrendCalculator.RANGES)


        assertEquals("按天", TrendCalculator.granularityLabel(7))
        assertEquals("按天", TrendCalculator.granularityLabel(30))
        assertEquals("按周", TrendCalculator.granularityLabel(90))
        assertEquals("按月", TrendCalculator.granularityLabel(365))
    }

    @Test
    fun sevenCalendarDaysIncludeLeapDayAndExcludeOlderRecords() {
        val days = syntheticDays(3).mapIndexed { index, day ->
            day.copy(d = listOf("2024-02-28", "2024-02-29", "2024-03-06")[index])
        }
        val result = TrendCalculator.calculate(days.reversed(), 7, TrendMetric.FCC)
        assertEquals("2024-02-29", result.rangeStartDay)
        assertEquals("2024-03-06", result.rangeEndDay)
        assertEquals(listOf(0, 6), result.series.map { it.x })
        assertEquals(listOf(2.0, 3.0), result.series.map { it.y })
        assertEquals(4, result.summary.totalCharges)
        assertEquals(10, result.summary.cycleDelta)
        assertEquals(days.takeLast(1), TrendCalculator.slice(days, 1))
        assertTrue(TrendCalculator.slice(days, 0).isEmpty())
    }

    @Test
    fun missingDaysDoNotShiftWeeklyOrMonthlyBuckets() {
        val days = syntheticDays(365)
        val weekly = TrendCalculator.series(listOf(days[0], days[6], days[14], days[89]), 90, TrendMetric.CYCLE)
        assertEquals(listOf(0, 2, 12), weekly.map { it.x })
        assertEquals(listOf(60.0, 140.0, 890.0), weekly.map { it.y })

        val monthly = TrendCalculator.series(listOf(days[0], days[29], days[31], days[364]), 365, TrendMetric.FCC)
        assertEquals(listOf(0, 1, 11), monthly.map { it.x })
        assertEquals(listOf(15.5, 32.0, 365.0), monthly.map { it.y })
    }

    @Test
    fun missingFccAndEfficiencyDoNotDiluteBucketsOrSummary() {
        val days = syntheticDays(90)
        val sparse = listOf(
            days[0].copy(fcc = 0, eff = 0),
            days[1].copy(eff = 80),
            days[3],
            days[89].copy(fcc = 0, eff = 0),
        )
        val result = TrendCalculator.calculate(sparse, 90, TrendMetric.FCC)
        assertEquals(3.0, result.series.single().y, 0.0)
        assertEquals(days[1].d, result.series.single().d)
        assertEquals(days[89].d, result.rangeEndDay)
        assertEquals("01-04", result.xLabels.last())
        assertEquals(85.0, TrendCalculator.series(sparse, 90, TrendMetric.EFF).single().y, 0.0)
        assertEquals(85, result.summary.avgEff)
        assertEquals(8, result.summary.totalCharges)
        assertEquals(890, result.summary.cycleDelta)
    }

    @Test
    fun allMissingSamplesLeaveEmptySeriesButKeepValidZerosForOtherMetrics() {
        val days = syntheticDays(2).map { it.copy(fcc = 0, eff = 0, charges = 0) }
        for (metric in listOf(TrendMetric.FCC, TrendMetric.EFF)) {
            val result = TrendCalculator.calculate(days, 7, metric)
            assertTrue(result.series.isEmpty())
            assertEquals(listOf("", "", ""), result.xLabels)
            assertNull(result.summary.avgEff)
            assertEquals(10, result.summary.cycleDelta)
        }
        assertEquals(listOf(0.0, 0.0), TrendCalculator.series(days, 7, TrendMetric.CHARGES).map { it.y })
    }

    @Test
    fun pointCountsOnSynthetic365Days() {
        val days = syntheticDays(365)

        val r7 = TrendCalculator.calculate(days, 7, TrendMetric.FCC)
        assertEquals(7, r7.series.size)
        assertEquals("按天", r7.granularity)

        val r30 = TrendCalculator.calculate(days, 30, TrendMetric.FCC)
        assertEquals(30, r30.series.size)
        assertEquals("按天", r30.granularity)

        // 90 天 / 7 天每桶 = 12 整桶 + 6 天余桶 = 13 点
        val r90 = TrendCalculator.calculate(days, 90, TrendMetric.FCC)
        assertEquals(13, r90.series.size)
        assertEquals("按周", r90.granularity)

        // 完整自然年包含 12 个自然月
        val r365 = TrendCalculator.calculate(days, 365, TrendMetric.FCC)
        assertEquals(12, r365.series.size)
        assertEquals("按月", r365.granularity)

        // 桶序号连续、首日标签递增
        assertEquals(listOf(0, 1, 2), r365.series.take(3).map { it.x })
        assertEquals(days.takeLast(365).first().d, r365.rangeStartDay)
        assertEquals(days.last().d, r365.rangeEndDay)
    }

    @Test
    fun pointCountsOnSeedJson() {
        val seed = seedDays()
        assertEquals(365, seed.size)
        assertEquals("2025-12-25", seed.first().d)
        assertEquals("2026-12-24", seed.last().d)

        assertEquals(7, TrendCalculator.calculate(seed, 7, TrendMetric.FCC).series.size)
        assertEquals(30, TrendCalculator.calculate(seed, 30, TrendMetric.FCC).series.size)
        assertEquals(13, TrendCalculator.calculate(seed, 90, TrendMetric.FCC).series.size)
        assertEquals(13, TrendCalculator.calculate(seed, 365, TrendMetric.FCC).series.size)

        val r365 = TrendCalculator.calculate(seed, 365, TrendMetric.CYCLE)
        assertEquals("按月", r365.granularity)
        assertEquals(1314.0, r365.series.last().y, 0.0) // 最后一天 2026-12-24 cycle=1314
        assertEquals(1314.0, requireNotNull(r365.stats).last, 0.0)
    }

    @Test
    fun cycleTakesLastValueInsideBucket() {
        val days = syntheticDays(90)

        // 7 天按天：每天一个点，cycle = i*10
        val r7 = TrendCalculator.calculate(days, 7, TrendMetric.CYCLE)
        assertEquals(listOf(830.0, 840.0, 850.0, 860.0, 870.0, 880.0, 890.0), r7.series.map { it.y })

        // 90 天按周：每桶取最后一天（第 7/14/.../84 天），最后一桶只有 6 天，取第 89 天
        val r90 = TrendCalculator.calculate(days, 90, TrendMetric.CYCLE)
        assertEquals(13, r90.series.size)
        assertEquals(60.0, r90.series.first().y, 0.0) // 第 6 天 cycle = 60
        assertEquals(130.0, r90.series[1].y, 0.0) // 第 13 天 cycle = 130
        assertEquals(890.0, r90.series.last().y, 0.0) // 第 89 天 cycle = 890
    }

    @Test
    fun averagesAreComputedPerBucket() {
        val days = syntheticDays(90)

        // 7 天按天：末值为最后 7 天 fcc = 84..90
        val r7 = TrendCalculator.calculate(days, 7, TrendMetric.FCC)
        assertEquals(listOf(84.0, 85.0, 86.0, 87.0, 88.0, 89.0, 90.0), r7.series.map { it.y })

        // 90 天按周：第一个桶 fcc 1..7 均值 4；最后一桶 85..90 均值 87.5
        val r90 = TrendCalculator.calculate(days, 90, TrendMetric.FCC)
        assertEquals(4.0, r90.series.first().y, 1e-9)
        assertEquals(87.5, r90.series.last().y, 1e-9)

        // 90 天 tAvg 均值：第一个桶 (20.0..23.0) 均值 21.5
        val rTemp = TrendCalculator.calculate(days, 90, TrendMetric.T_AVG)
        assertEquals(21.5, rTemp.series.first().y, 1e-9)
        // 最后桶 tAvg：i=84..89 → 62.0..64.5 均值 63.25
        assertEquals(63.25, rTemp.series.last().y, 1e-9)

        // 365 天按月：第一个桶 fcc 1..31 均值 16
        val r365 = TrendCalculator.calculate(syntheticDays(365), 365, TrendMetric.FCC)
        assertEquals(16.0, r365.series.first().y, 1e-9)
        // 最后一桶 12 月 fcc 335..365 → 均值 350
        assertEquals(350.0, r365.series.last().y, 1e-9)
    }

    @Test
    fun averageIgnoresLeadingPartialWindow() {
        // 仅 10 天数据查 30 天：取全部 10 天，按天聚合为 10 点
        val days = syntheticDays(10)
        val result = TrendCalculator.calculate(days, 30, TrendMetric.FCC)
        assertEquals(10, result.series.size)
        assertEquals(1.0, result.series.first().y, 1e-9)
        assertEquals(10.0, result.series.last().y, 1e-9)
    }

    @Test
    fun statsAndSummaryMatchAggregates() {
        val days = syntheticDays(30)
        val result = TrendCalculator.calculate(days, 30, TrendMetric.FCC)

        val stats = requireNotNull(result.stats)
        assertEquals(1.0, stats.first, 1e-9)
        assertEquals(30.0, stats.last, 1e-9)
        assertEquals(30.0, stats.max, 1e-9)
        assertEquals(1.0, stats.min, 1e-9)
        assertEquals(29.0, stats.change, 1e-9)

        // 区间摘要：charges 每天 2 → 30 天 60；cycle 从 0 到 290 → +290；eff 均 90；最高日均温 34.5
        val summary = result.summary
        assertEquals(60, summary.totalCharges)
        assertEquals(290, summary.cycleDelta)
        assertEquals(90, summary.avgEff)
        assertEquals(34.5, requireNotNull(summary.maxDayTemp), 1e-9)
        assertEquals("2025-01-01", result.rangeStartDay)
        assertEquals("2025-01-30", result.rangeEndDay)
    }

    @Test
    fun xLabelsHaveThreeEntries() {
        val result = TrendCalculator.calculate(syntheticDays(365), 365, TrendMetric.FCC)
        assertEquals(3, result.xLabels.size)
        assertTrue(result.xLabels.all { it.matches(Regex("\\d{2}-\\d{2}")) })
        assertEquals(listOf("01-01", "07-01", "12-31"), result.xLabels)
        assertEquals("2025-12-01", result.series.last().d)
    }

    @Test
    fun emptyDataReturnsEmptyResult() {
        val result = TrendCalculator.calculate(emptyList(), 365, TrendMetric.FCC)
        assertTrue(result.series.isEmpty())
        assertNull(result.stats)
        assertNull(result.summary.totalCharges)
        assertEquals("", result.rangeStartDay)
        assertEquals("", result.rangeEndDay)
    }

    @Test
    fun customRangeAnchorsWeeklyBucketsToSelectionAndExcludesLaterLogs() {
        val days = syntheticDays(100)
        val result = TrendCalculator.calculate(
            listOf(days[29], days[33], days[37], days[61], days[99]),
            LocalDate.parse("2025-01-31"), LocalDate.parse("2025-03-02"), TrendMetric.CYCLE,
        )
        assertEquals(31, result.range)
        assertEquals("按周", result.granularity)
        assertEquals("2025-01-31", result.rangeStartDay)
        assertEquals("2025-03-02", result.rangeEndDay)
        assertEquals(listOf(0, 1), result.series.map { it.x })
        assertEquals(4, result.summary.totalCharges)
    }

    @Test
    fun singleDateAndEmptySelectionDoNotInventValues() {
        val day = syntheticDays(1).single().copy(avgW = 0.0, tAvg = Double.NaN, eff = 0)
        val start = LocalDate.parse(day.d)
        val result = TrendCalculator.calculate(listOf(day), start, start, TrendMetric.AVG_W)
        assertEquals(1, result.range)
        assertNull(result.stats)
        assertNull(result.summary.avgEff)
        assertNull(result.summary.cycleDelta)
        assertNull(result.summary.maxDayTemp)
        assertEquals(2, result.summary.totalCharges)
        val gap = TrendCalculator.calculate(listOf(day), start.plusDays(1), start.plusDays(91), TrendMetric.FCC)
        assertEquals("按月", gap.granularity)
        assertNull(gap.stats)
        assertNull(gap.summary.totalCharges)
    }
}
