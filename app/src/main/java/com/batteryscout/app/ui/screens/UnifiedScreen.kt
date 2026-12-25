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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.outlined.BatteryStd
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.launch
import androidx.activity.compose.BackHandler
import com.batteryscout.app.ui.theme.color

@Composable
internal fun Panel(title: String = "", content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(Ink.Card, RoundedCornerShape(18.dp)).padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)) {
        if (title.isNotBlank()) Title(title, 16)
        content()
    }
}

@Composable
internal fun Title(text: String, size: Int = 22) {
    Text(text, fontSize = size.sp, color = Ink.Text, fontWeight = FontWeight.Bold)
}

@Composable
internal fun Hint(text: String) {
    Text(text, color = Ink.Muted, fontSize = 12.sp)
}

@Composable
internal fun Entry(label: String, value: String, color: Color = Ink.Text) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Ink.Muted, fontSize = 13.sp)
        Text(value, color = color, fontSize = 14.sp)
    }
}

internal val padding = PaddingValues(horizontal=14.dp,vertical=8.dp)
internal val spacing = Arrangement.spacedBy(8.dp)
internal fun Long.elapsed() = when {
    this < 60 -> "${this}秒"
    this < 3600 -> "${this / 60}分${this % 60}秒"
    else -> "${this / 3600}时${this / 60 % 60}分"
}
internal fun Long.day() = LocalDate.parse(LogTime.formatDay(this))
internal fun LocalDate.seconds() = atStartOfDay(LogTime.zone).toEpochSecond()
private fun Long.short() = LogTime.formatFull(this).drop(5)
private fun Reading.cover(span: Long) = (100.0 * seconds / span).show("%",1)
private fun List<Double>.middle(): Double? {
    if (isEmpty()) return null
    val sorted = sorted()
    return (sorted[size/2]+sorted[(size-1)/2])/2
}

