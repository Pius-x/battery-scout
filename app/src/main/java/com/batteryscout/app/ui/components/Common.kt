package com.batteryscout.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.batteryscout.app.data.ThresholdVerdict
import com.batteryscout.app.data.model.ChargeSession
import com.batteryscout.app.ui.theme.BatteryScoutColors
import com.batteryscout.app.ui.theme.color

/** 通用卡片：`--card` 背景 + 1dp `--line` 边框 + 18dp 圆角 + 14dp 内边距。 */
@Composable
fun BsCard(
    modifier: Modifier = Modifier,
    background: Color = BatteryScoutColors.Card,
    borderColor: Color = BatteryScoutColors.Line,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .border(1.dp, borderColor, shape)
            .padding(contentPadding),
        content = content,
    )
}

/** 卡片头部：左侧标题 + 右侧小字（基线对齐）。 */
@Composable
fun CardHead(
    title: String,
    trailing: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        BsText(
            text = title,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 18.sp,
            modifier = Modifier.alignByBaseline(),
        )
        if (trailing.isNotEmpty()) {
            BsText(
                text = trailing,
                fontSize = 10.5.sp,
                color = BatteryScoutColors.Muted2,
                lineHeight = 14.sp,
                modifier = Modifier.alignByBaseline(),
            )
        }
    }
}

/**
 * 分区标题：左侧标题 + 右侧说明或可点击操作（如「全部 22 次 →」）。
 */
@Composable
fun SectionHead(
    title: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    onTrailingClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 2.dp, end = 2.dp, top = 4.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BsText(
            text = title,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = BatteryScoutColors.Muted,
            lineHeight = 15.sp,
        )
        if (trailing != null) {
            if (onTrailingClick != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onTrailingClick)
                        .padding(horizontal = 2.dp, vertical = 1.dp),
                ) {
                    BsText(
                        text = trailing,
                        fontSize = 11.sp,
                        color = BatteryScoutColors.Blue,
                        lineHeight = 14.sp,
                    )
                }
            } else {
                BsText(
                    text = trailing,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BatteryScoutColors.Muted,
                    lineHeight = 15.sp,
                )
            }
        }
    }
}

/** 彩色小标签（`.chip`）。 */
@Composable
fun BsChip(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    backgroundAlpha: Float = 0.16f,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = backgroundAlpha))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        BsText(
            text = text,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = color,
            lineHeight = 12.sp,
        )
    }
}

/** 阈值徽章（`.tbadge`）：阈值判定结果 → 颜色与文案。 */
@Composable
fun ThresholdBadge(
    verdict: ThresholdVerdict?,
    modifier: Modifier = Modifier,
) {
    if (verdict == null) return
    val color = verdict.color()
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(5.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    ) {
        BsText(
            text = verdict.label,
            fontSize = 8.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = color,
            lineHeight = 11.sp,
        )
    }
}

/** 指标卡（`.kpi` / `.kpi.mini`）：标签 + 可选阈值徽章 + 大数值 + 单位 + 副标题。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KpiCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    valueColor: Color = BatteryScoutColors.Text,
    badge: ThresholdVerdict? = null,
    sub: String? = null,
    mini: Boolean = false,
) {
    val shape = RoundedCornerShape(15.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(BatteryScoutColors.Card)
            .border(1.dp, BatteryScoutColors.Line, shape)
            .padding(horizontal = if (mini) 10.dp else 12.dp, vertical = if (mini) 9.dp else 11.dp),
    ) {
        FlowRow(
            modifier = Modifier.padding(bottom = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            BsText(
                text = label,
                fontSize = 10.5.sp,
                color = BatteryScoutColors.Muted,
                lineHeight = 14.sp,
            )
            ThresholdBadge(badge)
        }
        Row {
            BsText(
                text = value,
                fontSize = if (mini) 17.sp else 20.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.3).sp,
                lineHeight = if (mini) 21.sp else 24.sp,
                color = valueColor,
                modifier = Modifier.alignByBaseline(),
            )
            if (!unit.isNullOrEmpty()) {
                Spacer(Modifier.width(2.dp))
                BsText(
                    text = unit,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = BatteryScoutColors.Muted,
                    lineHeight = 13.sp,
                    modifier = Modifier.alignByBaseline(),
                )
            }
        }
        if (!sub.isNullOrEmpty()) {
            BsText(
                text = sub,
                fontSize = 9.5.sp,
                color = BatteryScoutColors.Muted2,
                lineHeight = 12.sp,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}

/** 充电会话行（`.srow`）：概览「最近充电」与充电页会话列表共用。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SessionRow(
    session: ChargeSession,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val typeColor = when (session.type) {
        "PPS" -> BatteryScoutColors.Purple
        "PD" -> BatteryScoutColors.Blue
        else -> BatteryScoutColors.Green
    }
    val delta = session.endCap - session.startCap
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .testTag("session_row_${session.id}")
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                BsText(
                    text = session.start,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 17.sp,
                )
                BsChip(text = session.type, color = typeColor)
                if (!session.closed) {
                    BsChip(text = "未结束", color = BatteryScoutColors.Orange)
                }
            }
            Spacer(Modifier.height(3.dp))
            BsText(
                text = "${session.durMin} 分钟 · 峰值 ${Format.jsFixed(session.maxI, 1)}A / " +
                    "${Format.jsNumber(session.peakInW)}W · ${session.chargePeakTemp?.let { "${it}℃" } ?: "—"}",
                fontSize = 10.sp,
                color = BatteryScoutColors.Muted,
                lineHeight = 13.sp,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BsText(
                    text = "${session.startSoc}%",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 16.sp,
                    maxLines = 1,
                    softWrap = false,
                )
                BsText(
                    text = "→",
                    fontSize = 12.5.sp,
                    color = BatteryScoutColors.Muted2,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
                BsText(
                    text = "${session.endSoc}%",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BatteryScoutColors.Green,
                    lineHeight = 16.sp,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Spacer(Modifier.height(3.dp))
            BsText(
                text = "${if (delta >= 0) "+" else ""}$delta mAh",
                fontSize = 10.sp,
                color = BatteryScoutColors.Muted,
                lineHeight = 13.sp,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/** 堆叠条的一段：fraction 为相对权重，渲染时按总和归一化。 */
