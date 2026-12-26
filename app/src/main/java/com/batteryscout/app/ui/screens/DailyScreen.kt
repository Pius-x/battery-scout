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
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.testTag

private val categories = listOf("健康","续航","充电","温度")
private val metrics = listOf(
    listOf("健康度","满电容量","估算内阻","循环次数"),
    listOf("放电功率","每小时耗电","消耗能量"),
    listOf("充电次数","稳定效率","充电功率"),
    listOf("日均温度","充电峰温","放电峰温","≥40℃","≥45℃")
)
private val units = listOf(listOf("%"," mAh"," mΩ"," 次"),listOf(" W"," 百分点/小时"," Wh"),
    listOf(" 次","%"," W"),listOf("℃","℃","℃"," 分钟"," 分钟"))

private fun TrendDay.measure(label: String, capacity: Int): Double? = when(label) {
    "健康度" -> if (capacity>0 && fcc>0) HealthCalculator.rawPercent(fcc,capacity) else null
    "满电容量" -> fcc.toDouble().takeIf { it>0 }
    "估算内阻" -> resistance?.toDouble()
    "循环次数" -> cycle.toDouble()
    "放电功率" -> avgW.takeIf { it>0 }
    "每小时耗电" -> drain
    "消耗能量" -> energy
    "充电次数" -> charges.toDouble()
    "稳定效率" -> stable
    "充电功率" -> chargePower
    "日均温度" -> tAvg.takeIf { coverageMinutes!=0 && it.isFinite() }
    "充电峰温" -> chargePeak
    "放电峰温" -> dischargePeak
    "≥40℃" -> hotMinutes
    else -> highMinutes
}

@Composable
internal fun DayPicker(days: List<TrendDay>, from: LocalDate, to: LocalDate, apply: (LocalDate,LocalDate)->Unit) {
    var picker by rememberSaveable { mutableStateOf(false) }
    OutlinedButton({ picker=true },Modifier.fillMaxWidth().testTag("trend_range_picker")) { Text("$from — $to") }
    if (picker) TrendDatePicker(LocalDate.parse(days.first().d),LocalDate.parse(days.last().d),from,to,{picker=false}) { start,end ->
        apply(start,end)
        picker=false
    }
}

