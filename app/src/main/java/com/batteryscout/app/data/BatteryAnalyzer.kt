package com.batteryscout.app.data

import com.batteryscout.app.data.LogTime.formatFull
import com.batteryscout.app.data.LogTime.formatShort
import com.batteryscout.app.data.LogTime.formatDay
import com.batteryscout.app.data.model.BatteryData
import com.batteryscout.app.data.model.BatterySummary
import com.batteryscout.app.data.model.ChargeSession
import com.batteryscout.app.data.model.ChargerEvent
import com.batteryscout.app.data.model.ChgUsbSample
import com.batteryscout.app.data.model.DaySummary
import com.batteryscout.app.data.model.DischargePoint
import com.batteryscout.app.data.model.FuelGaugeSample
import com.batteryscout.app.data.model.LatestSnapshot
import com.batteryscout.app.data.model.LogFile
import com.batteryscout.app.data.model.LowEvent
import com.batteryscout.app.data.model.SessionPoint
import com.batteryscout.app.data.model.StatusDuration
import com.batteryscout.app.data.model.TrendDay
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/**
 * 从日志样本重算指标；趋势中的实测值仅使用当天的日志。
 *
 * 输入为纯文本 [LogFile] 列表，不依赖 Android API，便于单元测试。
 * 已有的趋势摘要会与本次日志的每日摘要合并：
 * 真实日志的 days 按 day 字符串覆盖种子中的同一天。
 */
object BatteryAnalyzer {
    /** 时间加权采样的相邻采样最大间隔（秒）：超过则视为休眠断档。 */
    const val MAX_SAMPLE_GAP_SEC = 300L

    /** 充电会话曲线降采样的目标点数。 */
    const val SESSION_POINT_TARGET = 30

    /** 放电曲线降采样步长（秒）：每 10 分钟一个点。 */
    const val DISCHARGE_POINT_STEP_SEC = 600L

    private const val STATUS_CHARGING = "Charging"
    private const val STATUS_DISCHARGING = "Discharging"
    private const val STATUS_FULL = "Full"
    private const val TYPE_NONE = "NONE"

