package com.batteryscout.app

import com.batteryscout.app.data.attention
import com.batteryscout.app.data.BatteryAnalyzer
import com.batteryscout.app.data.TrendSeedReader
import com.batteryscout.app.data.model.BatteryData
import com.batteryscout.app.data.model.DaySummary
import com.batteryscout.app.data.model.LogFile
import com.batteryscout.app.data.model.TrendDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 用 assets/sample_logs 真实样本验证 [BatteryAnalyzer] 的汇总口径。
 *
 * 按原始日志独立复算各指标。
 */
class BatteryAnalyzerTest {

    private fun assetsDir(): File {
        val candidates = listOf(
            File("src/androidTest/assets"),
            File("app/src/androidTest/assets"),
            File("../app/src/androidTest/assets"),
        )
        val assets = candidates.firstOrNull { File(it, "sample_logs").isDirectory }
        org.junit.Assume.assumeNotNull(assets)
        return requireNotNull(assets)
    }

    private fun loadSampleData(): BatteryData {
        val assets = assetsDir()
        val logsDir = File(assets, "sample_logs")
        val files = logsDir.listFiles { f ->
            f.isFile && f.name.startsWith("mbattery_charger_log_")
        }.orEmpty().sortedBy { it.name }.map { LogFile(it.name, it.readText(Charsets.UTF_8)) }
        assertTrue("expected 4 log files, got ${files.size}", files.size == 4)
        val seed = TrendSeedReader.parse(File(assets, "trend_seed.json").readText(Charsets.UTF_8))
        assertEquals(365, seed.size)
        return BatteryAnalyzer.analyze(files, seed)
    }

    @Test
    fun analysisCacheRoundTripPreservesSessionsAndHistory() {
        val result = com.batteryscout.app.data.LoadedLogs(loadSampleData(), emptyList())
        val bytes = java.io.ByteArrayOutputStream()
        java.io.ObjectOutputStream(bytes).use { it.writeObject(result) }
        val restored = java.io.ObjectInputStream(bytes.toByteArray().inputStream()).use { it.readObject() }
        assertEquals(result, restored)
    }

    @Test
    fun summaryMatchesSampleLogs() {
        val data = loadSampleData()
        val s = data.summary

        // 文件 / 行数
        assertEquals(4, s.files)
        assertEquals(5444, s.totalRows)
        assertEquals(4431, s.fgRows)
        assertEquals(970, s.usbRows)
        assertEquals(43, s.chargerRows)
        assertEquals("2026-12-21 08:10:24", s.firstTs)
        assertEquals("2026-12-24 10:12:25", s.lastTs)
        assertEquals(266521L, s.spanSeconds)

        // 容量 / 循环
        assertEquals(2900, s.fcc)
        assertEquals(1, s.fullEvents)
        assertEquals(1309, s.cycleStart)
        assertEquals(1314, s.cycleEnd)

        // 会话
        assertEquals(22, s.sessions)
        assertEquals(21, s.closedSessions)

        // 没有满足 10 秒限制的可靠样本，回退到原估算。
        assertEquals(118, s.internalResist)
        assertEquals(268, s.resistSamples)
        assertEquals(0, s.reliableResistSamples)
        assertEquals(90, s.effMedian)
        assertEquals(84, s.effAvg)
        assertEquals(810, s.effSamples)
        assertEquals(634, s.stableSamples)
        assertEquals(90.5517, s.stableEff!!, 0.0001)
        assertEquals(38, s.chargePeakTemp)
        assertEquals(38, s.dischargePeakTemp)
        assertEquals(listOf(0, 0), s.chargeHotMinutes)
        assertEquals(listOf(0, 0), s.dischargeHotMinutes)
        assertEquals(listOf(468, 993, 818, 543, 169, 53), s.loadMinutes)

        // 电 / 压 / 温极值
        assertEquals(6.0, s.maxI, 0.01)
        assertEquals(3.258, s.minV, 0.0005)
        assertEquals(4.525, s.maxV, 0.0005)
        assertEquals(17, s.minT)
        assertEquals(38, s.maxT)

        // 状态时长（分钟）
        assertEquals(418, s.statusDur.charging)
        assertEquals(3044, s.statusDur.discharging)
        assertEquals(65, s.statusDur.full)

        assertEquals(s.statusDur.discharging, s.loadMinutes.sum())

        // 放电平均电流 / 功率
        assertEquals(0.38, s.avgDischargeI, 0.01)
        assertEquals(1.48, s.avgDischargeW, 0.01)

        // 其它原型字段
        assertEquals(77700, s.ttfMax)
        assertEquals(400440, s.tteMax)
        assertEquals(3528, s.totalChargeMin)
    }

