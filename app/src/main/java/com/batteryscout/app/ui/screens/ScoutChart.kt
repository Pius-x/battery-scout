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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.geometry.Size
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

internal data class Dot(val time: Long, val value: Double, val mode: Mode, val partial: Boolean = false, val next:Long?=null)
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
    val underline=labels.first()=="统计分析"
    Row(Modifier.fillMaxWidth().background(if (underline) Color.Transparent else Ink.Card2.copy(alpha=.5f),RoundedCornerShape(12.dp)).padding(3.dp),
        horizontalArrangement=Arrangement.spacedBy(3.dp)) {
        labels.forEachIndexed { position,label ->
            val active=position==index
            val tint=if(active) Ink.Blue else Ink.Muted
            Column(Modifier.weight(1f).background(if(active && !underline) Color(0xff273b56) else Color.Transparent,RoundedCornerShape(9.dp))
                .clickable { select(position) },horizontalAlignment=Alignment.CenterHorizontally) {
                Text(label,Modifier.padding(vertical=7.dp),color=tint,fontSize=13.sp,lineHeight=17.sp,fontWeight=if(active) FontWeight.Bold else FontWeight.Normal)
                if(underline) HorizontalDivider(thickness=2.dp,color=if(active) tint else Ink.Line)
            }
        }
    }
}

