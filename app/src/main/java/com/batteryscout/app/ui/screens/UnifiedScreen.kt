package com.batteryscout.app.ui.screens

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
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
internal fun Panel(title: String = "", gradient: List<Color>? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(19.dp)
    val fill = if (gradient == null) Modifier.background(Ink.Card,shape) else Modifier.background(Brush.linearGradient(gradient),shape)
    Column(Modifier.fillMaxWidth().then(fill).border(1.dp,Ink.Line,shape).padding(horizontal=14.dp,vertical=11.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)) {
        if (title.isNotBlank()) Title(title, 16)
        content()
    }
}

@Composable
internal fun Title(text: String, size: Int = 22) {
    Text(text, fontSize = size.sp,lineHeight=(size+4).sp, color = Ink.Text, fontWeight = FontWeight.Bold)
}

@Composable
internal fun Hint(text: String) {
    Text(text, color = Ink.Muted, fontSize = 12.sp,lineHeight=16.sp)
}

@Composable
internal fun Entry(label: String, value: String, color: Color = Ink.Text) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Ink.Muted, fontSize = 13.sp)
        Text(value, color = color, fontSize = 14.sp)
    }
}

internal val padding = PaddingValues(horizontal=14.dp,vertical=8.dp)
internal val spacing = Arrangement.spacedBy(11.dp)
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

internal data class Cell(val label:String, val value:String, val unit:String="", val color:Color=Ink.Text)