    /**
     * 分析日志文件并按需合并趋势种子。
     *
     * @param files 日志文件（按事件时间排序，同秒保持输入顺序）。
     * @param trendSeed 长期趋势种子（365 天）；为空时趋势仅包含真实日志覆盖的日期。
     */
    fun analyze(files: List<LogFile>, trendSeed: List<TrendDay> = emptyList()): BatteryData {
        val fgSamples = ArrayList<FuelGaugeSample>()
        val usbSamples = ArrayList<ChgUsbSample>()
        val chargerEvents = ArrayList<ChargerEvent>()
        var totalRows = 0
        var firstEpoch: Long? = null
        var lastEpoch: Long? = null

        for (file in files) {
            for (rawLine in file.content.lineSequence()) {
                val line = rawLine.trimEnd('\r')
                if (line.isEmpty()) continue
                val entry = LogParser.parseLine(line)
                val time = entry?.epochSec ?: LogParser.eventTime(line) ?: continue
                if (firstEpoch == null || time < firstEpoch) firstEpoch = time
                if (lastEpoch == null || time > lastEpoch) lastEpoch = time
                if (entry == null) continue
                totalRows++
                when (entry) {
                    is FuelGaugeSample -> fgSamples += entry
                    is ChgUsbSample -> usbSamples += entry
                    is ChargerEvent -> chargerEvents += entry
                }
            }
        }

        fgSamples.sortBy { it.epochSec }
        usbSamples.sortBy { it.epochSec }
        chargerEvents.sortBy { it.epochSec }
        val events = if (firstEpoch != null && lastEpoch != null) firstEpoch..lastEpoch else null
        val range = LogTime.range(events, files)
        val lastEpochSec = lastEpoch ?: 0L
        val usbByEpoch = HashMap<Long, ChgUsbSample>()
        for (u in usbSamples) {
            usbByEpoch.putIfAbsent(u.epochSec, u)
        }

        val sessionPairs = pairChargerEvents(chargerEvents)
        val sessions = buildSessions(sessionPairs, fgSamples, usbSamples, usbByEpoch, lastEpochSec)
        val samplesByDay = fgSamples.groupBy { formatDay(it.epochSec) }
        val sessionCounts = sessionPairs.groupingBy { formatDay(it.first.epochSec) }.eachCount()
        val statsByDay = mutableMapOf<String, StatusStats>()
        val statusStats = collectStatusStats(fgSamples, statsByDay)
        val days = buildDays(samplesByDay, sessionCounts, statsByDay)
        val discharge = buildDischargeSeries(fgSamples, chargerEvents)
        val tempHist = fgSamples.groupingBy { it.tbat }.eachCount().toSortedMap()
        val lowEvents = buildLowEvents(fgSamples)

        val resistValues = collectResistValues(fgSamples)
        val effValues = collectEfficiencyValues(fgSamples, usbByEpoch)
        val summary = buildSummary(
            files = files.size,
            totalRows = totalRows,
            fgSamples = fgSamples,
            usbSamples = usbSamples,
            chargerEvents = chargerEvents,
            range = range,
            usbByEpoch = usbByEpoch,
            resistValues = resistValues,
            effValues = effValues,
            statusStats = statusStats,
            sessions = sessions,
        )
        val timeline = events?.let { Timeline(fgSamples, usbByEpoch, chargerEvents, it.first, it.last) }
        val trend = mergeTrend(trendSeed, days, samplesByDay, statsByDay, usbByEpoch).map { row ->
            if (timeline == null || row.d !in samplesByDay) return@map row
            val midnight = java.time.LocalDate.parse(row.d).atStartOfDay(LogTime.zone).toEpochSecond()
            val readings = timeline.slice(midnight, midnight + 86400)
            val total = readings.getValue(Mode.ALL)
            val charge = readings.getValue(Mode.IN)
            val discharge = readings.getValue(Mode.OUT)
            row.copy(
                energy = total.outgoing.takeIf { total.seconds > 0 },
                drain = discharge.speed?.takeIf { it < 0 }?.let { -it },
                stable = median(charge.stable)?.takeIf { charge.stable.size >= ThresholdRules.MIN_RELIABLE_SAMPLES },
                chargePower = charge.power.takeIf { it.isFinite() },
                chargePeak = charge.points.maxOfOrNull { it.tbat.toDouble() },
                dischargePeak = discharge.points.maxOfOrNull { it.tbat.toDouble() },
                hotMinutes = (total.hot[0] / 60.0).takeIf { total.seconds > 0 },
                highMinutes = (total.hot[1] / 60.0).takeIf { total.seconds > 0 },
            )
        }

        return BatteryData(
            timeline = timeline,
            summary = summary,
            sessions = sessions,
            dischargePts = discharge.points,
            days = days,
            tempHist = tempHist,
            lowEvents = lowEvents,
            trend = trend,
            dischargeStart = discharge.startLabel,
            dischargeEnd = discharge.endLabel,
        )
    }

    /** 放电曲线结果 + 所选放电区间的起止标签（MM-dd HH:mm）。 */
    private data class DischargeSeries(
        val points: List<DischargePoint>,
        val startLabel: String,
        val endLabel: String,
    )

    /** charger 事件按 usb_in 1→0 配对；末尾未闭合的 1 记为 end=null。 */
    private fun pairChargerEvents(chargerEvents: List<ChargerEvent>): List<Pair<ChargerEvent, ChargerEvent?>> {
        val pairs = ArrayList<Pair<ChargerEvent, ChargerEvent?>>()
        var openStart: ChargerEvent? = null
        for (event in chargerEvents) {
            if (event.usbIn == 1 && openStart == null) {
                openStart = event
            } else if (event.usbIn == 0 && openStart != null) {
                pairs += openStart to event
                openStart = null
            }
        }
        openStart?.let { pairs += it to null }
        return pairs
    }