    @Test
    fun latestSnapshotMatchesPrototypeData() {
        val latest = loadSampleData().summary.latest
        assertEquals("2026-12-24 10:12:25", latest.ts)
        assertEquals(26, latest.soc)
        assertEquals("Charging", latest.status)
        assertEquals(2.35, latest.i, 0.001)
        assertEquals(4.06, latest.v, 0.001)
        assertEquals(34, latest.tbat)
        assertEquals(647, latest.cap)
        assertEquals(1314, latest.cycle)
        assertEquals(122, latest.ttfMin)
        assertEquals("PD", latest.type)
    }

    @Test
    fun tempHistCoversEveryFuelGaugeSample() {
        val data = loadSampleData()
        assertEquals(4431, data.tempHist.values.sum())
        assertEquals(4431, data.summary.fgRows)
        assertEquals(17, data.tempHist.keys.min())
        assertEquals(38, data.tempHist.keys.max())
        assertEquals(39, data.tempHist[38])
        assertEquals(34, data.tempHist[17])
    }

    @Test
    fun lowEventsAndCapacityAnomaliesAreIndependent() {
        val events = loadSampleData().lowEvents
        assertEquals(listOf(false, true, false), events.map { it.capacityAnomaly })
        assertEquals(listOf(1, 6, 14), events.map { it.minSoc })
        assertEquals(listOf(105, 1, 35), events.map { it.durMin })
        assertEquals(listOf("12-22 10:15", "12-22 10:56", "12-23 21:06"), events.map { it.start })
        assertEquals(listOf("12-22 12:00", "12-22 10:56", "12-23 21:41"), events.map { it.end })
    }

    @Test
    fun daysMatchUtcPlusEightSampleWindows() {
        // 本地首末燃料样本：按 UTC+8 午夜拆分不超过 300 秒的相邻采样区间。
        val expected = listOf(
            // 08:10:24 → 23:59:24
            DaySummary("2026-12-21", 115, 684, 6, 8, 49, 90, 23, 38, 30.2, listOf(1309, 1311), 949, 805),
            // 00:00:05 → 23:59:21
            DaySummary("2026-12-22", 135, 852, 59, 7, 1, 100, 17, 38, 29.2, listOf(1311, 1312), 1311, 1046),
            // 00:00:02 → 23:59:22
            DaySummary("2026-12-23", 163, 1087, 0, 5, 14, 89, 20, 38, 30.9, listOf(1312, 1313), 1557, 1250),
            // 00:00:03 → 10:12:25
            DaySummary("2026-12-24", 5, 421, 0, 2, 26, 84, 22, 36, 29.1, listOf(1313, 1314), 614, 427),
        )
        assertEquals(expected, loadSampleData().days)
    }