@Composable
internal fun OverviewV3(data: BatteryData, capacity: Int, settings: () -> Unit, refresh: () -> Unit, ai: () -> Unit, records: (Period?) -> Unit) {
    val summary = data.summary
    val timeline = data.timeline
    LazyColumn(contentPadding = padding, verticalArrangement = spacing) {
        item {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Title("电池概览")
                Spacer(Modifier.weight(1f))
                TextButton(refresh,Modifier.testTag("refresh_button")) { Text("刷新") }
            }
            Text(summary.timeRange,Modifier.testTag("log_time_range"),color=Ink.Muted,fontSize=12.sp)
        }
        item {
            Panel("电池健康度") {
                val fcc = summary.fcc
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = spacing) {
                    if (capacity > 0 && fcc > 0) {
                        val percent = HealthCalculator.rawPercent(fcc, capacity)
                        val rating = HealthCalculator.rating(fcc, capacity)
                        Box(contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(progress = { (percent / 100).toFloat().coerceIn(0f,1f) },
                                modifier = Modifier.size(102.dp), color = rating.color(), trackColor = Ink.Card2, strokeWidth = 8.dp)
                            Text(percent.show("%",1),Modifier.testTag("health_pct"),fontSize=20.sp,color=Ink.Text)
                        }
                        Column { Text(rating.label,color = rating.color()); Hint("满电容量 $fcc mAh"); Hint("设计容量 $capacity mAh") }
                    } else {
                        Title(if (fcc > 0) "$fcc mAh" else "数据不足",19)
                        if (capacity == 0) TextButton(settings) { Text("设置设计容量") }
                    }
                }
                Entry("有效满电 ${summary.fullEvents} 次", ThresholdRules.healthConfidence(summary.fullEvents).label)
                Entry("循环次数","${summary.cycleEnd} 次 · "+ThresholdRules.judge(ThresholdRules.Kind.CYCLE,summary.cycleEnd)?.label.orEmpty())
            }
        }
        item {
            Text("✦   AI 电池分析   ›",
                Modifier.fillMaxWidth().background(Color(0xff272947), RoundedCornerShape(14.dp))
                    .clickable(onClick = ai).padding(16.dp), color = Color(0xffc1bcff), fontWeight = FontWeight.Bold)
        }
        if (timeline == null || timeline.points.isEmpty()) {
            item { Hint("没有有效电池采样") }
            return@LazyColumn
        }
        val latest = timeline.points.last()
        item {
            Panel("最新快照") {
                Hint(LogTime.formatFull(latest.epochSec))
                Text("${latest.uiSoc}% · ${latest.mode.title}  ${timeline.usb[latest.epochSec]?.realType.orEmpty()}",
                    color = latest.mode.tint, fontSize = 23.sp)
                Entry("电压 / 电流",latest.v.show(" V") + " / " + latest.i.show(" A"))
                Entry("功率 / 温度",latest.watts.show(" W") + " / ${latest.tbat} ℃")
                Entry("剩余容量","${latest.remainingCap} mAh")
                latest.ttfMin?.takeIf { it > 0 && latest.mode == Mode.IN }?.let { Entry("预计充满","$it 分钟") }
            }
        }
        item {
            val groups = remember(timeline) { timeline.slice() }
            val total = groups.getValue(Mode.ALL)
            val heat = timeline.points.maxBy { it.tbat }
            Panel("关键指标") {
                val reliable = summary.reliableResistSamples
                val rating = ThresholdRules.resistanceEstimate(summary.internalResist,reliable)
                Entry("估算内阻", if (reliable < 5) "可靠样本不足" else "${summary.internalResist} mΩ · ${rating.label}",rating.color())
                Hint("参考 ${summary.internalResist.takeIf { it > 0 } ?: "—"} mΩ · 可靠 $reliable / 有效 ${summary.resistSamples}")
                Entry("平均放电功率",(-groups.getValue(Mode.OUT).power).show(" W"))
                val eff = ThresholdRules.stableEfficiency(summary.stableEff,summary.stableSamples)
                Entry("稳定效率",summary.stableEff.show("%",1)+" · "+eff.label,eff.color())
                Entry("最高温度","${heat.tbat} ℃ · ${heat.mode.title}")
            }
            Spacer(Modifier.height(12.dp))
            Panel("使用摘要") {
                Entry("插电次数","${timeline.periods.count { it.plugged && !it.estimated }} 次")
                Entry("充电 / 放电",groups.getValue(Mode.IN).seconds.elapsed()+" / "+groups.getValue(Mode.OUT).seconds.elapsed())
                Entry("流入 / 流出",total.incoming.show(" Wh")+" / "+total.outgoing.show(" Wh"))
                Entry("覆盖率",total.cover(timeline.end-timeline.start))
            }
        }
        item { Row(verticalAlignment = Alignment.CenterVertically) {
            Title("最近记录",17); Spacer(Modifier.weight(1f)); TextButton({ records(null) }) { Text("全部 ›") }
        } }
        items(timeline.periods.takeLast(3).reversed()) { period -> Record(timeline,period) { records(period) } }
    }
}