    private fun buildSessions(
        sessionPairs: List<Pair<ChargerEvent, ChargerEvent?>>,
        fgSamples: List<FuelGaugeSample>,
        usbSamples: List<ChgUsbSample>,
        usbByEpoch: Map<Long, ChgUsbSample>,
        lastEpochSec: Long,
    ): List<ChargeSession> = sessionPairs.mapIndexed { index, (startEvent, endEvent) ->
        val startEpoch = startEvent.epochSec
        val endEpoch = endEvent?.epochSec ?: lastEpochSec
        val durSec = endEpoch - startEpoch
        val inWindow = fgSamples.filter { it.epochSec in startEpoch..endEpoch }
        val usbInWindow = usbSamples.filter { it.epochSec in startEpoch..endEpoch }

        // 起止快照：起点取全量采样中离会话开始最近的采样（可能略早于 charger 事件）；
        // 终点取会话窗口内最后一个采样（无采样时退回最近采样）。
        val startSample = nearestSample(fgSamples, startEpoch)
        val endSample = inWindow.lastOrNull() ?: nearestSample(fgSamples, endEpoch)

        val typeCounts = LinkedHashMap<String, Int>()
        for (u in usbInWindow) {
            if (u.realType == TYPE_NONE) continue
            typeCounts[u.realType] = (typeCounts[u.realType] ?: 0) + 1
        }
        var sessionType = TYPE_NONE
        var bestTypeCount = 0
        for ((key, count) in typeCounts) {
            if (count > bestTypeCount) {
                bestTypeCount = count
                sessionType = key
            }
        }

        val efficiency = collectEfficiencyValues(inWindow, usbByEpoch)
        val stats = collectStatusStats(inWindow)

        // 会话曲线降采样：首点必取，之后与上一个保留点间隔 >= max(60s, 时长/30) 才取。
        val stepSec = maxOf(60.0, durSec / SESSION_POINT_TARGET.toDouble())
        val pts = ArrayList<SessionPoint>()
        var lastKeptEpoch: Long? = null
        for (f in inWindow) {
            val lastKept = lastKeptEpoch
            if (lastKept == null || (f.epochSec - lastKept).toDouble() >= stepSec) {
                val usb = usbByEpoch[f.epochSec]
                pts += SessionPoint(
                    m = roundHalfUp((f.epochSec - startEpoch) / 60.0, 1),
                    soc = f.uiSoc,
                    i = roundHalfUp(f.i, 2),
                    v = roundHalfUp(f.v, 2),
                    t = f.tbat,
                    p = usb?.let { roundHalfUp(it.inputPowerW, 1) },
                )
                lastKeptEpoch = f.epochSec
            }
        }

        ChargeSession(
            id = index + 1,
            start = formatShort(startEpoch),
            end = endEvent?.let { formatShort(it.epochSec) },
            durMin = Math.round(durSec / 60.0).toInt(),
            startSoc = startSample?.uiSoc ?: 0,
            endSoc = endSample?.uiSoc ?: 0,
            startCap = startSample?.remainingCap ?: 0,
            endCap = endSample?.remainingCap ?: 0,
            maxI = inWindow.maxOfOrNull { it.i }?.let { roundHalfUp(it, 2) } ?: 0.0,
            maxT = stats.charge.peak ?: 0,
            maxUsbT = usbInWindow.maxOfOrNull { it.usbTemp } ?: 0,
            peakInW = usbInWindow.maxOfOrNull { it.inputPowerW }?.let { roundHalfUp(it, 1) } ?: 0.0,
            type = sessionType,
            eff = efficiency.all.roundedMedian(),
            chargePeakTemp = stats.charge.peak,
            hotMinutes = stats.charge.minutes,
            stableEff = median(efficiency.stable),
            stableSamples = efficiency.stable.size,
            cycle = inWindow.lastOrNull()?.cycle ?: (startSample?.cycle ?: 0),
            closed = endEvent != null,
            pts = pts,
        )
    }