    @Test
    fun sessionsMatchPrototypeData() {
        val data = loadSampleData()
        val sessions = data.sessions
        assertEquals(22, sessions.size)

        val first = sessions.first()
        assertEquals(1, first.id)
        assertEquals("12-21 09:57", first.start)
        assertEquals("12-21 10:08", first.end)
        assertEquals(11, first.durMin)
        assertEquals(49, first.startSoc)
        assertEquals(64, first.endSoc)
        assertEquals(1176, first.startCap)
        assertEquals(1530, first.endCap)
        assertEquals(2.44, first.maxI, 0.001)
        assertEquals(29, first.maxT)
        assertEquals(28, first.maxUsbT)
        assertEquals(12.5, first.peakInW, 0.05)
        assertEquals("PD", first.type)
        assertEquals(92, first.eff)
        assertEquals(1310, first.cycle)
        assertEquals(12, first.pts.size)
        assertTrue(first.closed)

        val last = sessions.last()
        assertEquals(22, last.id)
        assertEquals("12-24 10:11", last.start)
        assertEquals(null, last.end)
        assertFalse(last.closed)
        assertEquals("PD", last.type)
        assertEquals(1314, last.cycle)
        assertNotNull(last.pts)

        // 12-23 23:07 典型会话（详情页 03-session.png）
        val demo = sessions.first { it.start == "12-23 23:07" }
        assertEquals("12-23 23:44", demo.end)
        assertEquals(37, demo.durMin)
        assertEquals(52, demo.startSoc)
        assertEquals(88, demo.endSoc)
        assertEquals(893, demo.endCap - demo.startCap)
        assertEquals("PPS", demo.type)
        assertEquals(1313, demo.cycle)
        assertEquals(25, demo.pts.size)
        assertEquals(0.1, demo.pts.first().m, 0.05)
        assertEquals(52, demo.pts.first().soc)
        assertEquals(36.1, demo.pts.last().m, 0.05)
        assertEquals(88, demo.pts.last().soc)
    }

    @Test
    fun dischargeCurveMatchesPrototypeData() {
        val data = loadSampleData()
        assertEquals("12-23 23:44", data.dischargeStart)
        assertEquals("12-24 08:56", data.dischargeEnd)
        assertEquals(49, data.dischargePts.size)

        val first = data.dischargePts.first()
        assertEquals(0, first.m)
        assertEquals(88, first.soc)
        assertEquals(-2.13, first.i, 0.001)
        assertEquals(4.08, first.v, 0.001)
        assertEquals(33, first.tbat)

        val last = data.dischargePts.last()
        assertEquals(552, last.m)
        assertEquals(44, last.soc)
        assertEquals(-0.49, last.i, 0.001)
        assertEquals(3.77, last.v, 0.001)
        assertEquals(33, last.tbat)
    }

    @Test
    fun trendUsesDailyMeasurementsOverSeed() {
        val trend = loadSampleData().trend
        assertEquals(365, trend.size)

        // 种子首日保持不变
        val first = trend.first()
        assertEquals("2025-12-25", first.d)
        assertEquals(3073, first.fcc)
        assertEquals(-1, first.coverageMinutes)
        assertEquals(952, first.cycle)

        // 最后 4 天按日志独立计算，不复用全局汇总或种子值；均无可靠内阻。
        val expected = listOf(
            TrendDay("2026-12-21", 0, 1311, 30.2, 8, 1.64, 87, 805),
            TrendDay("2026-12-22", 2900, 1312, 29.2, 7, 1.46, 91, 1046),
            TrendDay("2026-12-23", 0, 1313, 30.9, 5, 1.47, 91, 1250),
            TrendDay("2026-12-24", 0, 1314, 29.1, 2, 1.26, 93, 427),
        )
        assertEquals(expected, trend.takeLast(4).map { it.originalColumns() })
        assertEquals(75.10, trend.takeLast(4).sumOf { it.energy!! }, 0.01)
        assertEquals(87.315, trend.takeLast(4).first().stable!!, 0.01)
    }

