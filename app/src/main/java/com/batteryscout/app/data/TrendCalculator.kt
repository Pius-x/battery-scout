package com.batteryscout.app.data

import com.batteryscout.app.data.model.TrendDay
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** 趋势页指标定义，与原型 TREND_METRICS 对应（颜色由 UI 层按主题提供）。 */
enum class TrendMetric(
    val key: String,
    val label: String,
    val unit: String,
    val decimals: Int,
    /** true 表示桶内取末值（cycle），false 表示取均值。 */
    val aggIsLast: Boolean,
) {
    FCC("fcc", "满电容量", "mAh", 0, false),
    CYCLE("cycle", "循环次数", "次", 0, true),
    T_AVG("tAvg", "日均温度", "℃", 1, false),
    CHARGES("charges", "充电次数", "次/天", 1, false),
    AVG_W("avgW", "放电功率", "W", 2, false),
    EFF("eff", "充电效率", "%", 0, false);

    /** FCC、放电功率、效率为 0 表示当天无有效样本，不影响其他指标或查询窗口。 */
    fun hasSample(day: TrendDay): Boolean = when (this) {
        FCC -> day.fcc > 0
        T_AVG -> day.coverageMinutes != 0 && day.tAvg.isFinite()
        EFF -> day.eff in 1..100
        AVG_W -> day.avgW.isFinite() && day.avgW > 0
        else -> valueOf(day).isFinite()
    }

    /** 取出某一天该指标的值。 */
    fun valueOf(day: TrendDay): Double = when (this) {
        FCC -> day.fcc.toDouble()
        CYCLE -> day.cycle.toDouble()
        T_AVG -> day.tAvg
        CHARGES -> day.charges.toDouble()
        AVG_W -> day.avgW
        EFF -> day.eff.toDouble()
    }
}

/** 趋势曲线上的一个点：x 为桶序号，y 为聚合值，d 为该桶首日（yyyy-MM-dd）。 */
data class TrendBucket(
    val x: Int,
    val y: Double,
    val d: String,
)

/** 趋势序列统计（对应原型 trendStats）。 */
data class TrendStats(
    val first: Double,
    val last: Double,
    val max: Double,
    val min: Double,
    val change: Double,
)

/** 区间摘要：充电次数合计、循环增量、平均效率、最高日均温。 */
data class TrendRangeSummary(
    val totalCharges: Int?,
    val cycleDelta: Int?,
    val avgEff: Int?,
    val maxDayTemp: Double?,
    val temperatureDays: Int,
    val partialTemperatureDays: Int,
    val unknownCoverageDays: Int,
)

data class TrendResult(
    val range: Int,
    val granularity: String,
    val series: List<TrendBucket>,
    val stats: TrendStats?,
    val xLabels: List<String>,
    val summary: TrendRangeSummary,
    val rangeStartDay: String,
    val rangeEndDay: String,
    val validDays: Int,
)

object TrendCalculator {
    val RANGES = listOf(7, 30, 90, 365)

    /** 合并历史每个日期一行；最近可靠日是比较对象，不参与自身基线。 */
    fun resistanceBaseline(days: List<TrendDay>): Double? {
        val history = days.sortedByDescending { it.d }.asSequence()
            .mapNotNull { it.resistance }.filter { it > 0 }
            .drop(1).take(30).sorted().toList()
        if (history.size < 5) return null
        return (history[(history.size - 1) / 2].toDouble() + history[history.size / 2]) / 2
    }

    fun granularityLabel(range: Int): String = when {
        range <= 30 -> "按天"
        range <= 90 -> "按周"
        else -> "按月"
    }

    fun slice(days: List<TrendDay>, range: Int): List<TrendDay> {
        if (days.isEmpty() || range <= 0) return emptyList()
        val end = LocalDate.parse(days.maxOf { it.d })
        return slice(days, end.minusDays(range - 1L), end)
    }

    private fun slice(days: List<TrendDay>, start: LocalDate, end: LocalDate): List<TrendDay> {
        val window = start.toString()..end.toString()
        return days.filter { it.d in window }.sortedBy { it.d }
    }

    fun series(days: List<TrendDay>, range: Int, metric: TrendMetric) = calculate(days, range, metric).series

    fun calculate(days: List<TrendDay>, range: Int, metric: TrendMetric): TrendResult {
        if (days.isEmpty() || range <= 0) {
            return TrendResult(range, granularityLabel(range), emptyList(), null, List(3) { "" },
                rangeSummary(emptyList()), "", "", 0)
        }
        val end = LocalDate.parse(days.maxOf { it.d })
        return calculate(days, end.minusDays(range - 1L), end, metric)
    }

    /** 以所选首日为周起点；按自然月聚合时首尾允许不足整月。空桶保留横轴间距。 */
    fun calculate(days: List<TrendDay>, start: LocalDate, end: LocalDate, metric: TrendMetric): TrendResult {
        require(start <= end)
        val range = ChronoUnit.DAYS.between(start, end).toInt() + 1
        val sliced = slice(days, start, end)
        val valid = sliced.filter(metric::hasSample)
        val month = YearMonth.from(start)
        val groups = valid.groupBy {
            val date = LocalDate.parse(it.d)
            when {
                range <= 30 -> ChronoUnit.DAYS.between(start, date).toInt()
                range <= 90 -> ChronoUnit.DAYS.between(start, date).toInt() / 7
                else -> ChronoUnit.MONTHS.between(month, YearMonth.from(date)).toInt()
            }
        }
        val buckets = groups.map { (index, chunk) ->
            val y = if (metric.aggIsLast) metric.valueOf(chunk.last()) else chunk.map(metric::valueOf).average()
            TrendBucket(index, y, chunk.first().d)
        }
        val values = buckets.map { it.y }
        val stats = if (values.isEmpty()) null else TrendStats(
            values.first(), values.last(), values.max(), values.min(), values.last() - values.first(),
        )
        val labels = if (buckets.isEmpty()) List(3) { "" } else {
            val mid = (buckets.first().x + buckets.last().x + 1L) / 2
            val middle = when {
                buckets.size < 3 -> ""
                range <= 30 -> start.plusDays(mid).toString().drop(5)
                range <= 90 -> start.plusWeeks(mid).toString().drop(5)
                else -> month.plusMonths(mid).atDay(1).toString().drop(5)
            }
            listOf(valid.first().d.drop(5), middle, valid.last().d.drop(5))
        }
        return TrendResult(range, granularityLabel(range), buckets, stats, labels,
            rangeSummary(sliced), start.toString(), end.toString(), valid.size)
    }

    private fun rangeSummary(slice: List<TrendDay>): TrendRangeSummary {
        val efficiency = slice.filter(TrendMetric.EFF::hasSample).map { it.eff }
        val temperatures = slice.filter(TrendMetric.T_AVG::hasSample)
        return TrendRangeSummary(
            totalCharges = slice.takeIf { it.isNotEmpty() }?.sumOf { it.charges },
            cycleDelta = slice.takeIf { it.size >= 2 }?.let { it.last().cycle - it.first().cycle },
            avgEff = efficiency.takeIf { it.isNotEmpty() }?.let { Math.round(it.average()).toInt() },
            maxDayTemp = temperatures.maxOfOrNull { it.tAvg },
            temperatureDays = temperatures.size,
            partialTemperatureDays = temperatures.count { it.coverageMinutes in 1 until 24 * 60 },
            unknownCoverageDays = temperatures.count { it.coverageMinutes == -1 },
        )
    }
}