    private fun nearestSample(samples: List<FuelGaugeSample>, epochSec: Long): FuelGaugeSample? {
        var best: FuelGaugeSample? = null
        var bestDist = Long.MAX_VALUE
        for (sample in samples) {
            val dist = abs(sample.epochSec - epochSec)
            if (dist < bestDist) {
                bestDist = dist
                best = sample
            }
        }
        return best
    }

    private fun buildDays(
        samplesByDay: Map<String, List<FuelGaugeSample>>,
        sessionCounts: Map<String, Int>,
        statsByDay: Map<String, StatusStats>,
    ): List<DaySummary> {
        return samplesByDay.keys.sorted().map { day ->
            val samples = samplesByDay.getValue(day)
            val durations = statsByDay.getValue(day).statusSecs
            DaySummary(
                day = day,
                chargeMin = toMinutes(durations[STATUS_CHARGING] ?: 0L),
                disMin = toMinutes(durations[STATUS_DISCHARGING] ?: 0L),
                fullMin = toMinutes(durations[STATUS_FULL] ?: 0L),
                charges = sessionCounts[day] ?: 0,
                socMin = samples.minOf { it.uiSoc },
                socMax = samples.maxOf { it.uiSoc },
                tbatMin = samples.minOf { it.tbat },
                tbatMax = samples.maxOf { it.tbat },
                tbatAvg = statsByDay.getValue(day).averageTemp,
                cycles = listOf(samples.first().cycle, samples.last().cycle),
                samples = samples.size,
                coverageMinutes = statsByDay.getValue(day).coverageMinutes,
            )
        }
    }

    /**
     * 放电曲线：在所有完整的“拔电(usb_in=0) → 下次插电(usb_in=1)”区间中，
     * 选燃料采样最多的一段（信息量最大），从区间起点起每 10 分钟取一点。
     */
    private fun buildDischargeSeries(
        fgSamples: List<FuelGaugeSample>,
        chargerEvents: List<ChargerEvent>,
    ): DischargeSeries {
        var bestStart: Long? = null
        var bestEnd: Long? = null
        var bestCount = -1
        for (i in chargerEvents.indices) {
            val start = chargerEvents[i]
            if (start.usbIn != 0) continue
            val end = chargerEvents.subList(i + 1, chargerEvents.size).firstOrNull { it.usbIn == 1 } ?: continue
            val count = fgSamples.count { it.epochSec in start.epochSec..end.epochSec }
            if (count > bestCount) {
                bestCount = count
                bestStart = start.epochSec
                bestEnd = end.epochSec
            }
        }
        val startEpoch = bestStart ?: return DischargeSeries(emptyList(), "", "")
        val endEpoch = bestEnd ?: return DischargeSeries(emptyList(), "", "")

        val points = ArrayList<DischargePoint>()
        var lastKeptEpoch: Long? = null
        for (f in fgSamples) {
            if (f.epochSec < startEpoch || f.epochSec > endEpoch) continue
            val lastKept = lastKeptEpoch
            if (lastKept == null || f.epochSec - lastKept >= DISCHARGE_POINT_STEP_SEC) {
                points += DischargePoint(
                    m = Math.round((f.epochSec - startEpoch) / 60.0).toInt(),
                    soc = f.uiSoc,
                    i = roundHalfUp(f.i, 2),
                    v = roundHalfUp(f.v, 2),
                    tbat = f.tbat,
                )
                lastKeptEpoch = f.epochSec
            }
        }
        return DischargeSeries(points, formatShort(startEpoch), formatShort(endEpoch))
    }