@Composable
internal fun DailyScreen(days: List<TrendDay>, capacity: Int, from: LocalDate, to: LocalDate,
    apply: (LocalDate,LocalDate)->Unit, ai: ()->Unit, jump: Boolean, boundary: Long? = null) {
    var category by rememberSaveable { mutableIntStateOf(if (jump) 1 else 0) }
    var index by rememberSaveable { mutableIntStateOf(if (!jump && capacity==0) 1 else 0) }
    val title = metrics[category][index]
    val unit = units[category][index]
    val rows = remember(days,from,to) { days.filter { it.d in from.toString()..to.toString() } }
    val dots = remember(rows,title,capacity) {
        rows.mapNotNull { row -> row.measure(title,capacity)?.let { value ->
            Dot(LocalDate.parse(row.d).seconds(),value,Mode.ALL,row.coverageMinutes<1368)
        } }
    }
    var focus by rememberSaveable(title,from,to) { mutableStateOf<Long?>(null) }
    var details by rememberSaveable { mutableStateOf(false) }
    val list=rememberLazyListState()
    val scope=rememberCoroutineScope()
    val changeDay = boundary?.day()
    val crosses = changeDay != null && changeDay in from..to
    val count = to.toEpochDay()-from.toEpochDay()+1
    LazyColumn(state=list,contentPadding = padding, verticalArrangement = spacing) {
        item {
            Title("趋势")
            Hint("已记录 ${days.size} 天 · 按 UTC+8 自然日")
            DayPicker(days,from,to,apply)
            Choices(categories,category) { category=it;index=if (it==0 && capacity==0) 1 else 0 }
        }
        item {
            Hint("有效 ${dots.size} / $count 天 · 部分覆盖 ${rows.count { it.coverageMinutes in 0..1367 }} 天 · 未知 ${rows.count { it.coverageMinutes<0 }} 天")
            if (crosses) Hint("换电 · ${LogTime.formatFull(boundary!!)} · 当日摘要可能包含两块电池")
            ScoutChart(dots,from.seconds(),to.seconds(),metrics[category],index,unit,{ index=it },daily=true,initial=focus,marker=changeDay?.seconds()) { time ->
                rows.find { it.d==LogTime.formatDay(time) }?.let {
                    Hint(if (it.legacyUtc) "旧 UTC 摘要" else if (it.coverageMinutes<0) "覆盖未知" else "覆盖 "+(it.coverageMinutes/14.4).show("%",1))
                }
            }
        }
        item {
            Panel(title+"统计") {
                if (dots.isEmpty()) Hint(when(title){
                    "估算内阻" -> "每天至少需要 5 个可靠样本"
                    "健康度" -> if (capacity==0) "请先设置设计容量" else "没有有效满电事件"
                    else -> "暂无有效日值"
                }) else {
                    Entry("最新有效日",LogTime.formatDay(dots.last().time))
                    val values = dots.map { it.value }
                    val delta = (values.last()-values.first()).takeIf { values.size>1 }
                    if (rows.any { it.legacyUtc }) Hint("含旧 UTC 摘要，暂停跨日比较")
                    else if (crosses) Hint("区间含换电日，暂停跨电池增量和环比。可在概览查看分段对比。")
                    else when(title) {
                        "健康度","满电容量" -> {
                            Entry("首尾变化",delta.show(if (index==0) " 个百分点" else unit))
                            Entry("有效满电天数","${dots.size} 天")
                        }
                        "估算内阻" -> {
                            Entry("首日基线",values.first().show(unit))
                            Entry("变化率",delta?.let { 100*it/values.first() }.show("%"))
                        }
                        "循环次数" -> {
                            Entry("增量",delta.show(unit,0))
                            Entry("日均增量",delta?.let { it*86400/(dots.last().time-dots.first().time) }.show(unit))
                        }
                        else -> {
                            Entry("有效日均值",values.average().show(unit))
                            if (title in listOf("消耗能量","充电次数","≥40℃","≥45℃")) Entry("观测累计",values.sum().show(unit))
                            if (unit=="℃") Entry("达到阈值天数",values.count { it>=if (index==0) 30 else 40 }.toString())
                            if (category==1) {
                                val prior = days.filter { it.d>=from.minusDays(count).toString() && it.d<from.toString() && it.coverageMinutes>=1368 && !it.legacyUtc }.mapNotNull { it.measure(title,capacity) }
                                Entry("较上期",if ((changeDay==null || changeDay !in from.minusDays(count)..to) && prior.size.toLong()==count && dots.size==prior.size && dots.none { it.partial })
                                    (values.average()-prior.average()).show(unit) else "覆盖不足")
                            }
                        }
                    }
                    Hint("部分覆盖日仅统计实际采样，累计量偏低可能源于缺测。")
                }
                TextButton({details=!details}) { Text(if(details) "收起明细" else "逐日明细 ›") }
                TextButton(ai) { Text("✦ AI 趋势分析") }
            }
        }
        if(details) items(rows.asReversed()) { day ->
            Row(Modifier.fillMaxWidth().clickable {
                focus=LocalDate.parse(day.d).seconds()
                scope.launch { list.scrollToItem(1) }
            }.padding(12.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                Column {
                    Title(day.d,14)
                    Hint(if(day.legacyUtc) "旧 UTC 摘要" else if(day.coverageMinutes<0) "覆盖未知" else "覆盖 "+(day.coverageMinutes/14.4).show("%",1))
                }
                Text(day.measure(title,capacity).show(unit)+"  ›",color=Ink.Blue)
            }
        }
    }
}
