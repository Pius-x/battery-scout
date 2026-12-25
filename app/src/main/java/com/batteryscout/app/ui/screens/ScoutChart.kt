package com.batteryscout.app.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.batteryscout.app.data.*
import com.batteryscout.app.data.model.*
import com.batteryscout.app.ui.theme.BatteryScoutColors as Ink
import java.time.LocalDate
import kotlin.math.*
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

internal data class Dot(val time: Long, val value: Double, val mode: Mode, val partial: Boolean = false)
internal val Mode.tint get() = when (this) {
    Mode.IN -> Ink.Green
    Mode.OUT, Mode.ALL -> Ink.Blue
    Mode.FULL -> Ink.Purple
    else -> Ink.Muted
}

internal fun Number?.show(unit: String = "", decimals: Int = 2): String =
    if (this == null || !toDouble().isFinite()) "—" else "%.${decimals}f".format(java.util.Locale.ROOT, toDouble()) + unit

@Composable
internal fun Choices(labels: List<String>, index: Int, select: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        labels.forEachIndexed { position, label ->
            val active = position == index
            Text(label, Modifier.background(if (active) Color(0xff273b56) else Ink.Card2, RoundedCornerShape(11.dp))
                .clickable { select(position) }.padding(10.dp, 11.dp), color = if (active) Ink.Blue else Ink.Muted, fontSize = 13.sp)
        }
    }
}