    private fun buildLowEvents(fgSamples: List<FuelGaugeSample>): List<LowEvent> {
        val events = ArrayList<Pair<Long, LowEvent>>()
        fun collect(anomaly: Boolean, matches: (FuelGaugeSample) -> Boolean) {
            var index = 0
            while (index < fgSamples.size) {
                val first = fgSamples[index++]
                if (!matches(first)) continue
                var last = first
                var minSoc = first.uiSoc
                var end = first.epochSec
                while (index < fgSamples.size) {
                    val next = fgSamples[index]
                    if (next.epochSec - last.epochSec !in 0L..MAX_SAMPLE_GAP_SEC) break
                    // 时长计至首个恢复样本，结束标签取最后一个命中样本。
                    end = next.epochSec
                    if (!matches(next)) break
                    last = next
                    minSoc = minOf(minSoc, next.uiSoc)
                    index++
                }
                events += first.epochSec to LowEvent(
                    start = formatShort(first.epochSec),
                    end = formatShort(last.epochSec),
                    durMin = toMinutes(end - first.epochSec),
                    minSoc = minSoc,
                    capacityAnomaly = anomaly,
                )
            }
        }
        collect(false) { it.uiSoc <= ThresholdRules.LOW_SOC }
        collect(true) { it.uiSoc > ThresholdRules.CRITICAL_SOC && it.remainingCap == 0 }
        return events.sortedBy { it.first }.map { it.second }
    }

    data class BatteryPeriod(
        val fcc: Int, val fullEvents: Int, val resistance: Int?, val reference: Int,
        val samples: Int, val reliable: Int, val power: Double?, val drain: Double?,
        val efficiency: Double?, val dischargeSeconds: Long, val stableCount: Int,
    )

    fun replacementCandidate(timeline: Timeline): Long? {
        val points = timeline.points
        return (1 until points.lastIndex).lastOrNull { index ->
            val current = points[index]
            val next = points[index + 1]
            points[index - 1].cycle >= 10 && current.cycle in 0..1 && next.cycle in current.cycle..1 &&
                current.epochSec > points[index - 1].epochSec && next.epochSec > current.epochSec &&
                current.vbat > 0 && next.vbat > 0
        }?.let { points[it].epochSec }
    }

    fun compareBatteries(timeline: Timeline, boundary: Long): Pair<BatteryPeriod, BatteryPeriod> {
        fun period(points: List<FuelGaugeSample>): BatteryPeriod {
            val peaks = recentFullPeaks(points)
            val resistance = collectResistValues(points)
            val discharge = Reading()
            val charging = Reading()
            points.forEachIndexed { index, point ->
                if (point.mode == Mode.IN) charging.sample(point, timeline.usb[point.epochSec])
                if (point.mode != Mode.OUT) return@forEachIndexed
                val next = points.getOrNull(index + 1) ?: return@forEachIndexed
                val duration = next.epochSec - point.epochSec
                if (duration !in 1..300) return@forEachIndexed
                discharge.interval(point, duration)
                discharge.rateDelta += next.uiSoc - point.uiSoc
                discharge.rateSeconds += duration
            }
            return BatteryPeriod(
                peaks.roundedMedian() ?: 0, peaks.size, resistance.reliableMedian,
                resistance.reliableMedian ?: resistance.all.roundedMedian() ?: 0,
                resistance.all.size, resistance.reliable.size,
                (-discharge.power).takeIf { it.isFinite() && it >= 0 },
                discharge.speed?.takeIf { it < 0 }?.let { -it },
                median(charging.stable)?.takeIf { charging.stable.size >= ThresholdRules.MIN_RELIABLE_SAMPLES },
                discharge.seconds, charging.stable.size,
            )
        }
        val (before, after) = timeline.points.partition { it.epochSec < boundary }
        return period(before) to period(after)
    }

    private class Resistance {
        val all = ArrayList<Double>()
        val reliable = ArrayList<Double>()
        val reliableMedian: Int?
            get() = reliable.takeIf { it.size >= ThresholdRules.MIN_RELIABLE_SAMPLES }?.roundedMedian()
    }

    private fun FuelGaugeSample.inReliableRange() = uiSoc in 20..80 && tbat in 20..35

