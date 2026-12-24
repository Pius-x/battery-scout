package com.batteryscout.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.batteryscout.app.data.HealthCalculator
import com.batteryscout.app.data.ThresholdRules
import com.batteryscout.app.data.model.BatteryData
import com.batteryscout.app.data.model.LatestSnapshot
import com.batteryscout.app.ui.components.BsCard
import com.batteryscout.app.ui.components.BsChip
import com.batteryscout.app.ui.components.BsText
import com.batteryscout.app.ui.components.CardHead
import com.batteryscout.app.ui.components.Format
import com.batteryscout.app.ui.components.HealthRing
import com.batteryscout.app.ui.components.KpiCard
import com.batteryscout.app.ui.components.SectionHead
import com.batteryscout.app.ui.components.SessionRow
import com.batteryscout.app.ui.theme.BatteryScoutColors
import com.batteryscout.app.ui.theme.healthStyle
import com.batteryscout.app.ui.theme.color
import com.batteryscout.app.ui.components.ThresholdBadge

/** 概览页：健康度 Hero + 最新状态 + 关键指标 + 最近充电。 */
@Composable
fun OverviewScreen(
    data: BatteryData,
    logDir: String,
    designCapacity: Int,
    onRefresh: () -> Unit,
    refreshing: Boolean,
    onOpenChargeAll: () -> Unit,
    onOpenSession: (Int) -> Unit,
) {
    val summary = data.summary
    val scrollState = rememberScrollState()
    val maxChargeTemp = summary.chargePeakTemp
    val baseline = summary.resistanceBaseline
    val latestReliable = remember(data) { data.trend.lastOrNull { (it.resistance ?: 0) > 0 } }
    val resistanceChange = if (baseline != null && baseline > 0 && latestReliable != null) {
        (checkNotNull(latestReliable.resistance) - baseline) * 100 / baseline
    } else null
    val design = designCapacity.coerceAtLeast(1)
    val healthPct = HealthCalculator.rawPercent(summary.fcc, design)
    val health = healthStyle(healthPct)
    val peakSession = data.sessions.maxByOrNull { it.peakInW }
    val recent = data.sessions.takeLast(2).reversed()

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
            Column(modifier = Modifier.weight(1f)) {
                BsText(
                    text = "Battery Scout",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.2.sp,
                    lineHeight = 25.sp,
                )
                Spacer(Modifier.height(3.dp))
                val subtitle = "$logDir · ${summary.files} 个文件 · " +
                    "${Format.sliceTs(summary.firstTs, 5, 16)} → ${Format.sliceTs(summary.lastTs, 5, 16)}"
                BsText(
                    text = subtitle,
                    fontSize = 11.5.sp,
                    color = BatteryScoutColors.Muted,
                    lineHeight = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(10.dp))
            RefreshButton(
                refreshing = refreshing,
                onClick = onRefresh,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
        }

        if (summary.fcc > 0) {
            HeroCard(healthPct, health.color, health.verdict.label, summary.fcc, designCapacity, summary.fullEvents)
        } else {
            BsCard {
                CardHead(title = "电池健康度", trailing = "数据不足")
                BsText(text = "暂无 100% 满电记录，暂不估算健康度。", fontSize = 12.sp, color = BatteryScoutColors.Muted)
            }
        }
        Spacer(Modifier.height(12.dp))

        // 最新状态
        BsCard {
            CardHead(
                title = "最新状态",
                trailing = "${Format.sliceTs(summary.latest.ts, 5, 16)} 快照",
            )
            LatestStatusBody(summary.latest)
        }
        Spacer(Modifier.height(12.dp))

        // 关键指标
        SectionHead(title = "关键指标", trailing = "阈值判定 · 通用经验值")
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                KpiCard(
                    label = "满电容量 FCC",
                    value = if (summary.fcc > 0) summary.fcc.toString() else "—",
                    unit = "mAh",
                    badge = if (summary.fcc == 0) null else ThresholdRules.judge(ThresholdRules.Kind.HEALTH, healthPct),
                    sub = if (summary.fullEvents > 0) "${summary.fullEvents} 次满电峰值的中位数" else "等待 100% 满电记录",
                    modifier = Modifier.weight(1f),
                )
                KpiCard(
                    label = "循环次数",
                    value = summary.cycleEnd.toString(),
                    unit = "次",
                    badge = ThresholdRules.judge(ThresholdRules.Kind.CYCLE, summary.cycleEnd),
                    sub = run {
                        val delta = summary.cycleEnd - summary.cycleStart
                        "${data.days.size} 天 ${if (delta > 0) "+" else ""}$delta 次"
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                KpiCard(
                    label = "估算内阻",
                    value = if (summary.resistSamples > 0) summary.internalResist.toString() else "—",
                    unit = "mΩ",
                    badge = ThresholdRules.resistanceEstimate(summary.internalResist, summary.reliableResistSamples),
                    sub = "可靠样本 ${summary.reliableResistSamples} / ${summary.resistSamples}",
                    modifier = Modifier.weight(1f),
                )
                KpiCard(
                    label = "稳定充电效率",
                    value = summary.stableEff?.let { Format.jsFixed(it, 1) } ?: "—",
                    unit = "%",
                    badge = ThresholdRules.stableEfficiency(summary.stableEff, summary.stableSamples),
                    sub = if (summary.effSamples > 0) "全程中位数 ${summary.effMedian}%" else "无有效配对样本",
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                KpiCard(
                    label = "峰值充电功率",
                    value = peakSession?.peakInW?.takeIf { it > 0 }?.let { Format.jsNumber(it) } ?: "—",
                    badge = ThresholdRules.judge(ThresholdRules.Kind.CHARGE_POWER, peakSession?.peakInW),
                    unit = "W",
                    sub = peakSession?.let { "${it.start} · ${it.type}" },
                    modifier = Modifier.weight(1f),
                )
                KpiCard(
                    label = "充电峰温",
                    value = maxChargeTemp?.toString() ?: "—",
                    unit = "℃",
                    badge = maxChargeTemp?.let { ThresholdRules.judge(ThresholdRules.Kind.CHARGE_TEMP, it) },
                    sub = "≥${ThresholdRules.HOT_C}℃ 累计 ${summary.chargeHotMinutes.firstOrNull() ?: 0} 分钟",
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        if (resistanceChange != null && latestReliable != null) {
            BsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BsText("内阻较基线 ${if (resistanceChange > 0) "+" else ""}${Format.jsFixed(resistanceChange, 1)}%",
                        Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    ThresholdBadge(ThresholdRules.judge(ThresholdRules.Kind.RESISTANCE_CHANGE, resistanceChange))
                }
                BsText("${latestReliable.d} · ${latestReliable.resistance} mΩ，历史基线 $baseline mΩ",
                    Modifier.padding(top = 5.dp), color = BatteryScoutColors.Muted, fontSize = 11.sp)
            }
            Spacer(Modifier.height(12.dp))
        }

        // 最近充电
        SectionHead(
            title = "最近充电",
            trailing = "全部 ${data.sessions.size} 次 →",
            onTrailingClick = onOpenChargeAll,
        )
        BsCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp)) {
            if (recent.isEmpty()) {
                BsText(
                    text = "暂无充电会话",
                    fontSize = 11.5.sp,
                    color = BatteryScoutColors.Muted,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                recent.forEachIndexed { index, session ->
                    SessionRow(
                        session = session,
                        onClick = { onOpenSession(session.id) },
                    )
                    if (index < recent.lastIndex) {
                        HorizontalDivider(thickness = 1.dp, color = BatteryScoutColors.Line)
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroCard(
    healthPct: Double,
    healthColor: Color,
    healthLabel: String,
    fcc: Int,
    designCapacity: Int,
    events: Int,
) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(BatteryScoutColors.Card)
            .drawBehind {
                drawRect(
                    brush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0f to healthColor.copy(alpha = 0.11f),
                            0.55f to Color.Transparent,
                        ),
                        start = androidx.compose.ui.geometry.Offset.Zero,
                        end = androidx.compose.ui.geometry.Offset(size.width * 0.9f, size.height * 0.9f),
                    ),
                )
            }
            .border(1.dp, healthColor.copy(alpha = 0.2f), shape)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HealthRing(pct = healthPct, color = healthColor)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BsText(
                    text = "电池健康度",
                    fontSize = 11.sp,
                    color = BatteryScoutColors.Muted,
                    lineHeight = 14.sp,
                    maxLines = 1,
                )
                Spacer(Modifier.width(6.dp))
                BsChip(
                    text = healthLabel,
                    color = healthColor,
                    backgroundAlpha = 0.14f,
                )
            }
            Spacer(Modifier.height(3.dp))
            Row {
                BsText(
                    text = fcc.toString(),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.2).sp,
                    lineHeight = 27.sp,
                    modifier = Modifier.alignByBaseline().testTag("hero_fcc"),
                )
                Spacer(Modifier.width(2.dp))
                BsText(
                    text = "mAh 满电容量",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = BatteryScoutColors.Muted,
                    lineHeight = 13.sp,
                    modifier = Modifier.alignByBaseline(),
                )
            }
            Spacer(Modifier.height(1.dp))
            BsText(
                text = if (healthPct > ThresholdRules.CHECK_DESIGN) "请核对设计容量" else
                    "${ThresholdRules.healthConfidence(events).label} · $events 次有效满电",
                fontSize = 10.sp,
                color = BatteryScoutColors.Muted2,
                lineHeight = 13.sp,
                maxLines = 1,
            )
            Spacer(Modifier.height(1.dp))
            BsText(
                text = "设计容量 $designCapacity mAh · 在设置中修改",
                fontSize = 10.sp,
                color = BatteryScoutColors.Muted2,
                lineHeight = 13.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun LatestStatusBody(last: LatestSnapshot) {
    Row(
        modifier = Modifier.padding(bottom = 10.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Row {
            BsText(
                text = last.soc.toString(),
                fontSize = 32.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-1).sp,
                lineHeight = 34.sp,
                modifier = Modifier.alignByBaseline(),
            )
            BsText(
                text = "%",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = BatteryScoutColors.Muted,
                lineHeight = 17.sp,
                modifier = Modifier.alignByBaseline(),
            )
        }
        Spacer(Modifier.width(8.dp))
        BsChip(
            text = statusCN(last.status),
            color = BatteryScoutColors.Green,
            backgroundAlpha = 0.14f,
            modifier = Modifier.padding(bottom = 3.dp),
        )
        Spacer(Modifier.width(8.dp))
        ThresholdRules.judge(ThresholdRules.Kind.SOC, last.soc)?.let { soc ->
            BsChip(text = soc.label, color = soc.color(), modifier = Modifier.padding(bottom = 3.dp))
        }
        if (last.type.isNotBlank() && last.type != "NONE") {
            Spacer(Modifier.width(8.dp))
            BsChip(text = last.type, color = BatteryScoutColors.Blue, modifier = Modifier.padding(bottom = 3.dp))
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        SgCell(
            label = "电压",
            value = "${Format.jsFixed(last.v, 2)} V",
            modifier = Modifier.weight(1f),
        )
        SgCell(
            label = "电流",
            value = "${if (last.i > 0) "+" else ""}${Format.jsFixed(last.i, 2)} A",
            modifier = Modifier.weight(1f),
        )
        SgCell(
            label = "温度",
            value = "${last.tbat} ℃",
            modifier = Modifier.weight(1f),
        )
    }
    Spacer(Modifier.height(7.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        SgCell(
            label = "剩余容量",
            value = "${last.cap} mAh",
            modifier = Modifier.weight(1f),
        )
        SgCell(
            label = "循环次数",
            value = last.cycle.toString(),
            modifier = Modifier.weight(1f),
        )
        SgCell(
            label = "预计充满",
            value = last.ttfMin?.let { "$it 分钟" } ?: "—",
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SgCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.035f))
            .padding(horizontal = 8.dp, vertical = 7.dp),
    ) {
        BsText(
            text = label,
            fontSize = 9.5.sp,
            color = BatteryScoutColors.Muted2,
            lineHeight = 12.sp,
            maxLines = 1,
            softWrap = false,
        )
        Spacer(Modifier.height(1.dp))
        BsText(
            text = value,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 16.sp,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun RefreshButton(
    refreshing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rotation = remember { Animatable(0f) }
    LaunchedEffect(refreshing) {
        if (!refreshing) return@LaunchedEffect
        while (true) {
            rotation.snapTo(0f)
            rotation.animateTo(360f, tween(550, easing = LinearEasing))
        }
    }
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .height(36.dp)
            .alpha(if (refreshing) 0.65f else 1f)
            .clip(shape)
            .background(BatteryScoutColors.Blue.copy(alpha = 0.1f))
            .border(1.dp, BatteryScoutColors.Blue.copy(alpha = 0.35f), shape)
            .clickable(enabled = !refreshing, onClick = onClick)
            .testTag("refresh_button")
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Default.Refresh,
            contentDescription = "重新加载日志",
            tint = BatteryScoutColors.RefreshInk,
            modifier = Modifier
                .size(14.dp)
                .graphicsLayer { rotationZ = if (refreshing) rotation.value else 0f },
        )
        Spacer(Modifier.width(5.dp))
        BsText(
            text = if (refreshing) "刷新中" else "刷新",
            fontSize = 12.sp,
            color = BatteryScoutColors.RefreshInk,
            lineHeight = 15.sp,
        )
    }
}

private fun statusCN(status: String): String = when (status) {
    "Charging" -> "充电中"
    "Discharging" -> "放电中"
    "Full" -> "已充满"
    else -> status
}