@Composable
internal fun Metrics(vararg cells: Cell) {
    cells.toList().chunked(3).forEach { group ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            repeat(3) { index ->
                if(index>0) VerticalDivider(color=Ink.Line)
                Column(Modifier.weight(1f).padding(start=if(index==0) 0.dp else 8.dp)) {
                    group.getOrNull(index)?.let { cell ->
                        Hint(cell.label)
                        Text(buildAnnotatedString {
                            append(cell.value)
                            if(cell.value!="—" && cell.unit.isNotBlank()) withStyle(SpanStyle(color=Ink.Muted,fontSize=11.sp)) { append(" "+cell.unit) }
                        },color=cell.color,fontSize=17.sp,lineHeight=21.sp,fontWeight=FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
internal fun Pill(label:String, tint:Color=Ink.Blue) {
    Text(label,Modifier.background(tint.copy(alpha=.11f),RoundedCornerShape(8.dp)).padding(8.dp,4.dp),color=tint,fontSize=12.sp)
}

@Composable
private fun Grade(kind:ThresholdRules.Kind, number:Number?) {
    ThresholdRules.judge(kind,number)?.let { Pill(it.label,it.color()) }
}

@Composable
private fun RowScope.Tile(name:String, value:String, note:@Composable ()->Unit) {
    Column(Modifier.weight(1f).background(Ink.Card2,RoundedCornerShape(14.dp)).padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Hint(name)
        Title(value,18)
        note()
    }
}

@Composable
internal fun OverviewV3(data: BatteryData, capacity: Int, boundary: Long?,
    comparison: Pair<BatteryAnalyzer.BatteryPeriod, BatteryAnalyzer.BatteryPeriod>?,
    mark: (Long?) -> Unit, settings: () -> Unit, refresh: () -> Unit, ai: () -> Unit, records: (Period?) -> Unit) {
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
        if (timeline != null) item {
            val candidate = remember(timeline) { BatteryAnalyzer.replacementCandidate(timeline) }
            if (boundary != null && comparison != null) {
                Panel("已换电 · " + boundary.short()) {
                    Hint("健康度和内阻仅使用换电后采样。历史和使用统计保留完整范围。")
                    var open by rememberSaveable { mutableStateOf(false) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton({ open = !open }) { Text(if (open) "收起对比" else "新旧电池对比 ›") }
                        TextButton({ mark(null) }) { Text("撤销标记") }
                    }
                    if (open) BatteryComparison(comparison.first, comparison.second, capacity)
                }
            } else if (candidate != null) {
                Panel("检测到循环次数重置") {
                    val index = timeline.points.indexOfFirst { it.epochSec == candidate }
                    Hint("${LogTime.formatFull(candidate)} · ${timeline.points[index-1].cycle} → ${timeline.points[index].cycle} 次")
                    Hint("若已换电，可将这次采样标为新电池起点。保留全部历史，可撤销。")
                    TextButton({ mark(candidate) }) { Text("确认换电并启用对比") }
                }
            }
        }
        item {
            Panel(gradient=listOf(Color(0xff193330),Color(0xff141c28),Ink.Card)) {
                val fcc = summary.fcc
                Row(Modifier.fillMaxWidth().padding(vertical=9.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceEvenly) {
                    if(capacity>0 && fcc>0) {
                        val percent=HealthCalculator.rawPercent(fcc,capacity)
                        val rating=HealthCalculator.rating(fcc,capacity)
                        Box(contentAlignment=Alignment.Center) {
                            CircularProgressIndicator(progress={ (percent/100).toFloat().coerceIn(0f,1f) },
                                modifier=Modifier.size(108.dp),color=rating.color(),trackColor=Ink.Card2,strokeWidth=9.dp)
                            Text(percent.show("%",1),Modifier.testTag("health_pct"),fontSize=22.sp,fontWeight=FontWeight.Bold,color=Ink.Text)
                        }
                    } else Column {
                        Hint("估算满电容量")
                        Text(fcc.takeIf { it>0 }.show(" mAh",0),fontSize=24.sp,color=Ink.Green,fontWeight=FontWeight.Bold)
                    }
                    Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
                        Title("电池健康度",16)
                        if(capacity==0) FilledTonalButton(settings) { Text("设置设计容量") }
                        else {
                            if(fcc>0) Grade(ThresholdRules.Kind.HEALTH,HealthCalculator.rawPercent(fcc,capacity))
                            Hint("设计容量 $capacity mAh")
                            if(fcc>0) Hint("满电容量 $fcc mAh")
                        }
                        Hint("${summary.fullEvents} 次有效满电 · "+ThresholdRules.healthConfidence(summary.fullEvents).label)
                    }
                }
                HorizontalDivider(color=Ink.Line)
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=spacing) {
                    Box(Modifier.weight(1f)) { Hint("循环次数") }
                    Title("${summary.cycleEnd} 次",14)
                    Grade(ThresholdRules.Kind.CYCLE,summary.cycleEnd)
                }
                var explain by rememberSaveable { mutableStateOf(false) }
                Text(if(explain) "▾ 满电容量依据" else "▸ 满电容量依据",Modifier.clickable { explain=!explain }.padding(vertical=7.dp),color=Ink.Blue,fontSize=13.sp)
                if(explain) Hint("取最近 5 次以内连续满电事件的容量峰值中位数。仅计入电量为 100% 且状态为 Full 的有效记录。")
            }
        }
        item {
            Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Color(0xff192e4c),Color(0xff282044))),RoundedCornerShape(14.dp))
                .clickable(onClick=ai).padding(15.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                Text("✦",color=Color(0xffc1bcff),fontSize=19.sp)
                Text("AI 电池分析",color=Color(0xffc1bcff),fontWeight=FontWeight.Bold)
                Hint("手动分析  ›")
            }
        }
        if (timeline == null || timeline.points.isEmpty()) {
            item { Hint("没有有效电池采样") }
            return@LazyColumn
        }
        item { EnduranceCard(timeline,boundary) }
        val latest = timeline.points.last()
        item {
            Panel {
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                    Title("最新快照",16)
                    Hint(latest.epochSec.short())
                }
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=spacing) {
                    Text("${latest.uiSoc}%",fontSize=27.sp,color=latest.mode.tint,fontWeight=FontWeight.Bold)
                    Text(listOfNotNull(latest.mode.title,timeline.usb[latest.epochSec]?.realType).joinToString(" · "),color=latest.mode.tint)
                    Grade(ThresholdRules.Kind.SOC,latest.uiSoc)
                }
                Metrics(Cell("电压",latest.v.show(),"V"),Cell("电流",latest.i.show(),"A"),Cell("功率",latest.watts.show(),"W"),
                    Cell("温度",latest.tbat.toString(),"℃"),Cell("剩余容量",latest.remainingCap.toString(),"mAh"),
                    Cell("预计充满",latest.ttfMin?.takeIf { it>0 && latest.mode==Mode.IN }.show("",0),"分钟"))
            }
        }
        item {
            val groups=remember(timeline) { timeline.slice() }
            val total=groups.getValue(Mode.ALL)
            val heat=timeline.points.maxBy { it.tbat }
            val out=groups.getValue(Mode.OUT)
            Panel {
                var rules by remember { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                    Title("关键指标",16)
                    Text("阈值 ›",Modifier.clickable { rules=true },color=Ink.Blue)
                }
                if(rules) AlertDialog(onDismissRequest={rules=false},confirmButton={TextButton({rules=false}) { Text("关闭") }},
                    title={ Text("阈值参考") },text={ Column(Modifier.verticalScroll(rememberScrollState())) {
                        ThresholdRules.Kind.entries.forEach { ThresholdRow(it) }
                    } })
                val reliable=summary.reliableResistSamples
                Row(horizontalArrangement=spacing) {
                    Tile("估算内阻",if(reliable<5) "样本不足" else "${summary.internalResist} mΩ") {
                        if (reliable<5) Hint("参考 ${summary.internalResist.takeIf { it>0 } ?: "—"} mΩ · 可靠 $reliable 条")
                        else Grade(ThresholdRules.Kind.RESISTANCE,summary.internalResist)
                    }
                    Tile("平均放电功率",(-out.power).show(" W")) { Grade(ThresholdRules.Kind.LOAD_POWER,(-out.power).takeIf { it.isFinite() }) }
                }
                Row(horizontalArrangement=spacing) {
                    Tile("稳定充电效率",summary.stableEff.show("%",1)) {
                        val verdict=ThresholdRules.stableEfficiency(summary.stableEff,summary.stableSamples)
                        Pill(verdict.label,verdict.color())
                    }
                    Tile(heat.mode.title+" · 最高温度","${heat.tbat} ℃") {
                        if(heat.mode==Mode.IN || heat.mode==Mode.OUT) Grade(if(heat.mode==Mode.IN) ThresholdRules.Kind.CHARGE_TEMP else ThresholdRules.Kind.DISCHARGE_TEMP,heat.tbat)
                    }
                }
                var more by rememberSaveable { mutableStateOf(false) }
                Text("样本与可信度 ›",Modifier.clickable { more=!more }.padding(vertical=6.dp),color=Ink.Blue)
                if(more) {
                    Entry("可靠 / 有效内阻","$reliable / ${summary.resistSamples}")
                    Entry("稳定 / 全程配对","${summary.stableSamples} / ${summary.effSamples}")
                    Hint("可靠内阻至少需要 5 个同状态样本，间隔 ≤10 秒、电量 20～80%、温度 20～35 ℃。")
                }
            }
            Spacer(Modifier.height(12.dp))
            Panel("使用摘要") {
                Metrics(Cell("插电次数",timeline.periods.count { it.plugged && !it.estimated }.toString(),"次"),
                    Cell("有效充电",groups.getValue(Mode.IN).seconds.elapsed()),Cell("有效放电",out.seconds.elapsed()),
                    Cell("累计流入",total.incoming.show(),"Wh",Ink.Green),Cell("累计流出",total.outgoing.show(),"Wh",Ink.Blue),
                    Cell("数据覆盖",total.cover(timeline.end-timeline.start)))
            }
        }
        item { Row(verticalAlignment = Alignment.CenterVertically) {
            Title("最近记录",17); Spacer(Modifier.weight(1f)); TextButton({ records(null) }) { Text("全部 ›") }
        } }
        items(timeline.periods.takeLast(3).reversed()) { period -> Record(timeline,period) { records(period) } }
    }
}