@Composable
private fun Record(timeline: Timeline, period: Period, hit: String = "", click: () -> Unit) {
    val reading = remember(timeline,period) { timeline.slice(period.start,period.end,true).getValue(Mode.ALL) }
    val span = period.end-period.start
    Row(Modifier.fillMaxWidth().testTag("record_${period.start}").background(Ink.Card,RoundedCornerShape(14.dp)).clickable(onClick = click).padding(13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = spacing) {
        Icon(if (period.plugged) Icons.Filled.Bolt else Icons.Outlined.BatteryStd, null,
            tint = if (period.plugged) Ink.Green else Ink.Blue)
        Column(Modifier.weight(1f)) {
            val first = reading.points.firstOrNull()
            Title((if (period.plugged) "插电" else "放电") +
                (if (first == null) " · 无采样" else "  ${first.uiSoc}% → ${reading.points.last().uiSoc}%"),15)
            Hint(period.start.short()+" — "+period.end.short())
            if (hit.isNotEmpty()) Hint(hit)
            if (period.estimated || period.partial || reading.seconds < span) Hint(if (period.estimated) "估算会话" else "部分记录")
        }
        Hint((if (span < 60) "短时\n" else "") + span.elapsed())
    }
}

@Composable
internal fun Unified(timeline: Timeline, initialFilter: Int, initialPane: Int, initialPeriod: Long?, jump: Long?, onReturn: () -> Unit) {
    var session by rememberSaveable { mutableStateOf(initialPeriod) }
    var filter by rememberSaveable { mutableIntStateOf(initialFilter) }
    var pane by rememberSaveable { mutableIntStateOf(initialPane) }
    var begin by rememberSaveable { mutableStateOf<Long?>(null) }
    var finish by rememberSaveable { mutableStateOf<Long?>(null) }
    var picker by rememberSaveable { mutableStateOf(false) }
    val period = timeline.periods.find { it.start == session }
    val start = period?.start ?: (begin ?: timeline.start).coerceIn(timeline.start,timeline.end)
    val end = period?.end ?: (finish ?: timeline.end).coerceIn(start,timeline.end)
    val active = if (period == null) Mode.entries[filter] else Mode.ALL
    val groups = remember(timeline,start,end,period) { timeline.slice(start,end,period != null) }
    val total = groups.getValue(Mode.ALL)
    val view = groups.getValue(active)
    fun back() { if (initialPeriod != null) onReturn() else session = null }
    BackHandler(session != null) { back() }
    if (picker) TrendDatePicker(timeline.start.day(), timeline.end.day(), start.day(),end.day(),{picker=false}) { from,to ->
        begin = from.seconds(); finish = to.plusDays(1).seconds(); picker = false
    }
    val pages = rememberSaveableStateHolder()
    pages.SaveableStateProvider(session?.toString() ?: "main") {
        var metric by rememberSaveable { mutableIntStateOf(if (jump != null) 3 else 0) }
        var focus by rememberSaveable { mutableStateOf(jump) }
        val list = rememberLazyListState()
        val scope = rememberCoroutineScope()
        val names = listOf("电量","电流","电压","功率","温度","容量")
        val dots = remember(view,metric) {
            view.points.map { point -> Dot(point.epochSec,when(metric) {
                0 -> point.uiSoc.toDouble()
                1 -> point.i
                2 -> point.v
                3 -> point.watts
                4 -> point.tbat.toDouble()
                else -> point.remainingCap.toDouble()
            },point.mode) }
        }
        val markers = remember(view) {
            buildMap {
                for ((index, point) in view.points.withIndex()) {
                    val previous = view.points.getOrNull(index-1)
                    when {
                        point.remainingCap == 0 && point.uiSoc>5 && previous?.remainingCap!=0 -> put(point.epochSec,"异常")
                        point.uiSoc<=20 && (previous?.uiSoc ?: 100)>20 -> put(point.epochSec,"低电")
                        point.mode==Mode.FULL && previous?.mode!=Mode.FULL -> put(point.epochSec,"满电")
                        previous!=null && point.mode!=previous.mode -> put(point.epochSec,point.mode.title)
                    }
                }
                view.points.maxByOrNull { it.tbat }?.let { put(it.epochSec,"峰温") }
            }
        }
        LazyColumn(state = list,contentPadding = padding, verticalArrangement = spacing) {
            item {
                if (session != null) {
                    TextButton({ back() }) { Text("‹ 返回") }
                    Title(if (period == null) "记录已失效" else if (period.plugged) "插电会话" else "放电会话")
                    if (period != null) Hint("${start.short()} — ${end.short()} · 跨度 ${(end-start).elapsed()}")
                } else {
                    Title("充放电")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton({picker=true},Modifier.weight(1f)) { Text("${start.short()} — ${end.short()}") }
                        TextButton({begin=null;finish=null}) { Text("全部日志") }
                    }
                    Choices(listOf("全部","充电","放电"),filter) { filter=it;focus=null }
                }
            }
            if (session != null && period == null) return@LazyColumn
            item {
                ScoutChart(dots,start,end,names,metric,listOf("%","A","V","W","℃","mAh")[metric],{metric=it},initial=focus,events=markers) { time ->
                    view.points.find { it.epochSec == time }?.let {
                        Hint("${it.mode.title} · ${timeline.usb[time]?.realType.orEmpty()}  ${it.uiSoc}%  ${it.i.show("A")}  ${it.v.show("V")}  ${it.watts.show("W")}  ${it.tbat}℃  ${it.remainingCap} mAh")
                    }
                    if (period == null) timeline.periods.find { time in it.start until it.end || time==timeline.end && time==it.end }?.let {
                        TextButton({ focus=time;session=it.start }) { Text("查看本次记录 ›") }
                    }
                }
            }
            item {
                Panel {
                    val first = view.points.firstOrNull()
                    if (active == Mode.ALL) {
                        Entry("流入 / 流出",if (view.seconds>0) view.incoming.show(" Wh")+" / "+view.outgoing.show(" Wh") else "—")
                        if (first != null) {
                            val last = view.points.last()
                            Entry("首尾电量","${first.uiSoc}% → ${last.uiSoc}% · ${last.uiSoc-first.uiSoc} 个百分点")
                            if (period != null) Entry("容量变化","${last.remainingCap-first.remainingCap} mAh")
                        }
                    } else Entry("有效变化 / 平均功率",if (view.seconds>0) "${view.delta} 个百分点 · "+view.power.show(" W") else "—")
                    Entry("有效时长 / 总覆盖",view.seconds.elapsed()+" · "+total.cover(end-start))
                }
            }
            if (period == null) item { Choices(listOf("统计分析","会话记录","每日摘要"),pane) { pane=it } }
            when (if (period == null) pane else 0) {
                0 -> item { Breakdown(groups,active,end-start) { time,key ->
                    focus=time;metric=key
                    scope.launch { list.scrollToItem(1) }
                } }
                1 -> {
                    val periods = timeline.periods.asReversed().filter { it.end>start && it.start<end &&
                        (active==Mode.ALL || view.points.any { sample -> sample.epochSec in it.start until it.end }) }
                    if (periods.isEmpty()) item { Hint("没有匹配记录") }
                    items(periods) { record ->
                        val hit = if (active==Mode.ALL) "" else "含"+active.title+" "+
                            timeline.slice(max(start,record.start),min(end,record.end),true).getValue(active).seconds.elapsed()
                        Record(timeline,record,hit) { focus=null;session=record.start }
                    }
                }
                else -> items((end.day().toEpochDay()-start.day().toEpochDay()).toInt()+1) { offset ->
                    val date = end.day().minusDays(offset.toLong())
                    val row = remember(date,active,timeline) { timeline.slice(date.seconds(),date.plusDays(1).seconds()) }
                    val reading = row.getValue(active)
                    Panel {
                        Entry(date.toString(),"覆盖 "+row.getValue(Mode.ALL).cover(86400))
                        Hint(active.title+" · "+reading.seconds.elapsed()+" · "+reading.temperature.show("℃",1))
                        if (reading.seconds>0) Entry("流入 / 流出",reading.incoming.show(" Wh")+" / "+reading.outgoing.show(" Wh"))
                        TextButton({begin=date.seconds();finish=date.plusDays(1).seconds();pane=0;scope.launch { list.scrollToItem(0) }}) { Text("查看当日曲线") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Breakdown(groups: Map<Mode, Reading>, active: Mode, span: Long, locate: (Long,Int)->Unit) {
    val view = groups.getValue(active)
    var more by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = spacing) {
        Panel("区间统计") {
            for (mode in listOf(Mode.IN, Mode.OUT)) {
                if (active != Mode.ALL && active != mode) continue
                val group = groups.getValue(mode)
                val sign = if (mode == Mode.IN) 1 else -1
                Entry(mode.title,group.seconds.elapsed(),mode.tint)
                Entry("平均功率 / 电流",group.power.show(" W")+" / "+group.current.show(" A"))
                Entry("平均 / 最高温度",group.temperature.show("℃",1)+" / "+group.points.maxOfOrNull { it.tbat }.show("℃",0))
                if (more) {
                    Entry("平均电压",group.voltage.show(" V"))
                    val peak = group.points.filter { it.i*sign>0 }
                    Entry("峰值功率 / 电流",peak.maxByOrNull { it.watts*sign }?.watts.show(" W")+" / "+peak.maxByOrNull { it.i*sign }?.i.show(" A"))
                    Entry("≥40℃ / ≥45℃",group.hot[0].elapsed()+" / "+group.hot[1].elapsed())
                    Entry("每百分点",group.speed?.takeIf { it*sign>0 }?.let { (3600/abs(it)).roundToLong().elapsed() } ?: "—")
                }
            }
            TextButton({more=!more}) { Text(if (more) "收起" else "更多统计") }
            Entry("满电保持 / 未知",groups.getValue(Mode.FULL).seconds.elapsed()+" / "+groups.getValue(Mode.UNKNOWN).seconds.elapsed())
            Entry("缺测",(span-groups.getValue(Mode.ALL).seconds).elapsed())
        }
        val charge = groups.getValue(Mode.IN)
        if (charge.points.isNotEmpty() && active!=Mode.OUT) Panel("充电分析") {
            Entry("协议",charge.pairs.map { it.realType }.distinct().joinToString(" / ").ifBlank { "—" })
            Entry("峰值输入 / USB 峰温",charge.pairs.maxOfOrNull { it.inputPowerW }.show(" W")+" / "+charge.pairs.maxOfOrNull { it.usbTemp }.show("℃",0))
            Entry("全程 / 稳定效率",charge.efficiency.middle().show("%",1)+" / "+charge.stable.middle().show("%",1))
            Hint("有效配对 ${charge.efficiency.size} 条 · 稳定 ${charge.stable.size} 条 · 输入 ≥5W 且电量 20–80%")
            Entry("充电速度",charge.speed?.takeIf { it>0 }.show(" 个百分点/小时",1))
            listOf("<20%","20–80%",">80%").forEachIndexed { index,label ->
                val seconds = charge.stages[index]
                Entry(label,seconds.elapsed()+" · "+(charge.stagePower[index]/seconds).show(" W"))
            }
        }
        val out = groups.getValue(Mode.OUT)
        if (out.seconds > 0 && active!=Mode.IN) Panel("放电负载") {
            Entry("每小时耗电",out.speed?.takeIf { it<0 }?.let { -it }.show(" 个百分点",1))
            Distribution(listOf("<0.3 W","0.3–0.8 W","0.8–2 W","2–4 W","4–7 W","≥7 W"),out.load,out.seconds)
        }
        val peak = view.points.maxByOrNull { it.tbat }
        if (peak != null) Panel("温度与异常") {
            TextButton({ locate(peak.epochSec,4) }) { Text("最高 ${peak.tbat}℃ · ${peak.mode.title} · ${peak.epochSec.short()} ›") }
            if (view.seconds>0) Distribution(listOf("<20℃","20–35℃","35–40℃","40–45℃","≥45℃"),view.thermal,view.seconds)
            var events by rememberSaveable { mutableStateOf(false) }
            TextButton({events=!events}) { Text("低电量与容量异常") }
            if (events) for (key in listOf(0,5)) {
                val hits = remember(view,key) {
                    fun matches(point: FuelGaugeSample) = if (key==0) point.uiSoc<=20 else point.uiSoc>5 && point.remainingCap==0
                    view.points.filterIndexed { index,point ->
                        val prev = view.points.getOrNull(index-1)
                        matches(point) && (prev==null || !matches(prev) || point.epochSec-prev.epochSec>300)
                    }
                }
                Hint((if (key==0) "电量 ≤20%" else "容量读数异常")+" · ${hits.size} 段")
                hits.forEach { point -> TextButton({locate(point.epochSec,key)}) { Text("${point.epochSec.short()} · ${point.uiSoc}% ›") } }
            }
        }
    }
}

@Composable
private fun Distribution(labels: List<String>, seconds: LongArray, total: Long) {
    labels.forEachIndexed { index,label ->
        val fraction = seconds[index].toFloat()/total
        Entry(label,seconds[index].elapsed()+" · "+(fraction*100).show("%",1))
        LinearProgressIndicator(progress = { fraction },modifier = Modifier.fillMaxWidth(),
            color = if (index>=4) Ink.Orange else Ink.Blue,trackColor = Ink.Card2)
    }
}