    @Test
    fun realDaysOverrideSeedAndUseLastSampleCycle() {
        val assets = assetsDir()
        val logsDir = File(assets, "sample_logs")
        val files = logsDir.listFiles { f ->
            f.isFile && f.name.startsWith("mbattery_charger_log_")
        }.orEmpty().sortedBy { it.name }.map { LogFile(it.name, it.readText(Charsets.UTF_8)) }
        // 种子全部改为冲突值：未被真实日志覆盖的日期应保留种子，真实日期应被整天覆盖
        val poisonedSeed = TrendSeedReader.parse(
            File(assets, "trend_seed.json").readText(Charsets.UTF_8),
        ).map {
            TrendDay(d = it.d, fcc = 1, cycle = 9999, tAvg = 0.0, charges = 0, avgW = 9.99, eff = 1)
        }
        val trend = BatteryAnalyzer.analyze(files, poisonedSeed).trend
        assertEquals(365, trend.size)

        val untouched = trend.first { it.d == "2025-12-25" }
        assertEquals(1, untouched.fcc)
        assertEquals(9999, untouched.cycle)
        assertEquals(9.99, untouched.avgW, 0.01)
        assertEquals(1, untouched.eff)

        // 12-21 的 Full 未达 100%，取末样本的 cycle
        val d21 = trend.first { it.d == "2026-12-21" }
        assertEquals(0, d21.fcc)
        assertEquals(1311, d21.cycle)
        assertEquals(30.2, d21.tAvg, 0.05)
        assertEquals(8, d21.charges)
        assertEquals(1.64, d21.avgW, 0.001)
        assertEquals(87, d21.eff)

        // 12-23 / 12-24 无 Full 样本，回退到当日最后一个样本的 cycle
        assertEquals(1313, trend.first { it.d == "2026-12-23" }.cycle)
        assertEquals(1314, trend.first { it.d == "2026-12-24" }.cycle)
    }

    private fun fg(
        ts: String, status: String, current: Int, cap: Int, cycle: Int, soc: Int = 75, temp: Int = 25,
    ) = "[$ts][1][mpower][fuelgauge] <ui_soc=$soc><status=$status><health=Good>" +
        "<ibat=$current><vbat=4000000><tbat=$temp><remaining_cap=$cap><cycle=$cycle>" +
        "<TTF=60><TTE=60><lpd_en=1><lpd_sta=0>"

    @Test
    fun sessionTemperatureOnlyIncludesChargingSamples() {
        val lines = listOf(
            "[2026-01-01 00:00:00][1][mpower][charger] usb_in = 1, wls_in = 0",
            fg("2026-01-01 00:00:01", "Charging", 1000000, 1900, 1, temp = 32),
            fg("2026-01-01 00:00:02", "Discharging", -500000, 1900, 1, temp = 42),
        )
        val data = BatteryAnalyzer.analyze(listOf(LogFile("log", lines.joinToString("\n"))))
        assertEquals(32, data.sessions.single().maxT)
        assertEquals(42, data.summary.maxT)
        assertEquals(0, data.summary.fcc)
    }

    @Test
    fun dailyTrendDoesNotBorrowMeasurementsAcrossMidnightOrFromSeed() {
        fun usb(ts: String) = "[$ts][1][mpower][chg_usb] <usb_online=1><real_type=PD>" +
            "<ibus=1000000><vbus=5000000><usb_temp=25><usb_icl=1000000><wired_level=1><thermal_fcc=0>"

        // 原始时间为 UTC，16:00:00 是 UTC+8 的次日零点。
        val lines = listOf(
            fg("2026-01-01 15:40:00", "Charging", 1000000, 2400, 7),
            usb("2026-01-01 15:40:00"),
            fg("2026-01-01 15:41:00", "Full", 0, 3000, 7, soc = 100),
            fg("2026-01-01 15:42:00", "Full", 0, 2990, 8, soc = 100),
            fg("2026-01-01 15:43:00", "Discharging", -500000, 2950, 9),
            fg("2026-01-01 15:44:00", "Discharging", -1000000, 2900, 9),
            fg("2026-01-01 15:47:00", "Discharging", -2000000, 2700, 9),
            fg("2026-01-01 15:59:59", "Discharging", -3000000, 2500, 9, temp = 50),
            fg("2026-01-01 16:00:01", "Charging", 1000000, 2400, 10),
            usb("2026-01-01 16:00:02"),
        )
        val seed = TrendDay("2026-01-02", 3100, 99, 40.0, 2, 1.5, 95)
        val data = BatteryAnalyzer.analyze(listOf(LogFile("log", lines.joinToString("\n"))), listOf(seed))
        val trend = data.trend
        assertEquals(4, data.days.first().disMin)
        assertEquals(data.summary.statusDur.discharging, data.days.sumOf { it.disMin })

        // 2 W × 60 秒 + 4 W × 180 秒 + 12 W × 1 秒；断档不计入，跨午夜区间两天各占 1 秒。
        assertEquals(TrendDay("2026-01-01", 3000, 9, 25.1, 0, 3.54, 80, 7), trend.first().originalColumns())
        assertEquals(TrendDay("2026-01-02", 0, 10, 50.0, 0, 12.0, 0, 1), trend.last().originalColumns())
    }