@Composable
private fun BatteryComparison(old: BatteryAnalyzer.BatteryPeriod, fresh: BatteryAnalyzer.BatteryPeriod, capacity: Int) {
    fun health(value: Int) = if (value > 0 && capacity > 0) HealthCalculator.rawPercent(value, capacity) else null
    @Composable fun metric(name: String, before: Number?, after: Number?, unit: String, decimals: Int = 1) {
        val diff = if (before != null && after != null) after.toDouble()-before.toDouble() else null
        val change = if (diff != null && before!!.toDouble() != 0.0) 100*diff/before.toDouble() else null
        HorizontalDivider(color = Ink.Line)
        Entry(name, before.show(unit,decimals)+" → "+after.show(unit,decimals))
        if (diff != null) Hint("差值 "+diff.show(if(unit=="%") " 个百分点" else unit,decimals)+" · 相对变化 "+change.show("%",1))
    }
    Hint("旧 → 新 · 当前日志范围，缺少有效样本显示 —")
    metric("满电容量", old.fcc.takeIf { it>0 },fresh.fcc.takeIf { it>0 }," mAh",0)
    metric("健康度", health(old.fcc),health(fresh.fcc),"%")
    metric("可靠内阻", old.resistance,fresh.resistance," mΩ",0)
    metric("平均放电功率", old.power,fresh.power," W",2)
    metric("每小时耗电", old.drain,fresh.drain," 个百分点",2)
    metric("稳定充电效率", old.efficiency,fresh.efficiency,"%")
    Hint("有效放电 ${old.dischargeSeconds.elapsed()} → ${fresh.dischargeSeconds.elapsed()} · 稳定配对 ${old.stableCount} → ${fresh.stableCount} 条")
    Hint("健康度按同一设计容量计算。负载、温度和采样时长不同，不能直接归因于换电。")
}