    /** 内阻估算样本：相邻同状态采样，|ΔI| ≥ 1A、Δt ≤ 300s、0 < ΔV/ΔI < 500 mΩ。 */
    private fun collectResistValues(fgSamples: List<FuelGaugeSample>): Resistance {
        val values = Resistance()
        for (idx in 1 until fgSamples.size) {
            val prev = fgSamples[idx - 1]
            val cur = fgSamples[idx]
            if (prev.status != cur.status) continue
            val dt = cur.epochSec - prev.epochSec
            if (dt <= 0 || dt > MAX_SAMPLE_GAP_SEC) continue
            val dI = (cur.ibat - prev.ibat) / 1_000_000.0
            if (abs(dI) < 1.0) continue
            val resistance = (cur.vbat - prev.vbat) / 1000.0 / dI
            if (resistance <= 0.0 || resistance >= 500.0) continue
            values.all += resistance
            if (dt <= 10 && prev.inReliableRange() && cur.inReliableRange()) {
                values.reliable += resistance
            }
        }
        return values
    }

    private class Efficiency {
        val all = ArrayList<Double>()
        val stable = ArrayList<Double>()
    }

    /** 同秒配对，先过滤非物理效率，再筛选稳定区间。 */
    private fun collectEfficiencyValues(
        fgSamples: List<FuelGaugeSample>,
        usbByEpoch: Map<Long, ChgUsbSample>,
    ): Efficiency {
        val values = Efficiency()
        for (f in fgSamples) {
            if (f.status != STATUS_CHARGING) continue
            val usb = usbByEpoch[f.epochSec] ?: continue
            val pin = usb.inputPowerW
            if (pin <= 0.0) continue
            val ratio = f.v * f.i / pin * 100.0
            if (ratio <= 0.0 || ratio > 100.0) continue
            values.all += ratio
            if (pin >= ThresholdRules.STABLE_W && f.uiSoc in 20..80) values.stable += ratio
        }
        return values
    }

    private class Heat {
        var peak: Int? = null
        private var hot = 0L
        private var high = 0L
        val minutes get() = listOf(toMinutes(hot), toMinutes(high))

        fun add(temp: Int, seconds: Long) {
            peak = maxOf(peak ?: temp, temp)
            if (temp >= ThresholdRules.HOT_C) hot += seconds
            if (temp >= ThresholdRules.HIGH_C) high += seconds
        }
    }

    private class StatusStats {
        val statusSecs = HashMap<String, Long>()
        val charge = Heat()
        val discharge = Heat()
        val loadSecs = LongArray(ThresholdRules.bands(ThresholdRules.Kind.LOAD_POWER).size)
        var dischargeISum = 0.0
        var dischargeWSum = 0.0
        var dischargeSec = 0L
        var tempSum = 0.0
        val coverageSec get() = statusSecs.values.sum()
        val coverageMinutes get() = if (coverageSec == 0L) 0 else maxOf(1, toMinutes(coverageSec))
        val averageTemp: Double
            get() = if (coverageSec > 0) roundHalfUp(tempSum / coverageSec, 1) else 0.0
        val avgDischargeW: Double
            get() = if (dischargeSec > 0) roundHalfUp(dischargeWSum / dischargeSec, 2) else 0.0

        fun add(sample: FuelGaugeSample, dt: Long) {
            statusSecs[sample.status] = (statusSecs[sample.status] ?: 0L) + dt
            tempSum += sample.tbat * dt
            when (sample.status) {
                STATUS_CHARGING -> charge.add(sample.tbat, dt)
                STATUS_DISCHARGING -> {
                    discharge.add(sample.tbat, dt)
                    val current = abs(sample.i)
                    val watts = current * sample.v
                    loadSecs[ThresholdRules.loadIndex(watts)] += dt
                    dischargeISum += current * dt
                    dischargeWSum += watts * dt
                    dischargeSec += dt
                }
            }
        }
    }

