package com.batteryscout.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.batteryscout.app.data.ThresholdRules
import com.batteryscout.app.data.ThresholdRules.Kind
import com.batteryscout.app.data.model.BatteryData
import com.batteryscout.app.data.model.DaySummary
import com.batteryscout.app.data.model.DischargePoint
import com.batteryscout.app.ui.components.BsCard
import com.batteryscout.app.ui.components.BsText
import com.batteryscout.app.ui.components.CardHead
import com.batteryscout.app.ui.components.Format
import com.batteryscout.app.ui.components.KpiCard
import com.batteryscout.app.ui.components.LegendRow
import com.batteryscout.app.ui.components.LineChart
import com.batteryscout.app.ui.components.SectionHead
import com.batteryscout.app.ui.components.SegmentedControl
import com.batteryscout.app.ui.components.StackBar
import com.batteryscout.app.ui.components.StackSegment
import com.batteryscout.app.ui.components.TempHistogram
import com.batteryscout.app.ui.components.chartSeries
import com.batteryscout.app.ui.components.batteryRefs
import com.batteryscout.app.ui.theme.BatteryScoutColors
import com.batteryscout.app.ui.theme.color
import kotlin.math.abs

/** 放电页可切换的 4 个指标（顺序与原型 DMETRICS 一致，电流取绝对值）。 */
private enum class DischargeMetric(
    val key: String,
    val label: String,
    val unit: String,
    val color: Color,
    val decimals: Int,
    val fixed: Triple<Float, Float, Float>?,
) {
    SOC("soc", "电量", "%", BatteryScoutColors.Green, 0, Triple(0f, 100f, 25f)),
    CURRENT("i", "电流", "A", BatteryScoutColors.Blue, 2, null),
    VOLTAGE("v", "电压", "V", BatteryScoutColors.Cyan, 2, null),
    TEMP("t", "温度", "℃", BatteryScoutColors.Orange, 0, null);

    fun value(p: DischargePoint): Double = when (this) {
        SOC -> p.soc.toDouble()
        CURRENT -> abs(p.i)
        VOLTAGE -> p.v
        TEMP -> p.tbat.toDouble()
    }
}