@Composable
internal fun ScoutChart(
    dots: List<Dot>, start: Long, end: Long, labels: List<String>, index: Int, unit: String,
    change: (Int) -> Unit, daily: Boolean = false, initial: Long? = null, events: Map<Long,String> = emptyMap(),
    marker:Long?=null, capacity:Int=0, fcc:Int=0, assessment:@Composable ()->Unit={},
    selection: @Composable (Long) -> Unit = {},
) {
    var showEvents by rememberSaveable(initial) { mutableStateOf(initial!=null) }
    var reference by rememberSaveable { mutableStateOf(true) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var chosen by rememberSaveable(start, end, initial) { mutableStateOf(initial) }
    val span = max(1L, end - start).toDouble()
    var width by rememberSaveable(start, end) { mutableDoubleStateOf(span) }
    var left by rememberSaveable(start, end) { mutableDoubleStateOf(start.toDouble()) }
    val gap = if (daily) 86400L else 300L
    LaunchedEffect(initial,start,end) {
        if(initial!=null && !daily && initial in start..end) {
            width=min(span,2700.0)
            left=(initial-900.0).coerceIn(start.toDouble(),start+span-width)
        }
    }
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
            abs(it.time - time) <= 1 || previous != null && next != null && previous.next==next.time && next.time - previous.time <= gap
        }?.time ?: time
    }
    val body: @Composable ColumnScope.() -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$metric · $unit", Modifier.weight(1f), color = Ink.Text, fontWeight = FontWeight.Bold)
            fun zoom(factor:Double) {
                val next=(width*factor).coerceIn(min(span,if(daily) 86400.0 else 60.0),span)
                left=(left+(width-next)/2).coerceIn(start.toDouble(),max(start.toDouble(),start+span-next))
                width=next
            }
            listOf("−","＋","复位",if(expanded) "退出" else "全屏").forEachIndexed { action, text ->
                Text(text,Modifier.clickable { when(action) {
                    0 -> zoom(1.6)
                    1 -> zoom(.6)
                    2 -> reset()
                    else -> expanded=!expanded
                } }.padding(9.dp),color=Ink.Blue,fontSize=14.sp,lineHeight=18.sp)
            }
        }
        Choices(labels, index, change)
        if (width < span) Hint("视图 " + LogTime.formatFull(left.toLong()).drop(5) + " — " + LogTime.formatFull((left + width).toLong()).drop(5))
        val picked = chosen
        Column(Modifier.fillMaxWidth().background(Ink.Card2,RoundedCornerShape(10.dp)).padding(8.dp).heightIn(min=36.dp),
            verticalArrangement=Arrangement.Center) {
        if (picked == null) Hint(if (daily) "空心点为部分覆盖 · 点按查数，双指缩放" else "点按查数 · 双指缩放 · 双击复位\n长按拖动查看读数，选点可进入记录")
        else if(!daily) selection(picked)
        else {
            Hint((if (daily) LogTime.formatDay(picked) else LogTime.formatFull(picked)) + " · " +
                (value?.let { it.value.show(unit) } ?: "无数据"))
            Box(Modifier.height(20.dp)) { if (value != null) selection(picked) else Hint("覆盖未知") }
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
        }
        if (dots.isEmpty()) Hint("当前范围无有效数据")
        else {
            Canvas((if (expanded) Modifier.weight(1f) else Modifier.height(199.dp)).fillMaxWidth()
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
                val bars=daily && metric in listOf("充电次数","消耗能量","≥40℃","≥45℃")
                val signed=!daily && index in listOf(1,3)
                val minimum=visible.minOfOrNull {it.value} ?: 0.0
                val references = if(!reference && !daily) emptyList() else when (metric) {
                    "电量" -> listOf(5.0, 20.0)
                    "温度" -> listOf(40.0, 45.0)
                    "功率" -> listOf(-4.0,-7.0).filter { minimum<=it }
                    "容量" -> listOf(capacity.toDouble(),fcc.toDouble()).filter {it>0}.distinct()
                    "健康度" -> listOf(80.0)
                    "稳定效率" -> listOf(85.0)
                    else -> emptyList()
                }
                val scale = visible.map { it.value } + references + when {
                    signed || bars || metric=="容量" -> listOf(0.0)
                    metric=="温度" -> listOf(18.0,47.0)
                    else -> emptyList()
                }
                val low = if (metric == "电量") 0.0 else scale.minOrNull() ?: 0.0
                val high = if (metric == "电量") 100.0 else max(low + .01, scale.maxOrNull() ?: 1.0)
                val bottom = size.height - (if(daily) 24.dp else 46.dp).toPx()
                fun vertical(number: Double) = 9.dp.toPx() + ((high-number)/(high-low)).toFloat() * (bottom-12.dp.toPx())
                fun horizontal(time: Long) = ((time-left)/width).toFloat()*size.width
                val paint = android.graphics.Paint(1).apply { color = 0xffa4b3ca.toInt(); textSize = 10.sp.toPx() }
                fun band(from:Double,to:Double,tint:Color) {
                    val floor=max(low,from)
                    val ceiling=min(high,to)
                    if(ceiling>floor) drawRect(tint.copy(alpha=.13f),Offset(0f,vertical(ceiling)),Size(size.width,vertical(floor)-vertical(ceiling)))
                }
                if(reference && !daily) when(index) {
                    0 -> { band(0.0,5.0,Ink.Red);band(5.0,20.0,Ink.Yellow) }
                    3 -> { band(low,-7.0,Ink.Red);band(-7.0,-4.0,Ink.Orange) }
                    4 -> {
                        band(low,20.0,Ink.Blue);band(35.0,40.0,Ink.Yellow)
                        band(40.0,45.0,Ink.Orange);band(45.0,high,Ink.Red)
                    }
                }
                for(step in 0..4) {
                    val number=low+(high-low)*step/4
                    val level=vertical(number)
                    drawLine(Ink.Line,Offset(0f,level),Offset(size.width,level))
                    if(references.none { abs(vertical(it)-level)<12.dp.toPx() })
                        drawContext.canvas.nativeCanvas.drawText(number.show("",if(high-low<3) 2 else if(high-low<10) 1 else 0),0f,level,paint)
                }
                for (ref in references) {
                    val level = vertical(ref)
                    drawLine(Ink.Orange.copy(alpha=.5f), Offset(0f,level), Offset(size.width,level))
                    val prefix=when(metric) {
                        "容量" -> if(ref==capacity.toDouble()) "设计 " else "估算 "
                        "功率" -> if(ref == -7.0) "极高负载 " else "重载 "
                        else -> ""
                    }
                    val label=prefix+ref.toInt()+unit
                    drawContext.canvas.nativeCanvas.drawText(label,size.width-paint.measureText(label),level,paint)
                }
                val tick = listOf(15L,60L,300L,900L,3600L,10800L,21600L,43200L,86400L,172800L,604800L,2592000L)
                    .firstOrNull { it >= width / 4 && (!daily || it >= gap) } ?: max(86400L, (width/4).toLong())
                var time = ceil((left+28800)/tick).toLong()*tick-28800
                while (time <= left+width) {
                    val label = LogTime.formatFull(time).let { if (tick >= 86400) it.substring(5,10) else it.substring(11,if (width<600) 19 else 16) }
                    drawContext.canvas.nativeCanvas.drawText(label, horizontal(time).coerceAtMost(size.width-paint.measureText(label)),size.height-3f,paint)
                    time += tick
                }
                val tint=when {
                    daily -> Ink.Blue
                    index==0 -> Color(0xff55dcc2)
                    index==4 -> Color(0xffffbd73)
                    index==5 -> Ink.Purple
                    else -> Ink.Blue
                }
                if(!daily) {
                    val height=9.dp.toPx()
                    drawRect(Ink.Card2,Offset(0f,bottom+height),Size(size.width,height))
                    for(point in dots) {
                        val next=point.next ?: continue
                        if(next-point.time !in 1..300 || next<=left || point.time>left+width) continue
                        val begin=max(0f,horizontal(point.time))
                        val finish=min(size.width,horizontal(next))
                        drawRect(point.mode.tint,Offset(begin,bottom+height),Size(finish-begin,height))
                    }
                }
                val zero=vertical(0.0)
                val dense=visible.size>size.width/density*1.5f
                var begin=0
                while(begin<visible.size) {
                    var finish=begin+1
                    while(finish<visible.size) {
                        val prev=visible[finish-1]
                        val current=visible[finish]
                        if(if(daily) current.time-prev.time!=86400L || current.time==marker else current.time!=prev.next || current.time-prev.time>300) break
                        finish++
                    }
                    val segment=visible.subList(begin,finish)
                    begin=finish
                    if(bars) {
                        val barWidth=min(26.dp.toPx(),(size.width*86400.0/width*.65).toFloat())
                        for(point in segment) {
                            val top=vertical(point.value)
                            drawRect(if(point.partial) tint.copy(alpha=.45f) else tint,Offset(horizontal(point.time)-barWidth/2,top),Size(barWidth,max(1f,bottom-top)))
                        }
                        continue
                    }
                    val trace=if(!daily && (index==1 || dense && signed)) {
                        val bucket=if(index==1) 3.dp.toPx() else 1.dp.toPx()
                        segment.groupBy { (horizontal(it.time)/bucket).toInt() }.values.map { group ->
                            val first=group.first()
                            var sum=0.0
                            var duration=0.0
                            for(point in group) {
                                val next=point.next ?: continue
                                if(next-point.time !in 1..300) continue
                                val seconds=min(next.toDouble(),left+width)-point.time
                                sum+=point.value*seconds
                                duration+=seconds
                            }
                            val average=if(duration>0) sum/duration else first.value
                            val center=horizontal(first.time)
                            for(extreme in listOf(group.minOf { it.value },group.maxOf { it.value }).distinct()) {
                                val color=if(extreme>=0) Ink.Green else Ink.Blue
                                drawLine(color.copy(alpha=if(index==1) .65f else .32f),Offset(center,zero),Offset(center,vertical(extreme)),.8.dp.toPx())
                            }
                            if(index==1) drawLine(if(average>0) Ink.Green else Ink.Blue,Offset(center,zero),Offset(center,vertical(average)),2.dp.toPx())
                            first.copy(value=average)
                        }
                    } else segment
                    if(!daily && index==1) continue
                    val path=Path()
                    trace.forEachIndexed { position,point ->
                        if(position==0) path.moveTo(horizontal(point.time),vertical(point.value))
                        else path.lineTo(horizontal(point.time),vertical(point.value))
                    }
                    val style=Stroke(width=1.2.dp.toPx(),join=androidx.compose.ui.graphics.StrokeJoin.Round)
                    fun area(base:Float,edge:Float,color:Color) {
                        if(base==edge)return
                        val top=min(base,edge)
                        val floor=max(base,edge)
                        val fill=Path().apply {
                            addPath(path)
                            lineTo(horizontal(trace.last().time),base)
                            lineTo(horizontal(trace.first().time),base)
                            close()
                        }
                        val faded=color.copy(alpha=.04f)
                        val strong=color.copy(alpha=.58f)
                        clipRect(top=top,bottom=floor) {
                            drawPath(fill,Brush.verticalGradient(if(edge<base) listOf(strong,faded) else listOf(faded,strong),top,floor))
                            drawPath(path,color,style=style)
                        }
                    }
                    when {
                        signed -> {area(zero,vertical(high),Ink.Green);area(zero,vertical(low),Ink.Blue)}
                        !daily && index in listOf(0,5) -> area(bottom,vertical(high),tint)
                        else -> drawPath(path,tint,style=style)
                    }
                    if(daily || segment.size==1 || visible.size<size.width/12.dp.toPx()) for(point in segment) {
                        val position=Offset(horizontal(point.time),vertical(point.value))
                        drawCircle(if(signed && point.value>0) Ink.Green else tint,if(daily) 3.5.dp.toPx() else 1.6.dp.toPx(),position)
                        if(point.partial)drawCircle(Ink.Card,2.dp.toPx(),position)
                    }
                }
                if(signed) drawLine(Ink.Muted,Offset(0f,zero),Offset(size.width,zero))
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
                if (daily && marker != null && marker >= left && marker <= left+width) {
                    val position = horizontal(marker)
                    drawLine(Ink.Orange, Offset(position,0f), Offset(position,bottom), 1.5.dp.toPx())
                    drawContext.canvas.nativeCanvas.drawText("换电",position.coerceAtMost(size.width-paint.measureText("换电")),12.dp.toPx(),paint)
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
            if(!daily) Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                Text(if(reference) "✓ 参考" else "参考",Modifier.clickable {reference=!reference}.padding(vertical=4.dp),color=Ink.Blue,fontSize=12.sp)
                Text(if(showEvents) "✓ 事件" else "事件",Modifier.clickable { showEvents=!showEvents }.padding(vertical=4.dp),color=Ink.Blue,fontSize=12.sp,lineHeight=15.sp)
                listOf(Mode.IN,Mode.OUT,Mode.FULL).forEach { Text("● "+it.title,color=it.tint,fontSize=12.sp) }
            }
            if(!daily && !expanded) assessment()
            val precision=if(unit.trim() in listOf("mAh","次") || !daily && index==0) 0 else if(unit=="℃") 1 else 2
            if(!expanded) Metrics(Cell("最高",dots.maxOf { it.value }.show("",precision),unit),
                Cell("最低",dots.minOf { it.value }.show("",precision),unit),Cell("最新",dots.last().value.show("",precision),unit))
        }
    }
    if (expanded) Dialog({ expanded = false }, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Ink.Background).systemBarsPadding().padding(10.dp), content = body)
    } else Panel(gradient=listOf(Color(0xff182231),Color(0xff131b26)),content = body)
}