@Composable
private fun Record(timeline: Timeline, period: Period, hit: String = "", flag:Check?=null, click: () -> Unit) {
    val reading = remember(timeline,period) { timeline.slice(period.start,period.end,true).getValue(Mode.ALL) }
    val span = period.end-period.start
    Row(Modifier.fillMaxWidth().testTag("record_${period.start}").background(Ink.Card,RoundedCornerShape(14.dp)).clickable(onClick = click).padding(13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = spacing) {
        val tint=if(period.plugged) Ink.Green else Ink.Blue
        Box(Modifier.size(36.dp).background(tint.copy(alpha=.10f),RoundedCornerShape(12.dp)),contentAlignment=Alignment.Center) {
            if(period.plugged) Icon(Icons.Filled.Bolt,null,tint=tint)
            else Canvas(Modifier.size(22.dp)) {
                val stroke=2.dp.toPx()
                drawRoundRect(tint,androidx.compose.ui.geometry.Offset(1.dp.toPx(),5.dp.toPx()),
                    androidx.compose.ui.geometry.Size(17.dp.toPx(),12.dp.toPx()),androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),style=androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                for (line in listOf(listOf(20,9,20,13),listOf(6,11,13,11))) drawLine(tint,
                    androidx.compose.ui.geometry.Offset(line[0].dp.toPx(),line[1].dp.toPx()),
                    androidx.compose.ui.geometry.Offset(line[2].dp.toPx(),line[3].dp.toPx()),stroke)
            }
        }
        Column(Modifier.weight(1f)) {
            val first = reading.points.firstOrNull()
            Title((if (period.plugged) "插电" else "放电") +
                (if (first == null) " · 无采样" else "  ${first.uiSoc}% → ${reading.points.last().uiSoc}%"),15)
            Hint(period.start.short()+" — "+period.end.short())
            flag?.let { Pill(it.title,it.tint) }
            if (hit.isNotEmpty()) Hint(hit)
            if (period.estimated || period.partial || reading.seconds < span) Hint(if (period.estimated) "估算会话" else "部分记录")
        }
        Hint((if (span < 60) "短时\n" else "") + span.elapsed())
    }
}

@Composable
internal fun Unified(timeline: Timeline, capacity:Int, fcc:Int, initialFilter: Int, initialPane: Int, initialPeriod: Long?, jump: Long?, onReturn: () -> Unit) {
    var session by rememberSaveable { mutableStateOf(initialPeriod) }
    var filter by rememberSaveable { mutableIntStateOf(initialFilter) }
    var pane by rememberSaveable { mutableIntStateOf(initialPane) }
    var begin by rememberSaveable { mutableStateOf<Long?>(null) }
    var recent by rememberSaveable { mutableStateOf(initialPane == 0 && jump == null) }
    var finish by rememberSaveable { mutableStateOf<Long?>(null) }
    var picker by rememberSaveable { mutableStateOf(false) }
    val period = timeline.periods.find { it.start == session }
    val defaultStart = if (recent) timeline.end - 86400L else timeline.start
    val start = period?.start ?: (begin ?: defaultStart).coerceIn(timeline.start,timeline.end)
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
    var only by rememberSaveable { mutableStateOf(false) }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    val mainList=rememberLazyListState(initialFirstVisibleItemIndex=if(initialPane==1) 4 else 0)
    val pages = rememberSaveableStateHolder()
    pages.SaveableStateProvider(session?.toString() ?: "main") {
        var metric by rememberSaveable { mutableIntStateOf(if (jump != null) 3 else 0) }
        var focus by rememberSaveable { mutableStateOf(jump) }
        val list = if(session==null) mainList else rememberLazyListState()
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
            },point.mode,next=timeline.points.getOrNull(timeline.points.binarySearchBy(point.epochSec){it.epochSec}+1)?.epochSec) }
        }
        val issues=remember(view) { timeline.attention(view,end) }
        var inspecting by rememberSaveable(start,end,filter) { mutableStateOf<Check?>(null) }

        val markers=remember(issues,metric) {
            issues.filter { it.rule.metric==metric }.flatMap { issue ->
                issue.runs.map { it.sample.epochSec to issue.rule.title }
            }.toMap()
        }
        val selectedIssue=issues.find { it.rule==inspecting }
        if(selectedIssue!=null) Evidence(selectedIssue,{inspecting=null}) { time,key ->
            inspecting=null
            metric=key
            focus=time
            scope.launch { list.scrollToItem(2) }
        }
        LazyColumn(modifier=Modifier.testTag("unified_list"),state = list,contentPadding = padding, verticalArrangement = spacing) {
            item {
                if (session != null) {
                    TextButton({ back() }) { Text("‹ 返回") }
                    Title(if (period == null) "记录已失效" else if (period.plugged) "插电会话" else "放电会话")
                    if (period != null) Hint("${start.short()} — ${end.short()} · 跨度 ${(end-start).elapsed()}")
                } else {
                    var help by remember { mutableStateOf(false) }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                        Title("充放电")
                        Text("指标说明 ›",Modifier.clickable { help=true }.padding(8.dp),color=Ink.Blue,fontSize=13.sp)
                    }
                    if(help) AlertDialog(onDismissRequest={help=false},title={Text("指标说明")},
                        text={Text("筛选按工作状态，能量按实际电流方向累计。间隔超过 300 秒即断线，缺口不计入统计。覆盖率按全部状态计算。速度仅使用范围内至少一分钟的完整采样对。")},
                        confirmButton={TextButton({help=false}){Text("知道了")}})
                    Row(Modifier.fillMaxWidth().background(Ink.Card2,RoundedCornerShape(12.dp)).clickable { picker=true }.padding(11.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Title(if(begin!=null) "自定义范围" else if(recent) "最近 24 小时" else "全部日志",14)
                            Hint("${start.short()} — ${end.short()}")
                        }
                        Text(if(begin!=null || recent) "全部日志" else "最近 24 小时",Modifier.clickable {
                            recent = begin == null && !recent
                            begin=null
                            finish=null
                            focus=null
                        }.padding(vertical=6.dp),color=Ink.Blue,fontSize=13.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    Choices(listOf("全部","充电","放电"),filter) { filter=it;focus=null }
                }
            }
            if (session != null && period == null) return@LazyColumn
            item { ReviewCard(issues,total.cover(end-start)) { inspecting=it } }
            item {
                val issue=issues.find { it.rule.metric==metric }
                val description=when(metric) {
                    0 -> "最低 ${view.points.minOfOrNull { it.uiSoc }}%，未进入低电量区间"
                    1 -> "正值流入，负值流出。倍率仅作参考"
                    2 -> "缺少电芯规格，暂不判断电压异常"
                    3 -> "仅对放电负载分档，7 W 起为极高负载"
                    4 -> "峰温 ${view.points.maxOfOrNull { it.tbat }} ℃，未达到 40 ℃"
                    else -> "未发现电量超过 5% 但容量为零的读数"
                }
                ScoutChart(dots,start,end,names,metric,listOf("%","A","V","W","℃","mAh")[metric],{metric=it},
                    initial=focus,events=markers,capacity=capacity,fcc=fcc,assessment={
                        if(issue==null) Hint(description)
                        else Text("● ${issue.rule.title} · ${issue.value()}　查看依据 ›",
                            Modifier.fillMaxWidth().clickable { inspecting=issue.rule }.padding(5.dp),color=issue.rule.tint,fontSize=13.sp)
                    }) { time ->
                    val point=view.points.find { it.epochSec==time }
                    val record=if(period==null && point!=null) timeline.periods.find { time in it.start until it.end || time==timeline.end && time==it.end } else null
                    Row(Modifier.fillMaxWidth().height(26.dp),verticalAlignment=Alignment.CenterVertically) {
                        Text(time.short()+" · "+(point?.mode?.title ?: "无数据")+" "+timeline.usb[time]?.realType.orEmpty(),
                            Modifier.weight(1f),fontSize=12.sp,color=point?.mode?.tint ?: Ink.Muted,maxLines=1)
                        if(record!=null) Text("查看记录 ›",Modifier.clickable {focus=time;session=record.start},fontSize=12.sp,color=Ink.Blue)
                    }
                    ReadingGrid(point,metric,capacity)
                }
            }
            item {
                Panel {
                    val first = view.points.firstOrNull()
                    if (active==Mode.ALL) {
                        val last=view.points.lastOrNull()
                        Metrics(Cell("累计流入",view.incoming.takeIf { view.seconds>0 }.show(),"Wh",Ink.Green),
                            Cell("累计流出",view.outgoing.takeIf {view.seconds>0}.show(),"Wh",Ink.Blue),
                            Cell("首尾变化",if(first!=null && last!=null) (last.uiSoc-first.uiSoc).toString() else "—","百分点"))
                        if(period!=null && first!=null && last!=null) {
                            Entry("首尾电量","${first.uiSoc}% → ${last.uiSoc}%")
                            Entry("容量变化 / 循环","${last.remainingCap-first.remainingCap} mAh / ${last.cycle} 次")
                            Entry("有效时长 / 总覆盖",view.seconds.elapsed()+" · "+total.cover(end-start))
                        }
                    } else Metrics(Cell("有效时长",view.seconds.elapsed()),Cell("有效变化",view.delta.takeIf {view.seconds>0}.show("",0),"百分点"),Cell("平均功率",view.power.show(),"W"))
                }
            }
            if (period == null) item { Choices(listOf("统计分析","会话记录","每日摘要"),pane) { pane=it; scope.launch { list.scrollToItem(4) } } }
            when (if (period == null) pane else 0) {
                0 -> item { Breakdown(groups,active,end-start) { time,key ->
                    focus=time;metric=key
                    scope.launch { list.scrollToItem(2) }
                } }
                1 -> {
                    val periods = timeline.periods.asReversed().filter { it.end>start && it.start<end &&
                        (active==Mode.ALL || view.points.any { sample -> sample.epochSec in it.start until it.end }) }
                    val flags=periods.associateWith { record ->
                        issues.firstOrNull { issue -> issue.runs.any { run ->
                            run.start<record.end && run.start+run.seconds>=record.start &&
                                (run.start>=record.start || run.start+run.seconds>record.start)
                        } }
                    }
                    val count=flags.values.count { it!=null }
                    item { Panel("会话记录 · ${periods.size} 条") {
                        Choices(listOf("全部记录","仅看关注 · $count"),if(only) 1 else 0) {only=it==1}
                    } }
                    val shown=periods.filter { !only || flags[it]!=null }
                    if(shown.isEmpty()) item { Hint("没有匹配记录") }
                    shown.groupBy { it.start.day() }.forEach { (date, rows) ->
                    item { Text((if(opened==date.toString()) "▾ " else "▸ ")+"$date · ${rows.size} 条",
                        Modifier.fillMaxWidth().clickable { opened=if(opened==date.toString()) null else date.toString() }.padding(14.dp),color=Ink.Blue) }
                    if(opened==date.toString()) items(rows) { record ->
                        val hit = if (active==Mode.ALL) "" else "含"+active.title+" "+
                            timeline.slice(max(start,record.start),min(end,record.end),true).getValue(active).seconds.elapsed()
                        Record(timeline,record,hit,flags[record]?.rule) { focus=null;session=record.start }
                    }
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
        Fold("区间统计") {
            val total=groups.getValue(Mode.ALL)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                Hint("采样覆盖")
                Pill("覆盖 "+total.cover(span),if(total.seconds>=span*.95) Ink.Green else Ink.Orange)
            }
            Row(Modifier.fillMaxWidth().height(6.dp).background(Ink.Card2)) {
                if(span>0) Mode.entries.drop(1).forEach { mode ->
                    val duration=groups.getValue(mode).seconds
                    if(duration>0) Spacer(Modifier.fillMaxHeight().weight(duration.toFloat()).background(mode.tint))
                }
                if(span>total.seconds) Spacer(Modifier.weight((span-total.seconds).toFloat()))
            }
            @Composable fun compare(label:String, display:(Reading,Mode)->String) {
                Row(Modifier.fillMaxWidth()) {
                    Box(Modifier.weight(1f)) { Hint(label) }
                    listOf(Mode.IN,Mode.OUT).filter { active==Mode.ALL || it==active }.forEach { mode ->
                        Text(display(groups.getValue(mode),mode),Modifier.weight(1f),fontSize=13.sp,
                            textAlign=androidx.compose.ui.text.style.TextAlign.End,color=if(label=="工作状态") mode.tint else Ink.Text)
                    }
                }
                HorizontalDivider(color=Ink.Line)
            }
            compare("工作状态") { _,mode -> mode.title }
            compare("有效时长") { group,_ -> group.seconds.elapsed() }
            compare("平均功率") { group,_ -> group.power.show(" W") }
            compare("平均电流") { group,_ -> group.current.show(" A") }
            compare("平均温度") { group,_ -> group.temperature.show(" ℃",1) }
            compare("最高温度") { group,_ -> group.points.maxOfOrNull { it.tbat }.show(" ℃",0) }
            if(more) {
                compare("峰值功率") { group,mode -> group.points.filter { if(mode==Mode.IN) it.i>0 else it.i<0 }.maxByOrNull { abs(it.watts) }?.watts.show(" W") }
                compare("峰值电流") { group,mode -> group.points.filter { if(mode==Mode.IN) it.i>0 else it.i<0 }.maxByOrNull { abs(it.i) }?.i.show(" A") }
                compare("平均电压") { group,_ -> group.voltage.show(" V") }
                compare("≥40℃") { group,_ -> group.hot[0].elapsed() }
                compare("≥45℃") { group,_ -> group.hot[1].elapsed() }
                compare("累计变化") { group,_ -> group.delta.takeIf { group.seconds>0 }.show(" 个百分点",0) }
                compare("每百分点") { group,mode -> group.speed?.takeIf { if(mode==Mode.IN) it>0 else it<0 }?.let { (3600/abs(it)).roundToLong().elapsed() } ?: "—" }
            }
            TextButton({more=!more}) { Text(if (more) "收起" else "更多统计") }
            Entry("满电保持 / 未知",groups.getValue(Mode.FULL).seconds.elapsed()+" / "+groups.getValue(Mode.UNKNOWN).seconds.elapsed())
            Entry("缺测",(span-groups.getValue(Mode.ALL).seconds).elapsed())
        }
        val charge = groups.getValue(Mode.IN)
        if (charge.points.isNotEmpty() && active!=Mode.OUT) Fold("充电分析") {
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
        if (out.seconds > 0 && active!=Mode.IN) Fold("放电负载") {
            Entry("每小时耗电",out.speed?.takeIf { it<0 }?.let { -it }.show(" 个百分点",1))
            Distribution(listOf("<0.3 W","0.3–0.8 W","0.8–2 W","2–4 W","4–7 W","≥7 W"),out.load,out.seconds)
        }
        val peak = view.points.maxByOrNull { it.tbat }
        if (peak != null) Fold("温度与异常") {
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

private val Check.tint get() = when(this) {
    Check.HOT, Check.COLD_CHARGE -> Ink.Red
    Check.CRITICAL, Check.LOW -> Ink.Yellow
    Check.REVERSE, Check.COLD -> Ink.Blue
    else -> Ink.Orange
}

private fun Attention.value(): String {
    val sample=runs[strongest].sample
    return when(rule.metric) {
        0 -> "${sample.uiSoc}%"
        1 -> sample.i.show(" A")
        3 -> abs(sample.watts).show(" W")
        4 -> "${sample.tbat} ℃"
        else -> "${sample.remainingCap} mAh"
    }
}

@Composable
private fun ReviewCard(issues:List<Attention>, coverage:String, inspect:(Check)->Unit) {
    var all by rememberSaveable { mutableStateOf(false) }
    Panel(gradient=listOf(Color(0xff202735),Ink.Card)) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            Title(if(issues.isEmpty()) "未命中关注规则" else "值得关注 · ${issues.size} 类",16)
            Hint("覆盖 $coverage")
        }
        if(issues.isEmpty()) Hint("仅评估所选范围内的有效采样。")
        issues.take(if(all) issues.size else 3).forEach { issue ->
            Row(Modifier.fillMaxWidth().clickable { inspect(issue.rule) }.padding(vertical=4.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Text("●",color=issue.rule.tint,fontSize=10.sp)
                Text(issue.rule.title,Modifier.weight(1f),color=Ink.Text,fontSize=14.sp)
                Text(issue.value(),color=issue.rule.tint,fontSize=14.sp,fontWeight=FontWeight.Bold)
                Hint(if(issue.rule==Check.REVERSE) "${issue.count} 点 ›" else "${issue.runs.size} 段 ›")
            }
            HorizontalDivider(color=Ink.Line)
        }
        if(issues.size>3) Text(if(all) "收起" else "查看全部 ${issues.size} 类 ›",Modifier.clickable { all=!all }.padding(4.dp),color=Ink.Blue,fontSize=14.sp)
    }
}

@Composable
private fun Evidence(issue:Attention, dismiss:()->Unit, locate:(Long,Int)->Unit) {
    var index by rememberSaveable(issue.rule) { mutableIntStateOf(issue.strongest) }
    val run=issue.runs.getOrNull(index) ?: issue.runs.first()
    val sample=run.sample
    AlertDialog(onDismissRequest=dismiss, title={ Pill(issue.rule.title,issue.rule.tint) },
        text={ Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=spacing) {
            Text(issue.rule.note,color=Ink.Text)
            Entry("区间合计","${issue.runs.size} 段 · ${issue.count} 点 · ${issue.seconds.elapsed()}")
            if(issue.runs.size>1) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                TextButton({ index=(index+issue.runs.size-1)%issue.runs.size }) { Text("‹ 上一段") }
                Hint("${index+1} / ${issue.runs.size}")
                TextButton({ index=(index+1)%issue.runs.size }) { Text("下一段 ›") }
            }
            Entry("代表采样",LogTime.formatFull(sample.epochSec))
            Entry("状态 / 电量","${sample.mode.title} · ${sample.uiSoc}%")
            Entry("电流 / 电压",sample.i.show(" A")+" · "+sample.v.show(" V"))
            Entry("功率 / 温度",sample.watts.show(" W")+" · ${sample.tbat} ℃")
            Entry("剩余容量","${sample.remainingCap} mAh")
            Entry("本段有效时长",run.seconds.elapsed())
        } },confirmButton={ TextButton({locate(sample.epochSec,issue.rule.metric)}) { Text("定位到对应曲线") } },
        dismissButton={TextButton(dismiss) { Text("关闭") }})
}

@Composable
private fun Fold(title:String, content:@Composable ColumnScope.()->Unit) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    Panel {
        Row(Modifier.fillMaxWidth().clickable {open=!open}.padding(vertical=6.dp),horizontalArrangement=Arrangement.SpaceBetween) {
            Title(title,15)
            Hint(if(open) "收起 ▴" else "展开 ▾")
        }
        if(open) content()
    }
}

@Composable
private fun ReadingGrid(point:FuelGaugeSample?,metric:Int,capacity:Int) {
    val values=point?.let { listOf("${it.uiSoc}%",it.i.show(" A"),it.v.show(" V"),it.watts.show(" W"),"${it.tbat} ℃","${it.remainingCap} mAh") }
    val labels=listOf("电量","电流","电压","功率","温度","容量")
    val columns=if(androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp>=650) 6 else 3
    for(group in labels.indices.chunked(columns)) Row(Modifier.fillMaxWidth()) {
        for(index in group) Column(Modifier.weight(1f).background(if(index==metric) Ink.Blue.copy(alpha=.12f) else Color.Transparent,RoundedCornerShape(7.dp)).padding(4.dp)) {
            Hint(labels[index])
            Text(values?.get(index)?:"—",color=if(index==metric) Ink.Blue else Ink.Text,fontSize=13.sp,lineHeight=18.sp,maxLines=1,fontWeight=FontWeight.Bold)
            val grade=point?.let {
                when(index) {
                    0 -> ThresholdRules.judge(ThresholdRules.Kind.SOC,it.uiSoc)
                    3 -> if(it.mode==Mode.OUT && it.i<0) ThresholdRules.judge(ThresholdRules.Kind.LOAD_POWER,-it.watts) else null
                    4 -> ThresholdRules.judge(if(it.mode==Mode.IN) ThresholdRules.Kind.CHARGE_TEMP else ThresholdRules.Kind.DISCHARGE_TEMP,it.tbat)
                    else -> null
                }
            }
            val reverse=point!=null && index==1 && Check.REVERSE.matches(point)
            val abnormal=point!=null && index==5 && Check.CAPACITY.matches(point)
            val label=when {
                point==null -> "—"
                reverse -> "反向"
                abnormal -> "读数异常"
                grade!=null -> grade.label
                index==2 -> "待核规格"
                index==5 -> "已采样"
                index==1 && capacity>0 -> (abs(point.i)*1000/capacity).show("C")
                point.i>0 -> "流入"
                point.i<0 -> "流出"
                else -> "零值"
            }
            val tint=if(reverse||abnormal) Ink.Orange else grade?.color() ?: Ink.Muted
            Text(label,Modifier.background(tint.copy(alpha=.1f),RoundedCornerShape(5.dp)).padding(horizontal=4.dp),fontSize=10.sp,lineHeight=16.sp,color=tint,maxLines=1)
        }
    }
}