/** 放电页：mini KPI + 负载分档 + 放电曲线 + 温度分布 + 异常事件 + 每日摘要。 */
@Composable
fun DischargeScreen(
    data: BatteryData,
) {
    val s = data.summary
    var metricKey by rememberSaveable { mutableStateOf(DischargeMetric.SOC.key) }

    val disHours = Format.minutesToHours(s.statusDur.discharging, 1)
    val bands = ThresholdRules.bands(Kind.LOAD_POWER)
    val totalMinutes = s.loadMinutes.take(bands.size).sum()
    val avgPower = s.avgDischargeW.takeIf { s.statusDur.discharging > 0 }
    val load = ThresholdRules.judge(Kind.LOAD_POWER, avgPower)

    val xLabels = remember(data.dischargeStart, data.dischargeEnd) {
        listOf(data.dischargeStart.substringAfter(' ', ""), "", data.dischargeEnd.substringAfter(' ', ""))
    }
    val tCnt = remember(data.tempHist) { data.tempHist.values.sum() }
    val tempSummary = remember(data.tempHist) {
        if (tCnt > 0) {
            val avg = data.tempHist.entries.sumOf { (temp, count) -> temp.toDouble() * count } / tCnt
            "$tCnt 个采样 · 平均 ${Format.jsFixed(avg, 1)}℃"
        } else {
            "0 个采样"
        }
    }
    val curveRange = listOf(data.dischargeStart, data.dischargeEnd).filter { it.isNotBlank() }.joinToString(" → ")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
    ) {
        item {
            // Header
            Column(
                modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 8.dp, bottom = 12.dp),
            ) {
                BsText(
                    text = "放电分析",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.2.sp,
                    lineHeight = 25.sp,
                )
                Spacer(Modifier.height(3.dp))
                BsText(
                    text = "${Format.sliceTs(s.firstTs, 5, 10)} → ${Format.sliceTs(s.lastTs, 5, 10)} · 放电 $disHours 小时",
                    fontSize = 11.5.sp,
                    color = BatteryScoutColors.Muted,
                    lineHeight = 15.sp,
                )
            }

            // 3 个 mini KPI
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                KpiCard(
                    label = "平均电流",
                    value = Format.jsFixed(s.avgDischargeI, 2),
                    unit = "A",
                    mini = true,
                    modifier = Modifier.weight(1f),
                )
                KpiCard(
                    label = "平均功率",
                    value = avgPower?.let { Format.jsFixed(it, 2) } ?: "—",
                    valueColor = load?.color() ?: BatteryScoutColors.Text,
                    unit = "W",
                    mini = true,
                    modifier = Modifier.weight(1f),
                )
                KpiCard(
                    label = "放电时长",
                    value = disHours,
                    unit = "h",
                    mini = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(12.dp))

            // 负载分档
            BsCard {
                CardHead(title = "放电功率分布", trailing = load?.let { "平均 · ${it.label}" } ?: "按放电时间")
                if (totalMinutes > 0) {
                    StackBar(
                        segments = bands.mapIndexed { index, band ->
                            StackSegment((s.loadMinutes.getOrNull(index) ?: 0).toFloat(), band.verdict.color())
                        },
                        modifier = Modifier.fillMaxWidth().height(12.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                }
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    bands.forEachIndexed { index, band ->
                        val minutes = s.loadMinutes.getOrNull(index)
                        LegendRow(
                            dotColor = band.verdict.color(),
                            label = "${band.label} ${band.range}",
                            value = if (minutes != null && totalMinutes > 0) {
                                "${Format.fmtMin(minutes)} · ${Format.percent(minutes, totalMinutes)}%"
                            } else "—",
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))

        }
        item {
            // 放电曲线
            BsCard {
                CardHead(title = "放电曲线", trailing = curveRange)
                val metric = DischargeMetric.entries.firstOrNull { it.key == metricKey } ?: DischargeMetric.SOC
                val series = remember(data.dischargePts, metric) {
                    chartSeries(data.dischargePts, { it.m.toFloat() }, metric::value)
                }
                SegmentedControl(
                    options = remember { DischargeMetric.entries.map { it.key to it.label } },
                    selected = metric.key,
                    onSelect = { metricKey = it },
                    modifier = Modifier.padding(bottom = 10.dp),
                )
                LineChart(
                    points = series.points,
                    color = metric.color,
                    decimals = metric.decimals,
                    height = 156f,
                    xLabels = xLabels,
                    fixedY = metric.fixed,
                    refs = when (metric) {
                        DischargeMetric.SOC -> batteryRefs(ThresholdRules.Kind.SOC)
                        DischargeMetric.TEMP -> batteryRefs(ThresholdRules.Kind.DISCHARGE_TEMP)
                        else -> emptyList()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    ChartStat("最高", Format.fmtMetric(series.peak, metric.unit, metric.decimals))
                    ChartStat("平均", Format.fmtMetric(series.avg, metric.unit, metric.decimals))
                    ChartStat("最低", Format.fmtMetric(series.low, metric.unit, metric.decimals))
                }
            }
            Spacer(Modifier.height(12.dp))

        }
        item {
            BsCard {
                TemperatureRows(Kind.DISCHARGE_TEMP, s.dischargePeakTemp, s.dischargeHotMinutes)
            }
            Spacer(Modifier.height(12.dp))
            // 电池温度分布
            BsCard {
                CardHead(
                    title = "电池温度分布",
                    trailing = tempSummary,
                )
                TempHistogram(
                    hist = data.tempHist,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (tCnt > 0) BsText(
                    text = "全部状态 · tbat（℃），${s.minT}℃（最低）至 ${s.maxT}℃（最高）",
                    fontSize = 10.5.sp,
                    color = BatteryScoutColors.Muted2,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Spacer(Modifier.height(12.dp))

            // 异常事件
            SectionHead(title = "异常事件")
            if (data.lowEvents.isEmpty()) EmptyListCard("暂无异常事件")
        }
        items(data.lowEvents.size, contentType = { "event" }) { index ->
            val event = data.lowEvents[index]
            val verdict = if (event.capacityAnomaly) null else ThresholdRules.judge(Kind.SOC, event.minSoc)
            val title = if (event.capacityAnomaly) "容量异常" else verdict?.label ?: "低电量"
            ListCardRow(index, data.lowEvents.lastIndex) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 5.dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(verdict?.color() ?: BatteryScoutColors.Orange),
                    )
                    Spacer(Modifier.width(9.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        BsText(
                            text = "$title · ${event.start} → ${event.end}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 16.sp,
                        )
                        BsText(
                            text = if (event.capacityAnomaly) {
                                "剩余容量为零 · 最低电量 ${event.minSoc}% · ${event.durMin} 分钟"
                            } else {
                                "SOC ≤ ${ThresholdRules.LOW_SOC}% · 最低 ${event.minSoc}% · 持续 ${event.durMin} 分钟"
                            },
                            fontSize = 10.5.sp,
                            color = BatteryScoutColors.Muted,
                            lineHeight = 15.sp,
                        )
                    }
                }
            }
        }
        item {
            Spacer(Modifier.height(12.dp))
            SectionHead(title = "每日摘要")
            if (data.days.isEmpty()) EmptyListCard("暂无每日摘要")
        }
        items(data.days.size, key = { data.days[it].day }, contentType = { "day" }) { index ->
            ListCardRow(index, data.days.lastIndex) {
                val day = data.days[index]
                DayRow(day)
                if (day.coverageMinutes in 0 until 1440) {
                    BsText("部分数据 · 覆盖 ${Format.fmtMin(day.coverageMinutes)}", fontSize = 10.5.sp, color = BatteryScoutColors.Muted)
                }
                if (index < data.days.lastIndex) {
                    HorizontalDivider(thickness = 1.dp, color = BatteryScoutColors.Line)
                }
            }
        }
    }
}

@Composable
private fun EmptyListCard(message: String) {
    BsCard {
        BsText(
            text = message,
            fontSize = 11.5.sp,
            color = BatteryScoutColors.Muted,
            modifier = Modifier.padding(vertical = 8.dp),
        )
    }
}

@Composable
private fun DayRow(day: DaySummary) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BsText(
            text = day.day.drop(5),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 15.sp,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.width(34.dp),
        )
        Spacer(Modifier.width(8.dp))
        BsText(
            text = "${day.charges} 次 · 充 ${Format.fmtMin(day.chargeMin)} · 放 ${Format.fmtMin(day.disMin)}",
            fontSize = 10.5.sp,
            color = BatteryScoutColors.Muted,
            lineHeight = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            softWrap = false,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        BsText(
            text = (if (day.coverageMinutes == 0) "—" else "${Format.jsNumber(day.tbatAvg)}℃") +
                " · ${day.cycles.firstOrNull() ?: 0}→${day.cycles.lastOrNull() ?: 0}",
            fontSize = 10.5.sp,
            color = BatteryScoutColors.Muted2,
            lineHeight = 14.sp,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun ChartStat(label: String, value: String) {
    Row {
        BsText(
            text = "$label ",
            fontSize = 10.5.sp,
            color = BatteryScoutColors.Muted2,
            lineHeight = 14.sp,
            modifier = Modifier.alignByBaseline(),
        )
        BsText(
            text = value,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 14.sp,
            modifier = Modifier.alignByBaseline(),
        )
    }
}