@Composable
internal fun ScoutChart(
    dots: List<Dot>, start: Long, end: Long, labels: List<String>, index: Int, unit: String,
    change: (Int) -> Unit, daily: Boolean = false, initial: Long? = null, events: Map<Long,String> = emptyMap(),
    selection: @Composable (Long) -> Unit = {},
) {
    var showEvents by rememberSaveable { mutableStateOf(true) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var chosen by rememberSaveable(start, end, initial) { mutableStateOf(initial) }
    val span = max(1L, end - start).toDouble()
    var width by rememberSaveable(start, end) { mutableDoubleStateOf(span) }
    var left by rememberSaveable(start, end) { mutableDoubleStateOf(start.toDouble()) }
    val gap = if (daily) 86400L else 300L
    val value = dots.find { it.time == chosen }
    val metric = labels[index]
    fun reset() {
        chosen = null
        left = start.toDouble()
        width = span
    }
    fun pick(ratio: Float) {
        val time = (left + width * ratio.coerceIn(0f, 1f)).roundToLong()
        if (daily) {
            chosen = start + ((time - start) / 86400.0).roundToLong() * 86400
            return
        }
        val found = dots.binarySearchBy(time) { it.time }
        val after = if (found >= 0) found else -found - 1
        val previous = dots.getOrNull(after - 1)
        val next = dots.getOrNull(after)
        val closest = listOfNotNull(previous, next).minByOrNull { abs(it.time - time) }
        chosen = closest?.takeIf {
            abs(it.time - time) <= 1 || previous != null && next != null && next.time - previous.time <= gap
        }?.time ?: time
    }
    val body: @Composable ColumnScope.() -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$metric · $unit", Modifier.weight(1f), color = Ink.Text, fontWeight = FontWeight.Bold)
            if (!daily) TextButton({showEvents=!showEvents}) { Text(if(showEvents) "✓事件" else "事件") }
            TextButton(onClick = { reset() }) { Text("复位") }
            TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "退出" else "全屏") }
        }
        Choices(labels, index, change)
        if (width < span) Hint("视图 " + LogTime.formatFull(left.toLong()).drop(5) + " — " + LogTime.formatFull((left + width).toLong()).drop(5))
        val picked = chosen
        if (picked == null) Hint(if (daily) "空心点为部分覆盖 · 点按查数，双指缩放" else "绿 充电　蓝 放电　紫 满电保持 · 长按查数")
        else {
            Hint((if (daily) LogTime.formatDay(picked) else LogTime.formatFull(picked)) + " · " +
                (value?.let { it.value.show(unit) } ?: "无数据"))
            if (value != null) selection(picked)
            if (daily) Row {
                listOf(-1 to "前一天", 1 to "后一天").forEach { (direction, label) ->
                    TextButton(onClick = {
                        val target = (picked + direction * gap).coerceIn(start, end)
                        chosen = target
                        left = left.coerceIn(target - width, target.toDouble())
                    }) { Text(label) }
                }
            }
        }
        if (dots.isEmpty()) Hint("当前范围无有效数据")
        else {
            Canvas((if (expanded) Modifier.weight(1f) else Modifier.height(156.dp)).fillMaxWidth()
                .pointerInput(dots, start, end) {
                    detectTapGestures(onTap = { pick(it.x / size.width) }, onDoubleTap = { reset() })
                }.pointerInput(dots, start, end) {
                    detectDragGesturesAfterLongPress(onDragStart = { pick(it.x / size.width) }) { event, _ ->
                        pick(event.position.x / size.width)
                    }
                }.pointerInput(start, end) {
                    awaitEachGesture {
                        awaitFirstDown(false)
                        do {
                            val event = awaitPointerEvent()
                            if (event.changes.any { it.isConsumed }) break
                            val pan = event.calculatePan()
                            if (event.changes.count { it.pressed } > 1 || width < span && abs(pan.x) > abs(pan.y)) {
                                val anchor = event.calculateCentroid(false).x / size.width
                                val next = (width / event.calculateZoom()).coerceIn(min(span, if (daily) 86400.0 else 60.0), span)
                                if (anchor.isFinite() && next.isFinite()) {
                                    left = (left + (width - next) * anchor - pan.x / size.width * next)
                                        .coerceIn(start.toDouble(), max(start.toDouble(), start + span - next))
                                    width = next
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }) {
                val visible = dots.filter { it.time >= left && it.time <= left + width }
                val references = when (metric) {
                    "电量" -> listOf(5.0, 20.0)
                    "温度" -> listOf(40.0, 45.0)
                    "电流", "功率" -> listOf(0.0)
                    "健康度" -> listOf(80.0)
                    "稳定效率" -> listOf(85.0)
                    else -> emptyList()
                }
                val scale = visible.map { it.value } + references
                val low = if (metric == "电量") 0.0 else scale.minOrNull() ?: 0.0
                val high = if (metric == "电量") 100.0 else max(low + .01, scale.maxOrNull() ?: 1.0)
                val bottom = size.height - 24.dp.toPx()
                fun vertical(number: Double) = 9.dp.toPx() + ((high-number)/(high-low)).toFloat() * (bottom-12.dp.toPx())
                fun horizontal(time: Long) = ((time-left)/width).toFloat()*size.width
                val paint = android.graphics.Paint(1).apply { color = 0xffa4b3ca.toInt(); textSize = 10.sp.toPx() }
                for (ref in references) {
                    val level = vertical(ref)
                    drawLine(Ink.Orange.copy(alpha=.5f), Offset(0f,level), Offset(size.width,level))
                    drawContext.canvas.nativeCanvas.drawText(ref.toInt().toString(),0f,level,paint)
                }
                val tick = listOf(15L,60L,300L,900L,3600L,10800L,21600L,43200L,86400L,172800L,604800L,2592000L)
                    .firstOrNull { it >= width / 4 && (!daily || it >= gap) } ?: max(86400L, (width/4).toLong())
                var time = ceil((left+28800)/tick).toLong()*tick-28800
                while (time <= left+width) {
                    val label = LogTime.formatFull(time).let { if (tick >= 86400) it.substring(5,10) else it.substring(11,if (width<600) 19 else 16) }
                    drawContext.canvas.nativeCanvas.drawText(label, horizontal(time).coerceAtMost(size.width-paint.measureText(label)),size.height-3f,paint)
                    time += tick
                }
                var previous: Dot? = null
                var last = Offset.Zero
                for (point in visible) {
                    val position = Offset(horizontal(point.time),vertical(point.value))
                    val color = point.mode.tint
                    previous?.let { if (it.mode == point.mode && point.time-it.time <= gap) drawLine(color,last,position,1.7.dp.toPx()) }
                    drawCircle(color, if (daily) 4.dp.toPx() else 1.dp.toPx(),position)
                    if (point.partial) drawCircle(Ink.Card,2.4.dp.toPx(),position)
                    previous = point
                    last = position
                }
                if (showEvents && !daily) {
                    var lastMarker = -1000f
                    for (point in visible) {
                        val label = events[point.time] ?: continue
                        val position = horizontal(point.time)
                        if (position-lastMarker < 46.dp.toPx()) continue
                        lastMarker = position
                        val height = vertical(point.value)
                        drawCircle(Ink.Orange,3.dp.toPx(),Offset(position,height))
                        drawContext.canvas.nativeCanvas.drawText(label,position.coerceAtMost(size.width-32.dp.toPx()),
                            if (height<22.dp.toPx()) height+16.dp.toPx() else height-6.dp.toPx(),paint)
                    }
                }
                if (picked != null) {
                    val cursor = horizontal(picked)
                    drawLine(Ink.Text,Offset(cursor,0f),Offset(cursor,bottom))
                    value?.let {
                        val level = vertical(it.value)
                        drawLine(Ink.Muted,Offset(0f,level),Offset(size.width,level))
                        drawCircle(Ink.Text,4.dp.toPx(),Offset(cursor,level))
                    }
                }
            }
            Hint("最高 " + dots.maxOf { it.value }.show(unit) + "　最低 " + dots.minOf { it.value }.show(unit) + "　最新 " + dots.last().value.show(unit))
        }
    }
    if (expanded) Dialog({ expanded = false }, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Ink.Background).systemBarsPadding().padding(10.dp), content = body)
    } else Panel(content = body)
}
