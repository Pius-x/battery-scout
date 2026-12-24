package com.batteryscout.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.batteryscout.app.data.ThresholdRules
import com.batteryscout.app.data.TrendCalculator
import com.batteryscout.app.data.TrendMetric
import com.batteryscout.app.data.model.TrendDay
import java.time.LocalDate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.batteryscout.app.ui.components.BsCard
import com.batteryscout.app.ui.components.BsText
import com.batteryscout.app.ui.components.CardHead
import com.batteryscout.app.ui.components.ChartPoint
import com.batteryscout.app.ui.components.ChartRef
import com.batteryscout.app.ui.components.Format
import com.batteryscout.app.ui.components.KpiCard
import com.batteryscout.app.ui.components.LineChart
import com.batteryscout.app.ui.components.SectionHead
import com.batteryscout.app.ui.components.SyncToggleRow
import com.batteryscout.app.ui.theme.BatteryScoutColors
import com.batteryscout.app.ui.theme.color
import kotlin.math.abs

/** 选中指标 chip 的文字色（原型 `.mchip.active`）。 */
private val ActiveMetricInk = Color(0xFF9DF0B8)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TrendScreen(
    trend: List<TrendDay>,
    lastSync: String?,
    designCapacity: Int,
    logDir: String,
    syncOn: Boolean,
    onToggleSync: (Boolean) -> Unit,
) {
    val latest = remember(trend) { trend.maxOfOrNull { LocalDate.parse(it.d) } }
    val earliest = remember(trend) { trend.minOfOrNull { LocalDate.parse(it.d) } }
    var start by rememberSaveable(logDir, latest) { mutableStateOf(latest?.minusDays(6)) }
    var end by rememberSaveable(logDir, latest) { mutableStateOf(latest) }
    var picking by rememberSaveable(logDir, latest) { mutableStateOf(false) }
    var metricKey by rememberSaveable { mutableStateOf(TrendMetric.FCC.key) }
    val metric = TrendMetric.entries.firstOrNull { it.key == metricKey } ?: TrendMetric.FCC
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BsText("长期趋势", Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        val subtitle = when {
            latest == null -> "暂无日志摘要"
            else -> "已持久化 ${trend.size} 天摘要 · 截至 $latest"
        }
        BsText(subtitle, Modifier.padding(vertical = 8.dp), color = BatteryScoutColors.Muted, fontSize = 12.sp)
        if (remember(trend) { trend.any { it.legacyUtc } }) {
            BsText("部分历史摘要仍按 UTC 分日，重新读取对应原始日志后将按 UTC+8 更新。",
                Modifier.padding(bottom = 8.dp), color = BatteryScoutColors.Muted, fontSize = 11.sp)
        }
        BsCard {
            SyncToggleRow(
                title = "后台采集",
                subtitle = if (syncOn) "约每日一次，具体时间由系统安排" else "已暂停自动采集",
                checked = syncOn,
                onCheckedChange = onToggleSync,
            )
            if (!lastSync.isNullOrBlank()) {
                BsText("上次同步 $lastSync", color = BatteryScoutColors.Muted, fontSize = 11.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        if (latest == null || earliest == null) {
            BsText("同步日志后可查看趋势。没有有效样本的日期不计入对应指标。", color = BatteryScoutColors.Muted)
            return@Column
        }
        val from = start ?: return@Column
        val to = end ?: return@Column
        val result = remember(trend, from, to, metric) { TrendCalculator.calculate(trend, from, to, metric) }
        val granularity = result.granularity
        val rangeSummary = result.summary
        SectionHead(title = "时间范围", trailing = "共 ${result.range} 天 · 含首尾")
        val shape = RoundedCornerShape(10.dp)
        Row(
            Modifier.fillMaxWidth().clip(shape).background(Color(0xFF1A2231))
                .border(1.dp, BatteryScoutColors.Blue.copy(alpha = 0.3f), shape)
                .testTag("trend_range_picker").semantics { contentDescription = "选择日期范围" }
                .clickable { picking = true }.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BsText("$from  →  $to", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            BsText("选择 ›", color = BatteryScoutColors.Blue)
        }
        if (picking) {
            TrendDatePicker(earliest, latest, from, to, onDismiss = { picking = false }) { a, b ->
                start = a
                end = b
                picking = false
            }
        }
        Spacer(Modifier.height(12.dp))

        // 指标 chips
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TrendMetric.entries.forEach { m ->
                MetricChip(
                    label = m.label,
                    active = m == metric,
                    onClick = { metricKey = m.key },
                )
            }
        }
        Spacer(Modifier.height(8.dp))

        // 采样粒度行
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BsText(
                    text = "采样粒度：",
                    fontSize = 10.5.sp,
                    color = BatteryScoutColors.Muted2,
                    lineHeight = 14.sp,
                )
                BsText(
                    text = granularity,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BatteryScoutColors.Text,
                    lineHeight = 14.sp,
                    modifier = Modifier.testTag("trend_granularity"),
                )
            }
            BsText(
                text = "${result.series.size} 个数据点",
                fontSize = 10.5.sp,
                color = BatteryScoutColors.Muted2,
                lineHeight = 14.sp,
                modifier = Modifier.testTag("trend_points"),
            )
        }
        Spacer(Modifier.height(8.dp))

        BsText("${metric.label}有效数据：${result.validDays} / ${result.range} 天",
            color = BatteryScoutColors.Muted, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))

        // 折线图卡
        BsCard {
            CardHead(
                title = metric.label,
                trailing = "${metric.unit} · $granularity",
            )
            val stats = result.stats
            if (stats == null) {
                BsText("所选区间暂无${metric.label}数据", Modifier.padding(vertical = 24.dp),
                    color = BatteryScoutColors.Muted)
            } else {
                LineChart(
                    points = result.series.map { ChartPoint(it.x.toFloat(), it.y.toFloat()) },
                    color = metric.color(),
                    decimals = metric.decimals,
                    height = 168f,
                    xLabels = result.xLabels,
                    refs = trendRefs(metric, designCapacity),
                )
                Spacer(Modifier.height(8.dp))
                val eps = Math.pow(10.0, -metric.decimals.toDouble()) / 2.0
                val delta = if (abs(stats.change) < eps) 0.0 else stats.change
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    ChartStat("最新", Format.jsFixed(stats.last, metric.decimals))
                    ChartStat("最高", Format.jsFixed(stats.max, metric.decimals))
                    ChartStat("最低", Format.jsFixed(stats.min, metric.decimals))
                    val change = if (result.series.size < 2) "—" else
                        (if (delta > 0) "+" else "") + Format.jsFixed(delta, metric.decimals)
                    ChartStat("变化", change)
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        // 区间摘要
        SectionHead(
            title = "区间摘要",
            trailing = "${result.rangeStartDay.drop(5)} → ${result.rangeEndDay.drop(5)}",
        )
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                KpiCard(
                    label = "充电次数",
                    value = rangeSummary.totalCharges?.toString() ?: "—",
                    unit = "次",
                    sub = "区间合计",
                    modifier = Modifier.weight(1f),
                )
                KpiCard(
                    label = "循环增量",
                    value = rangeSummary.cycleDelta?.let { if (it > 0) "+$it" else it.toString() } ?: "—",
                    unit = "次",
                    sub = "区间内",
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                KpiCard(
                    label = "平均充电效率",
                    value = rangeSummary.avgEff?.toString() ?: "—",
                    unit = "%",
                    badge = ThresholdRules.judge(ThresholdRules.Kind.EFFICIENCY, rangeSummary.avgEff),
                    sub = "区间平均",
                    modifier = Modifier.weight(1f),
                )
                KpiCard(
                    label = "最高日均温",
                    value = rangeSummary.maxDayTemp?.let { Format.jsFixed(it, 1) } ?: "—",
                    unit = "℃",
                    badge = ThresholdRules.judge(ThresholdRules.Kind.DAILY_TEMP, rangeSummary.maxDayTemp),
                    sub = "有效 ${rangeSummary.temperatureDays} 天",
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        BsCard {
            BsText("采样说明", fontWeight = FontWeight.SemiBold)
            val coverage = if (rangeSummary.temperatureDays == 0) "所选区间暂无有效日均温。" else
                "日均温有效 ${rangeSummary.temperatureDays} 天，其中部分数据 ${rangeSummary.partialTemperatureDays} 天，" +
                    "覆盖未知 ${rangeSummary.unknownCoverageDays} 天。"
            BsText(
                coverage + "覆盖 0 分钟不计入日均温；不足 24 小时仅代表采样时段。旧版摘要覆盖未知，未经验证的满电容量不计入趋势。",
                Modifier.padding(top = 8.dp), color = BatteryScoutColors.Muted, fontSize = 11.sp,
            )
            BsText(
                "30 天内按天显示，31 至 90 天按周显示，更长区间按自然月显示。循环次数取每段末值，其他指标取有效日均值。缺失值不计入统计。",
                Modifier.padding(top = 8.dp), color = BatteryScoutColors.Muted, fontSize = 11.sp,
            )
            BsText("日志目录：$logDir", Modifier.padding(top = 8.dp), color = BatteryScoutColors.Muted2, fontSize = 11.sp)
        }
    }
}

/** 图下方统计项：灰色标签 + 加粗数值。 */
@Composable
private fun ChartStat(
    label: String,
    value: String,
    valueColor: Color = BatteryScoutColors.Text,
) {
    Column {
        BsText(
            text = label,
            fontSize = 10.5.sp,
            color = BatteryScoutColors.Muted2,
            lineHeight = 14.sp,
            maxLines = 1,
            softWrap = false,
        )
        BsText(
            text = value,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            lineHeight = 14.sp,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** 指标 chip（`.mchip`）：选中态绿色底 + 边框 + 浅绿文字。 */
@Composable
private fun MetricChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(9.dp)
    val bg = if (active) BatteryScoutColors.Green.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.04f)
    val borderColor = if (active) BatteryScoutColors.Green.copy(alpha = 0.4f) else BatteryScoutColors.Line
    val textColor = if (active) ActiveMetricInk else BatteryScoutColors.Muted
    Box(
        modifier = Modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        BsText(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = textColor,
            lineHeight = 15.sp,
            maxLines = 1,
            softWrap = false,
        )
    }
}

private fun trendRefs(metric: TrendMetric, designCapacity: Int): List<ChartRef> {
    fun reference(kind: ThresholdRules.Kind, value: Int, label: String, y: Int = value) = ChartRef(
        y.toFloat(), label, ThresholdRules.judge(kind, value)?.color() ?: BatteryScoutColors.Muted,
    )
    val line = when (metric) {
        TrendMetric.FCC -> {
            if (designCapacity <= 0) return emptyList()
            val percent = ThresholdRules.HEALTH_REFERENCE
            val capacity = Math.round(designCapacity * (percent / 100.0)).toInt()
            reference(ThresholdRules.Kind.HEALTH, percent, "$percent% 健康线 $capacity", capacity)
        }
        TrendMetric.T_AVG -> ThresholdRules.DAILY_WARM_C.let {
            reference(ThresholdRules.Kind.DAILY_TEMP, it, "$it℃ 日均温参考线")
        }
        TrendMetric.EFF -> ThresholdRules.EFF_REFERENCE.let {
            reference(ThresholdRules.Kind.EFFICIENCY, it, "$it% 效率参考线")
        }
        else -> return emptyList()
    }
    return listOf(line)
}

/** 趋势指标对应的曲线色（与原型 TREND_METRICS 一致）。 */
private fun TrendMetric.color(): Color = when (this) {
    TrendMetric.FCC -> BatteryScoutColors.Green
    TrendMetric.CYCLE -> BatteryScoutColors.Blue
    TrendMetric.T_AVG -> BatteryScoutColors.Orange
    TrendMetric.CHARGES -> BatteryScoutColors.Cyan
    TrendMetric.AVG_W -> BatteryScoutColors.Purple
    TrendMetric.EFF -> BatteryScoutColors.Yellow
}