    private fun TrendDay.originalColumns() = TrendDay(
        d, fcc, cycle, tAvg, charges, avgW, eff, coverageMinutes, resistance, legacyUtc
    )

    @Test
    fun unifiedTimelineMatchesSampleAndClipsSessions() {
        val timeline = loadSampleData().timeline!!
        val groups = timeline.slice()
        val total = groups.getValue(com.batteryscout.app.data.Mode.ALL)
        val issues = timeline.attention(total, timeline.end)
        assertEquals(listOf(39,1,76,5),issues.map { it.count })
        assertEquals(69,issues[2].runs.size)
        assertEquals(211658L, total.seconds)
        assertEquals(71.48, total.incoming, 0.01)
        assertEquals(75.10, total.outgoing, 0.01)
        assertEquals(-43, total.delta)
        assertEquals(listOf(25097L, 182661L, 3900L, 0L), groups.values.drop(1).map { it.seconds })
        assertEquals(listOf(487, -552, 22, 0), groups.values.drop(1).map { it.delta })
        timeline.periods.forEach { period ->
            timeline.slice(period.start, period.end, true).values.forEach { group ->
                assertTrue(group.rateSeconds <= group.seconds)
                if (group.seconds < 60) assertEquals(null, group.speed)
            }
        }
    }

    private fun analyze(lines: List<String>) = BatteryAnalyzer.analyze(listOf(LogFile("test", lines.joinToString("\n"))))

    @Test
    fun onlyLastFiveFullEventPeaksContribute() {
        val lines = listOf(4000, 2600, 2700, 2800, 2900, 3000).flatMapIndexed { index, peak ->
            val time = "2026-01-01 00:0$index"
            listOf(
                fg("$time:00", "Full", 0, 9000, 1, soc = 99),
                fg("$time:10", "Full", 0, peak, 1, soc = 100),
                fg("$time:20", "Full", 0, peak - 500, 1, soc = 100),
            )
        }
        val data = analyze(lines)
        assertEquals(5, data.summary.fullEvents)
        assertEquals(2800, data.summary.fcc)
        assertEquals(2800, data.trend.single().fcc)
    }