    /** 全局与每日共用同一采样间隔。有效间隔最多五分钟，至多跨一次当地午夜。 */
    private fun collectStatusStats(
        samples: List<FuelGaugeSample>,
        daily: MutableMap<String, StatusStats>? = null,
    ): StatusStats = StatusStats().apply {
        for ((index, sample) in samples.withIndex()) {
            val start = sample.epochSec
            val end = samples.getOrNull(index + 1)?.epochSec ?: start
            val dt = (end - start).takeIf { it in 1L..MAX_SAMPLE_GAP_SEC } ?: 0L
            add(sample, dt)
            if (daily == null) continue
            val today = daily.getOrPut(formatDay(start)) { StatusStats() }
            val beforeMidnight = minOf(dt, LogTime.secondsToMidnight(start))
            today.add(sample, beforeMidnight)
            if (beforeMidnight < dt) {
                daily.getOrPut(formatDay(end)) { StatusStats() }.add(sample, dt - beforeMidnight)
            }
        }
    }

    private fun buildSummary(
        files: Int,
        totalRows: Int,
        fgSamples: List<FuelGaugeSample>,
        usbSamples: List<ChgUsbSample>,
        chargerEvents: List<ChargerEvent>,
        range: LongRange?,
        usbByEpoch: Map<Long, ChgUsbSample>,
        resistValues: Resistance,
        effValues: Efficiency,
        statusStats: StatusStats,
        sessions: List<ChargeSession>,
    ): BatterySummary {
        val peaks = recentFullPeaks(fgSamples)

        val lastFg = fgSamples.lastOrNull()
        val lastUsbType = lastFg?.let { usbByEpoch[it.epochSec] }?.realType ?: TYPE_NONE
        val latest = LatestSnapshot(
            ts = lastFg?.epochSec?.let(::formatFull).orEmpty(),
            soc = lastFg?.uiSoc ?: 0,
            status = lastFg?.status ?: "",
            i = lastFg?.let { roundHalfUp(it.i, 2) } ?: 0.0,
            v = lastFg?.let { roundHalfUp(it.v, 2) } ?: 0.0,
            tbat = lastFg?.tbat ?: 0,
            cap = lastFg?.remainingCap ?: 0,
            cycle = lastFg?.cycle ?: 0,
            ttfMin = lastFg?.ttfMin,
            type = lastUsbType,
        )

        val statusSecs = statusStats.statusSecs
        val totalStatusSec = statusSecs.values.sum()
        val dischargeSec = statusStats.dischargeSec

        return BatterySummary(
            files = files,
            totalRows = totalRows,
            fgRows = fgSamples.size,
            usbRows = usbSamples.size,
            chargerRows = chargerEvents.size,
            firstTs = range?.first?.let(::formatFull).orEmpty(),
            lastTs = range?.last?.let(::formatFull).orEmpty(),
            spanSeconds = range?.let { it.last - it.first } ?: 0L,
            fcc = peaks.roundedMedian() ?: 0,
            fullEvents = peaks.size,
            cycleStart = fgSamples.firstOrNull()?.cycle ?: 0,
            cycleEnd = lastFg?.cycle ?: 0,
            latest = latest,
            internalResist = resistValues.reliableMedian ?: resistValues.all.roundedMedian() ?: 0,
            resistSamples = resistValues.all.size,
            reliableResistSamples = resistValues.reliable.size,
            effMedian = effValues.all.roundedMedian() ?: 0,
            effAvg = if (effValues.all.isEmpty()) 0 else Math.round(effValues.all.average()).toInt(),
            effSamples = effValues.all.size,
            stableEff = median(effValues.stable),
            stableSamples = effValues.stable.size,
            chargePeakTemp = statusStats.charge.peak,
            dischargePeakTemp = statusStats.discharge.peak,
            chargeHotMinutes = statusStats.charge.minutes,
            dischargeHotMinutes = statusStats.discharge.minutes,
            loadMinutes = statusStats.loadSecs.map(::toMinutes),
            statusDur = StatusDuration(
                charging = toMinutes(statusSecs[STATUS_CHARGING] ?: 0L),
                discharging = toMinutes(statusSecs[STATUS_DISCHARGING] ?: 0L),
                full = toMinutes(statusSecs[STATUS_FULL] ?: 0L),
            ),
            maxI = fgSamples.maxOfOrNull { it.i }?.let { roundHalfUp(it, 2) } ?: 0.0,
            minV = fgSamples.minOfOrNull { it.v }?.let { roundHalfUp(it, 3) } ?: 0.0,
            maxV = fgSamples.maxOfOrNull { it.v }?.let { roundHalfUp(it, 3) } ?: 0.0,
            minT = fgSamples.minOfOrNull { it.tbat } ?: 0,
            maxT = fgSamples.maxOfOrNull { it.tbat } ?: 0,
            ttfMax = fgSamples.filter { it.ttfValid }.maxOfOrNull { it.ttf } ?: 0,
            tteMax = fgSamples.filter { it.tteValid }.maxOfOrNull { it.tte } ?: 0,
            sessions = sessions.size,
            closedSessions = sessions.count { it.closed },
            avgDischargeI = if (dischargeSec > 0) roundHalfUp(statusStats.dischargeISum / dischargeSec, 2) else 0.0,
            avgDischargeW = statusStats.avgDischargeW,
            totalChargeMin = toMinutes(totalStatusSec),
        )
    }

