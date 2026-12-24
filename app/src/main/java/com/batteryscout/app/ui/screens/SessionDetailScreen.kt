package com.batteryscout.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.batteryscout.app.data.ThresholdRules
import com.batteryscout.app.data.model.ChargeSession
import com.batteryscout.app.data.model.SessionPoint
import com.batteryscout.app.ui.components.BackButton
import com.batteryscout.app.ui.components.BsCard
import com.batteryscout.app.ui.components.BsText
import com.batteryscout.app.ui.components.Format
import com.batteryscout.app.ui.components.KpiCard
import com.batteryscout.app.ui.components.LineChart
import com.batteryscout.app.ui.components.SegmentedControl
import com.batteryscout.app.ui.components.chartSeries
import com.batteryscout.app.ui.components.batteryRefs
import com.batteryscout.app.ui.theme.BatteryScoutColors
import com.batteryscout.app.ui.theme.color

/** 会话详情可切换的 5 个指标（顺序与原型 METRICS 一致）。 */
private enum class SessionMetric(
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
    TEMP("t", "温度", "℃", BatteryScoutColors.Orange, 0, null),
    POWER("p", "功率", "W", BatteryScoutColors.Purple, 1, null);

    fun value(p: SessionPoint): Double? = when (this) {
        SOC -> p.soc.toDouble()
        CURRENT -> p.i
        VOLTAGE -> p.v
        TEMP -> p.t.toDouble()
        POWER -> p.p
    }
}

/** 充电会话详情页：3 项数据卡 + 指标切换折线图 + 会话指标。 */
@Composable
fun SessionDetailScreen(
    session: ChargeSession,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    var metricKey by rememberSaveable { mutableStateOf(SessionMetric.SOC.key) }
    val scrollState = rememberScrollState()

    val range = if (session.end != null) {
        Format.sessionRange(session.start, session.end)
    } else {
        "${session.start} → 日志结束"
    }
    val hasSamples = session.pts.isNotEmpty()
    val peakInput = session.peakInW.takeIf { it > 0 }
    val powerRating = ThresholdRules.judge(ThresholdRules.Kind.CHARGE_POWER, peakInput)
    val cycle = session.cycle.takeIf { hasSamples || it > 0 }
    val delta = session.endCap - session.startCap
    val typeColor = when (session.type) {
        "PPS" -> BatteryScoutColors.Purple
        "PD" -> BatteryScoutColors.Blue
        else -> BatteryScoutColors.Green
    }

    val xLabels = remember(session.durMin) {
        listOf(
            "0",
            "${Math.round(session.durMin / 2.0)} 分钟",
            "${session.durMin} 分钟",
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 2.dp, end = 2.dp, top = 8.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton(onClick = onBack)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                BsText(
                    text = "充电会话",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.2.sp,
                    lineHeight = 23.sp,
                    modifier = Modifier.testTag("session_detail_title"),
                )
                Spacer(Modifier.height(3.dp))
                BsText(
                    text = "$range · ${session.type}",
                    fontSize = 11.5.sp,
                    color = BatteryScoutColors.Muted,
                    lineHeight = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // 3 项数据卡
        BsCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TrioItem(
                    label = "电量",
                    value = "${session.startSoc}% → ${session.endSoc}%",
                    modifier = Modifier.weight(1f),
                )
                TrioItem(
                    label = "时长",
                    value = "${session.durMin} 分钟",
                    modifier = Modifier.weight(1f),
                )
                TrioItem(
                    label = "充入",
                    value = "${if (delta >= 0) "+" else ""}$delta mAh",
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        // 图表卡
        BsCard {
            val metric = SessionMetric.entries.firstOrNull { it.key == metricKey } ?: SessionMetric.SOC
            val series = remember(session.pts, metric) {
                chartSeries(session.pts, { it.m.toFloat() }, metric::value)
            }
            SegmentedControl(
                options = remember { SessionMetric.entries.map { it.key to it.label } },
                selected = metric.key,
                onSelect = { metricKey = it },
                modifier = Modifier.padding(bottom = 10.dp),
                testTagPrefix = "session_metric",
            )
            LineChart(
                points = series.points,
                color = metric.color,
                decimals = metric.decimals,
                height = 160f,
                xLabels = xLabels,
                fixedY = metric.fixed,
                refs = when (metric) {
                    SessionMetric.SOC -> batteryRefs(ThresholdRules.Kind.SOC)
                    SessionMetric.TEMP -> batteryRefs(ThresholdRules.Kind.CHARGE_TEMP)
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
            BsText(
                text = "以上统计仅基于曲线降采样点，缺失值不计入",
                fontSize = 10.5.sp,
                color = BatteryScoutColors.Muted2,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Spacer(Modifier.height(12.dp))

        // 会话指标
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                KpiCard(
                    label = "峰值电流",
                    value = if (hasSamples) Format.jsFixed(session.maxI, 2) else "—",
                    unit = "A",
                    modifier = Modifier.weight(1f),
                )
                KpiCard(
                    label = "峰值输入功率",
                    value = peakInput?.let { Format.jsNumber(it) } ?: "—",
                    valueColor = powerRating?.color() ?: BatteryScoutColors.Text,
                    sub = powerRating?.label,
                    unit = "W",
                    modifier = Modifier.weight(1f),
                )
            }
            BsCard {
                ChargeEfficiencyRows(session.eff, session.stableEff, session.stableSamples)
                Spacer(Modifier.height(10.dp))
                TemperatureRows(ThresholdRules.Kind.CHARGE_TEMP, session.chargePeakTemp, session.hotMinutes)
                if (session.maxUsbT != 0) {
                    BsText(
                        text = "USB 口峰温 ${session.maxUsbT}℃",
                        fontSize = 10.5.sp,
                        color = BatteryScoutColors.Muted2,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                KpiCard(
                    label = "充电协议",
                    value = session.type,
                    valueColor = typeColor,
                    modifier = Modifier.weight(1f),
                )
                KpiCard(
                    label = "循环次数",
                    value = cycle?.toString() ?: "—",
                    unit = "次",
                    badge = ThresholdRules.judge(ThresholdRules.Kind.CYCLE, cycle),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun TrioItem(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        BsText(
            text = label,
            fontSize = 10.sp,
            color = BatteryScoutColors.Muted,
            lineHeight = 13.sp,
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        BsText(
            text = value,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 19.sp,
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
