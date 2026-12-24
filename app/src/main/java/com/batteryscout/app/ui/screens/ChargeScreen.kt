package com.batteryscout.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.batteryscout.app.data.ThresholdRules
import com.batteryscout.app.data.ThresholdRules.Kind
import com.batteryscout.app.data.model.BatteryData
import com.batteryscout.app.data.model.ChargeSession
import com.batteryscout.app.ui.components.BsCard
import com.batteryscout.app.ui.components.BsText
import com.batteryscout.app.ui.components.CardHead
import com.batteryscout.app.ui.components.Format
import com.batteryscout.app.ui.components.KpiCard
import com.batteryscout.app.ui.components.LegendRow
import com.batteryscout.app.ui.components.SectionHead
import com.batteryscout.app.ui.components.SessionRow
import com.batteryscout.app.ui.components.StackBar
import com.batteryscout.app.ui.components.StackSegment
import com.batteryscout.app.ui.theme.BatteryScoutColors
import com.batteryscout.app.ui.theme.color

/** 充电页：3 个 mini KPI + 协议堆叠条 + 全部充电会话列表（时间倒序）。 */
@Composable
fun ChargeScreen(
    data: BatteryData,
    onOpenSession: (Int) -> Unit,
) {
    val summary = data.summary
    val sessions = data.sessions
    val n = sessions.size
    val protocols = remember(sessions) {
        val pps = ProtocolStats("PPS", BatteryScoutColors.Purple)
        val pd = ProtocolStats("PD", BatteryScoutColors.Blue)
        val other = ProtocolStats("其他", BatteryScoutColors.Green)
        for (session in sessions) {
            val stats = when (session.type) {
                "PPS" -> pps
                "PD" -> pd
                else -> other
            }
            stats.count++
            if (session.peakInW > 0) stats.peak = maxOf(stats.peak ?: 0.0, session.peakInW)
        }
        listOfNotNull(pps, pd, other.takeIf { it.count > 0 })
    }
    val ordered = remember(sessions) { sessions.asReversed() }
    // 前两行随页头组合，小屏也能直接定位第二行再滚动。
    val previewCount = minOf(2, n)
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
                    text = "充电分析",
                    fontSize = 20.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    letterSpacing = 0.2.sp,
                    lineHeight = 25.sp,
                )
                Spacer(Modifier.height(3.dp))
                BsText(
                    text = "$n 次充电会话 · ${summary.closedSessions} 次完整",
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
                    label = "充电次数",
                    value = n.toString(),
                    unit = "次",
                    mini = true,
                    modifier = Modifier.weight(1f),
                )
                KpiCard(
                    label = "充电时长",
                    value = Format.minutesToHours(summary.statusDur.charging, 1),
                    unit = "h",
                    mini = true,
                    modifier = Modifier.weight(1f),
                )
                val peak = protocols.mapNotNull { it.peak }.maxOrNull()
                KpiCard(
                    label = "峰值输入功率",
                    value = peak?.let { Format.jsNumber(it) } ?: "—",
                    unit = "W",
                    valueColor = ThresholdRules.judge(Kind.CHARGE_POWER, peak)?.color() ?: BatteryScoutColors.Text,
                    mini = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(12.dp))
            BsCard {
                ChargeEfficiencyRows(summary.effMedian.takeIf { summary.effSamples > 0 }, summary.stableEff, summary.stableSamples)
                Spacer(Modifier.height(10.dp))
                TemperatureRows(Kind.CHARGE_TEMP, summary.chargePeakTemp, summary.chargeHotMinutes)
            }
            Spacer(Modifier.height(12.dp))

            // 充电协议
            BsCard {
                CardHead(title = "充电协议", trailing = "按会话主协议")
                StackBar(
                    segments = protocols.map { StackSegment(it.count.toFloat(), it.color) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(12.dp),
                )
                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    protocols.forEach { stats ->
                        val peak = stats.peak?.let { "${Format.jsNumber(it)}W" } ?: "—"
                        val rating = ThresholdRules.judge(Kind.CHARGE_POWER, stats.peak)
                        LegendRow(
                            dotColor = stats.color,
                            label = "${stats.label} · ${stats.count} 次",
                            value = "输入峰值 $peak" + (rating?.let { " · ${it.label}" } ?: ""),
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))

            // 充电会话
            SectionHead(title = "充电会话", trailing = "按时间倒序 · 点击查看曲线")
            if (ordered.isEmpty()) {
                BsCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp)) {
                    BsText(
                        text = "暂无充电会话",
                        fontSize = 11.5.sp,
                        color = BatteryScoutColors.Muted,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
            }
            repeat(previewCount) { index ->
                ChargeRow(ordered[index], index, ordered.lastIndex, onOpenSession)
            }
        }
        items(count = n - previewCount, key = { ordered[it + previewCount].id }) { offset ->
            val index = offset + previewCount
            ChargeRow(ordered[index], index, ordered.lastIndex, onOpenSession)
        }
    }
}