    private fun FuelGaugeSample.validFull() = status == STATUS_FULL && uiSoc == 100 && remainingCap > 0

    private fun recentFullPeaks(samples: List<FuelGaugeSample>): List<Double> {
        val peaks = ArrayList<Double>()
        var previous: Long? = null
        for (sample in samples) {
            if (!sample.validFull()) {
                previous = null
                continue
            }
            val last = previous
            if (last == null || sample.epochSec - last !in 0L..MAX_SAMPLE_GAP_SEC) {
                peaks += sample.remainingCap.toDouble()
            } else {
                peaks[peaks.lastIndex] = maxOf(peaks.last(), sample.remainingCap.toDouble())
            }
            previous = sample.epochSec
        }
        return peaks.takeLast(5)
    }

    private fun List<Double>.roundedMedian() = median(this)?.let { Math.round(it).toInt() }

    /** 实测日整行覆盖种子。TrendDay 字段非空，无满电、有效放电区间或效率配对时对应指标记 0。 */
    private fun mergeTrend(
        seed: List<TrendDay>,
        days: List<DaySummary>,
        samplesByDay: Map<String, List<FuelGaugeSample>>,
        statsByDay: Map<String, StatusStats>,
        usbByEpoch: Map<Long, ChgUsbSample>,
    ): List<TrendDay> {
        val merged = LinkedHashMap<String, TrendDay>()
        for (day in seed) merged[day.d] = day
        for (day in days) {
            val samples = samplesByDay.getValue(day.day)
            merged[day.day] = TrendDay(
                d = day.day,
                fcc = recentFullPeaks(samples).roundedMedian() ?: 0,
                cycle = samples.last().cycle,
                tAvg = day.tbatAvg,
                charges = day.charges,
                avgW = statsByDay.getValue(day.day).avgDischargeW,
                eff = collectEfficiencyValues(samples, usbByEpoch).all.roundedMedian() ?: 0,
                coverageMinutes = day.coverageMinutes,
                resistance = collectResistValues(samples).reliableMedian,
            )
        }
        return merged.values.sortedBy { it.d }
    }

    /** 与原型 JS `Math.round`（.5 向上）一致的分秒转分钟。 */
    private fun toMinutes(seconds: Long): Int = Math.round(seconds / 60.0).toInt()

    /**
     * 四舍五入到指定小数位，语义与原型 JS 的 `toFixed` 一致：
     * 按 double 的精确二进制值做 HALF_UP（如 4.425 → 4.42、2.025 → 2.02）。
     * 必须用 BigDecimal(double) 精确构造，不能用 BigDecimal.valueOf。
     */
    private fun roundHalfUp(value: Double, decimals: Int): Double =
        BigDecimal(value).setScale(decimals, RoundingMode.HALF_UP).toDouble()

    private fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val n = sorted.size
        return if (n % 2 == 1) sorted[n / 2] else (sorted[n / 2 - 1] + sorted[n / 2]) / 2.0
    }
}