    @Test
    fun stableEfficiencyRequiresValidRatioPowerAndSoc() {
        val lines = mutableListOf("[2026-01-01 00:00:00][1][mpower][charger] usb_in = 1, wls_in = 0")
        fun pair(second: Int, soc: Int, current: Int, ibus: Int = 1000000) {
            val ts = "2026-01-01 00:00:0$second"
            lines += fg(ts, "Charging", current, 1000, 1, soc)
            lines += "[$ts][1][mpower][chg_usb] <usb_online=1><real_type=PD>" +
                "<ibus=$ibus><vbus=5000000><usb_temp=25><usb_icl=1000000><wired_level=1><thermal_fcc=0>"
        }
        pair(1, 20, 1000000) // 80%
        pair(2, 80, 1250000) // 100%
        pair(3, 81, 500000) // 40%
        pair(4, 50, 500000, 800000) // 50%，输入不足 5 W
        pair(5, 50, 1250001)
        pair(6, 50, 0)
        val data = analyze(lines)
        val session = data.sessions.single()
        assertEquals(4, data.summary.effSamples)
        assertEquals(65, data.summary.effMedian)
        assertEquals(65, session.eff)
        assertEquals(65, data.trend.single().eff)
        assertEquals(2, data.summary.stableSamples)
        assertEquals(2, session.stableSamples)
        assertEquals(90.0, data.summary.stableEff!!, 0.001)
        assertEquals(90.0, session.stableEff!!, 0.001)
    }

    @Test
    fun resistancePrefersReliablePairsAndNeverFallsBackForTrend() {
        fun series(minute: Int, temp: Int, delta: Int) = (0..5).map { index ->
            val high = index % 2 == 1
            val ts = "2026-01-01 00:0$minute:${index}0"
            fg(ts, "Charging", if (high) 2000000 else 1000000, 1000, 1, if (high) 80 else 20, temp)
                .replace("vbat=4000000", "vbat=${if (high) 4000000 + delta else 4000000}")
        }
        val lines = series(0, 36, 200000) + series(1, 35, 100000)
        val enough = analyze(lines)
        assertEquals(5, enough.summary.reliableResistSamples)
        assertEquals(100, enough.summary.internalResist)
        assertEquals(100, enough.trend.single().resistance)
        val few = analyze(lines.dropLast(1))
        assertEquals(4, few.summary.reliableResistSamples)
        assertEquals(200, few.summary.internalResist)
        assertEquals(null, few.trend.single().resistance)
    }

    @Test
    fun timeWeightingExcludesGapsButRetainsPeaksAndSplitsLowEvents() {
        val data = analyze(listOf(
            "[2026-01-01 00:00:00][1][mpower][charger] usb_in = 1, wls_in = 0",
            fg("2026-01-01 00:00:00", "Charging", 1000000, 200, 1, 20, 40),
            fg("2026-01-01 00:01:00", "Charging", 1000000, 0, 1, 5, 45),
            fg("2026-01-01 00:04:00", "Discharging", -1000000, 200, 1, 10, 46),
            fg("2026-01-01 00:05:00", "Discharging", -1000000, 200, 1, 10, 50),
            fg("2026-01-01 00:10:01", "Discharging", -1000000, 200, 1, 15, 25),
        ))
        assertEquals(45, data.sessions.single().chargePeakTemp)
        assertEquals(50, data.summary.dischargePeakTemp)
        assertEquals(listOf(4, 3), data.summary.chargeHotMinutes)
        assertEquals(listOf(4, 3), data.sessions.single().hotMinutes)
        assertEquals(listOf(1, 1), data.summary.dischargeHotMinutes)
        assertEquals(listOf(0, 0, 0, 0, 1, 0), data.summary.loadMinutes)
        assertEquals(5, data.trend.single().coverageMinutes)
        assertEquals(44.2, data.trend.single().tAvg, 0.001)
        assertEquals(listOf(5, 15), data.lowEvents.map { it.minSoc })
        assertEquals(listOf(5, 0), data.lowEvents.map { it.durMin })
    }

    @Test
    fun emptyInputProducesEmptyDataWithoutCrash() {
        val data = BatteryAnalyzer.analyze(emptyList(), emptyList())
        assertEquals(0, data.summary.files)
        assertEquals(0, data.summary.totalRows)
        assertEquals(0, data.summary.fcc)
        assertEquals(0, data.sessions.size)
        assertTrue(data.tempHist.isEmpty())
        assertTrue(data.lowEvents.isEmpty())
        assertTrue(data.days.isEmpty())
        assertTrue(data.trend.isEmpty())
    }
}