@Composable
internal fun ChargeEfficiencyRows(full: Int?, stable: Double?, samples: Int) {
    val verdict = ThresholdRules.stableEfficiency(stable, samples)
    LegendRow(BatteryScoutColors.Muted2, "全程充电效率 · 中位数", full?.let { "$it%" } ?: "—")
    Spacer(Modifier.height(7.dp))
    val value = stable?.let { "${Format.jsFixed(it, 1)}%" } ?: "—"
    LegendRow(verdict.color(), "稳定充电效率", "$value · ${verdict.label}")
    BsText(
        text = "输入 ≥ ${Format.jsNumber(ThresholdRules.STABLE_W)}W · 电量 20–80% · $samples 个样本",
        fontSize = 10.5.sp,
        color = BatteryScoutColors.Muted2,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
internal fun TemperatureRows(kind: Kind, peak: Int?, minutes: List<Int>) {
    val verdict = ThresholdRules.judge(kind, peak)
    val label = if (kind == Kind.CHARGE_TEMP) "充电峰温" else "放电峰温"
    val value = peak?.let { "$it℃" } ?: "—"
    LegendRow(verdict?.color() ?: BatteryScoutColors.Muted2, label, value + (verdict?.let { " · ${it.label}" } ?: ""))
    BsText(
        text = listOf(ThresholdRules.HOT_C, ThresholdRules.HIGH_C).mapIndexed { index, threshold ->
            val duration = minutes.getOrNull(index)?.let { "$it 分钟" } ?: "—"
            "≥$threshold℃ $duration"
        }.joinToString(" · "),
        fontSize = 10.5.sp,
        color = BatteryScoutColors.Muted,
        modifier = Modifier.padding(top = 4.dp),
    )
}

private class ProtocolStats(val label: String, val color: Color) {
    var count = 0
    var peak: Double? = null
}

@Composable
private fun ChargeRow(session: ChargeSession, index: Int, lastIndex: Int, onOpenSession: (Int) -> Unit) {
    ListCardRow(index, lastIndex, verticalPadding = 2.dp) {
        SessionRow(session = session, onClick = { onOpenSession(session.id) })
        if (index < lastIndex) {
            HorizontalDivider(thickness = 1.dp, color = BatteryScoutColors.Line)
        }
    }
}

/** 每行只绘制整张 BsCard 的对应部分，非首尾的圆角延伸到裁剪区外。 */
@Composable
internal fun ListCardRow(index: Int, lastIndex: Int, verticalPadding: Dp = 14.dp, content: @Composable () -> Unit) {
    val first = index == 0
    val last = index == lastIndex
    Column(
        modifier = Modifier.fillMaxWidth().clipToBounds().drawBehind {
            val radius = 18.dp.toPx()
            val stroke = 1.dp.toPx()
            val top = if (first) 0f else radius
            val bottom = if (last) 0f else radius
            val h = size.height + top + bottom
            drawRoundRect(BatteryScoutColors.Card, Offset(0f, -top), Size(size.width, h), CornerRadius(radius))
            drawRoundRect(
                color = BatteryScoutColors.Line,
                topLeft = Offset(stroke / 2, stroke / 2 - top),
                size = Size(size.width - stroke, h - stroke),
                cornerRadius = CornerRadius(radius - stroke / 2),
                style = Stroke(stroke),
            )
        }.padding(
            start = 14.dp, end = 14.dp,
            top = if (first) verticalPadding else 0.dp,
            bottom = if (last) verticalPadding else 0.dp,
        ),
    ) { content() }
}