data class StackSegment(val fraction: Float, val color: Color)

/** 堆叠条（`.stackbar`）：宽度用 animateFloatAsState 平滑过渡。 */
@Composable
fun StackBar(
    segments: List<StackSegment>,
    modifier: Modifier = Modifier,
) {
    val visible = segments.filter { it.fraction > 0f }
    val total = visible.sumOf { it.fraction.toDouble() }.toFloat().takeIf { it > 0f } ?: 1f
    val animated = visible.map { seg ->
        animateFloatAsState(
            targetValue = seg.fraction / total,
            animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
            label = "stackSegment",
        )
    }
    Canvas(modifier = modifier) {
        if (visible.isEmpty()) return@Canvas
        val gap = 2.dp.toPx()
        val n = visible.size
        val avail = (size.width - gap * (n - 1)).coerceAtLeast(0f)
        var x = 0f
        visible.forEachIndexed { index, seg ->
            val w = avail * animated[index].value
            if (w > 0f) {
                drawRoundRect(
                    color = seg.color,
                    topLeft = Offset(x, 0f),
                    size = Size(w, size.height),
                    cornerRadius = CornerRadius(3.dp.toPx()),
                )
            }
            x += w + gap
        }
    }
}

/** 图例行（`.lg`）：色块 + 名称 + 右对齐数值。 */
@Composable
fun LegendRow(
    dotColor: Color,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(dotColor),
        )
        Spacer(Modifier.width(7.dp))
        BsText(
            text = label,
            fontSize = 11.5.sp,
            color = BatteryScoutColors.Muted,
            lineHeight = 15.sp,
            modifier = Modifier.weight(1f).padding(end = 6.dp),
        )
        BsText(
            text = value,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = BatteryScoutColors.Text,
            lineHeight = 15.sp,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** 分段切换条（`.seg`）：选中底色 #263147，颜色平滑过渡。 */
@Composable
fun <T> SegmentedControl(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    testTagPrefix: String? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.045f))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEach { (value, label) ->
            val active = value == selected
            val bg by animateColorAsState(
                targetValue = if (active) BatteryScoutColors.SegmentActive else Color.Transparent,
                animationSpec = tween(90),
                label = "segBg",
            )
            val fg by animateColorAsState(
                targetValue = if (active) Color.White else BatteryScoutColors.Muted,
                animationSpec = tween(90),
                label = "segFg",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(bg)
                    .then(
                        if (testTagPrefix != null) {
                            Modifier.testTag("${testTagPrefix}_$value")
                        } else {
                            Modifier
                        },
                    )
                    .clickable { onSelect(value) }
                    .padding(vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                BsText(
                    text = label,
                    fontSize = 11.5.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = fg,
                    lineHeight = 15.sp,
                )
            }
        }
    }
}

/** 圆形返回按钮（`.backbtn`）。 */
@Composable
fun BackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = CircleShape
    Box(
        modifier = modifier
            .size(34.dp)
            .clip(shape)
            .background(BatteryScoutColors.Card)
            .border(1.dp, BatteryScoutColors.Line, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Default.ChevronLeft,
            contentDescription = "返回",
            tint = BatteryScoutColors.Text,
            modifier = Modifier.size(18.dp),
        )
    }
}
