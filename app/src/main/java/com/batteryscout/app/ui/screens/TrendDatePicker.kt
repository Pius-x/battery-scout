package com.batteryscout.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.batteryscout.app.data.TrendCalculator
import com.batteryscout.app.ui.components.BsCard
import com.batteryscout.app.ui.components.BsText
import com.batteryscout.app.ui.components.SegmentedControl
import com.batteryscout.app.ui.theme.BatteryScoutColors as Colors
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

@Composable
internal fun TrendDatePicker(
    earliest: LocalDate,
    latest: LocalDate,
    start: LocalDate,
    end: LocalDate,
    onDismiss: () -> Unit,
    onApply: (LocalDate, LocalDate) -> Unit,
) {
    var from by rememberSaveable { mutableStateOf<LocalDate?>(start) }
    var to by rememberSaveable { mutableStateOf<LocalDate?>(end) }
    var page by rememberSaveable { mutableStateOf(YearMonth.from(maxOf(start, earliest))) }
    val first = from
    val last = to
    val count = if (first != null && last != null) ChronoUnit.DAYS.between(first, last).toInt() + 1 else 0
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(Modifier.padding(10.dp).widthIn(max = 700.dp)) {
            val minMonth = YearMonth.from(earliest)
            val maxMonth = YearMonth.from(latest)
            val dual = maxWidth >= 620.dp && minMonth < maxMonth
            val lastPage = if (dual) maxMonth.minusMonths(1) else maxMonth
            val visible = page.coerceIn(minMonth, lastPage)
            BsCard(Modifier.verticalScroll(rememberScrollState()), background = Color(0xFF18202D)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BsText("选择日期范围", Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    PickerAction("重新选择") { from = null; to = null }
                }
                SegmentedControl(
                    options = TrendCalculator.RANGES.map { it to if (it == 365) "1 年" else "$it 天" },
                    selected = if (last == latest) count else 0,
                    testTagPrefix = "trend_range",
                    onSelect = { days ->
                        val date = latest.minusDays(days - 1L)
                        from = date
                        to = latest
                        page = YearMonth.from(maxOf(date, earliest))
                    },
                )
                Row(Modifier.padding(vertical = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    DateField("开始日期", first, Modifier.weight(1f), first == null)
                    BsText("→")
                    DateField("结束日期", last, Modifier.weight(1f), first != null && last == null)
                }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    PickerAction("‹", visible > minMonth, "上个月") { page = visible.minusMonths(1) }
                    val caption = if (dual) "${visible.caption()}  /  ${visible.plusMonths(1).caption()}" else visible.caption()
                    BsText(caption, fontWeight = FontWeight.Bold)
                    PickerAction("›", visible < lastPage, "下个月") { page = visible.plusMonths(1) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    repeat(if (dual) 2 else 1) { offset ->
                        CalendarMonth(visible.plusMonths(offset.toLong()), earliest, latest, first, last,
                            Modifier.weight(1f)) { date ->
                            if (first == null || last != null) {
                                from = date
                                to = null
                            } else {
                                from = minOf(first, date)
                                to = maxOf(first, date)
                            }
                        }
                    }
                }
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    val hint = when {
                        first == null -> "请选择开始日期"
                        last == null -> "可翻月选择结束日期"
                        else -> "共 $count 天 · 含首尾"
                    }
                    BsText(hint, Modifier.weight(1f), color = Colors.Green, fontSize = 11.sp)
                    PickerAction("取消", onClick = onDismiss)
                    PickerAction("应用范围", count > 0, primary = true) {
                        if (first != null && last != null) onApply(first, last)
                    }
                }
            }
        }
    }
}

@Composable
private fun DateField(label: String, date: LocalDate?, modifier: Modifier, pending: Boolean) {
    Column(modifier.background(Color(0xFF101722), RoundedCornerShape(10.dp)).padding(9.dp)) {
        BsText(label, color = Colors.Muted, fontSize = 11.sp)
        BsText(date?.toString() ?: "请选择", color = if (pending) Colors.Green else Colors.Text,
            fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun PickerAction(
    label: String,
    enabled: Boolean = true,
    description: String? = null,
    primary: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        Modifier.clip(RoundedCornerShape(10.dp))
            .background(if (primary && enabled) Colors.Green else Color.Transparent)
            .semantics { if (description != null) contentDescription = description }
            .clickable(enabled = enabled, onClick = onClick)
            .sizeIn(minWidth = 42.dp, minHeight = 44.dp).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        BsText(label, fontSize = if (description == null) 13.sp else 22.sp, color = when {
            !enabled -> Colors.Muted.copy(alpha = 0.45f)
            primary -> Color(0xFF082113)
            else -> Colors.Blue
        })
    }
}

private fun YearMonth.caption() = "$year 年 $monthValue 月"

@Composable
private fun CalendarMonth(
    page: YearMonth,
    earliest: LocalDate,
    latest: LocalDate,
    first: LocalDate?,
    last: LocalDate?,
    modifier: Modifier,
    onSelect: (LocalDate) -> Unit,
) {
    Column(modifier) {
        Row {
            for (day in "一二三四五六日") {
                Box(Modifier.weight(1f).height(30.dp), contentAlignment = Alignment.Center) {
                    BsText(day.toString(), color = Colors.Muted, fontSize = 11.sp)
                }
            }
        }
        val offset = page.atDay(1).dayOfWeek.value - 1
        repeat((offset + page.lengthOfMonth() + 6) / 7) { week ->
            Row(Modifier.padding(vertical = 2.dp)) {
                repeat(7) { column ->
                    val day = week * 7 + column - offset + 1
                    val cell = Modifier.weight(1f).height(40.dp)
                    if (day !in 1..page.lengthOfMonth()) {
                        Spacer(cell)
                    } else {
                        val date = page.atDay(day)
                        val enabled = date in earliest..latest
                        val edge = date == first || date == last
                        val inside = first != null && last != null && date in first..last
                        val background = when {
                            edge -> Colors.Green
                            inside -> Colors.Green.copy(alpha = 0.14f)
                            else -> Color.Transparent
                        }
                        Box(
                            cell.clip(RoundedCornerShape(if (edge) 10.dp else 0.dp))
                                .background(background)
                                .semantics { contentDescription = date.toString() }
                                .clickable(enabled = enabled) { onSelect(date) },
                            contentAlignment = Alignment.Center,
                        ) {
                            BsText(day.toString(), color = when {
                                !enabled -> Colors.Muted.copy(alpha = 0.35f)
                                edge -> Color(0xFF082113)
                                inside -> Colors.Green
                                else -> Colors.Text
                            })
                        }
                    }
                }
            }
        }
    }
}
