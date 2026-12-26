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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.launch

@Composable
internal fun KeySetting() {
    val context = LocalContext.current
    val api = remember { DeepSeek(context) }
    var open by remember { mutableStateOf(false) }
    var configured by remember { mutableStateOf(api.configured()) }
    Panel("AI 分析") {
        TextButton({open=true}) { Text("DeepSeek API Key · "+if (configured) "已配置" else "未配置") }
        var privacy by rememberSaveable { mutableStateOf(false) }
        TextButton({privacy=!privacy}) { Text("隐私与费用说明 ›") }
        if(privacy) Hint("密钥经 Android Keystore 加密，仅保存在本机。手动确认后才发送摘要，可能产生 API 费用。")
    }
    if (!open) return
    var secret by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(onDismissRequest={open=false}, title={Text("DeepSeek API Key")},
        properties=DialogProperties(securePolicy=SecureFlagPolicy.SecureOn),
        text={ OutlinedTextField(secret,{secret=it},singleLine=true,visualTransformation=PasswordVisualTransformation(),
            isError=error,label={ Text(if(error) "保存失败，请检查密钥" else "输入新密钥") }) },
        confirmButton={ TextButton(enabled=secret.isNotBlank(),onClick={
            scope.launch {
                runCatching { api.save(secret.trim()) }.onSuccess { configured=true;open=false }.onFailure { error=true }
            }
        }) { Text("保存") } },
        dismissButton={ Row {
            if (configured) TextButton({api.clear();configured=false;open=false}) { Text("清除") }
            TextButton({ open=false }) { Text("取消") }
        } })
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AnalysisScreen(data: BatteryData?, boundary: Long?, days: List<TrendDay>, capacity: Int, trend: Boolean,
    from: LocalDate, to: LocalDate, apply: (LocalDate, LocalDate)->Unit, switch: (Boolean)->Unit,
    settings: ()->Unit, back: ()->Unit, jump: (Long?)->Unit) {
    val context = LocalContext.current
    val api = remember { DeepSeek(context) }
    val scope = rememberCoroutineScope()
    val timeline = data?.timeline
    val peak = remember(timeline) { timeline?.points?.filter { it.mode==Mode.OUT }?.minByOrNull { it.watts } }
    val base = remember(data,days,capacity,trend,from,to,boundary) {
        if (trend) {
            val count = to.toEpochDay()-from.toEpochDay()+1
            val current = days.filter { it.d in from.toString()..to.toString() && !it.legacyUtc }
            val previous = days.filter { it.d>=from.minusDays(count).toString() && it.d<from.toString() && !it.legacyUtc }
            fun describe(rows: List<TrendDay>): String {
                val watts = rows.mapNotNull { it.avgW.takeIf { power -> power>0 } }
                val full = rows.filter { it.fcc>0 }
                return "有效 ${rows.size} 天，部分或未知覆盖 ${rows.count { it.coverageMinutes<1368 }} 天，日均放电功率 ${watts.average().show("W")}（${watts.size} 天），日均温度 ${rows.map { it.tAvg }.filter { it.isFinite() }.average().show("℃")}，有效满电 ${full.size} 天，最新容量 ${full.lastOrNull()?.fcc.show("mAh",0)}。"
            }
            if (current.isEmpty()) "" else "本期 $from — $to\n"+describe(current)+
                "\n对比期 ${from.minusDays(count)} — ${from.minusDays(1)}\n"+
                if ((boundary == null || boundary.day() !in from.minusDays(count)..to) && previous.size.toLong()==count && current.size==previous.size && (previous+current).all { it.coverageMinutes>=1368 })
                    describe(previous) else "覆盖不足，不做环比。"
        } else if (timeline == null || timeline.points.isEmpty()) "" else {
            val total = timeline.slice().getValue(Mode.ALL)
            val summary = data.summary
            "近期 ${summary.timeRange}，有效 ${total.seconds.elapsed()}，覆盖 ${(100.0*total.seconds/summary.spanSeconds).show("%",1)}。"+
                "\n设计容量 ${capacity.takeIf { it>0 } ?: "未配置"}，估算满电 ${summary.fcc.takeIf { it>0 }.show("mAh",0)}，有效满电 ${summary.fullEvents} 次，循环 ${summary.cycleEnd} 次。"+
                "\n流入 ${total.incoming.show("Wh")}，流出 ${total.outgoing.show("Wh")}，平均放电 ${summary.avgDischargeW.show("W")}。"+
                (peak?.let { "\n${LogTime.formatFull(it.epochSec)} 放电峰值 ${it.watts.show("W")}。" } ?: "")+
                "\n稳定效率 ${summary.stableEff.show("%")}（${summary.stableSamples} 条），峰温 ${summary.maxT}℃，≥40℃ ${total.hot[0].elapsed()}。"
        }
    }
    val summary = if (boundary == null || base.isEmpty()) base else
        "已确认换电时间 ${LogTime.formatFull(boundary)}（UTC+8）。换电日可能含新旧数据，不跨换电点推断衰减或比较循环增量。近期满电容量仅取换电后，耗电按选区统计。\n"+base
    var confirm by remember(summary) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var report by rememberSaveable(summary) { mutableStateOf("") }
    var offline by rememberSaveable(summary) { mutableStateOf(false) }
    val list=rememberLazyListState()
    LaunchedEffect(report) { if(report.isNotEmpty()) list.animateScrollToItem(2) }
    LazyColumn(state=list,contentPadding=padding,verticalArrangement=spacing) {
        stickyHeader {
            Column(Modifier.fillMaxWidth().background(Ink.Background)) {
            TextButton(back) { Text("‹ 返回") }
            Title("AI 电池分析")
            Choices(listOf("近期分析","趋势分析"),if(trend) 1 else 0) { if(!busy) switch(it==1) }
            if(trend && days.isNotEmpty() && !busy) DayPicker(days,from,to,apply)
            }
        }
        item { Panel(if(trend) "历史日摘要" else "当前全部日志",listOf(Color(0xff192e4c),Color(0xff282044))) {
            Hint(summary.ifBlank { "没有可用数据，请选择其他范围。" })
            if(summary.isNotEmpty()) {
                if(api.configured()) Button(enabled=!busy,onClick={confirm=true}) { Text(if(busy) "分析中…" else "开始分析") }
                else TextButton(settings) { Text("去设置 DeepSeek 密钥 ›") }
                Button(modifier=Modifier.fillMaxWidth(),enabled=!busy,onClick={
                    offline=true
                    report="离线预览 · 未调用 AI · "+java.time.LocalDateTime.now(LogTime.zone).withNano(0).toString()
                },colors=ButtonDefaults.buttonColors(containerColor=Color(0xff5154c4),contentColor=Color.White)) { Text("离线预览报告") }
                Hint("本机预览不联网、不产生费用。仅在确认发送时调用 DeepSeek。")
            }
        } }
        if(report.isNotEmpty()) item { Panel("分析结果") {
            if(!offline) Text(report,color=Ink.Text) else {
                Hint(report)
                if(trend) {
                    val rows=days.filter { it.d in from.toString()..to.toString() && !it.legacyUtc }
                    val highest=rows.filter { it.energy!=null }.maxByOrNull { it.energy!! }
                    val full=rows.count { it.fcc>0 }
                    Title(if(rows.any { it.coverageMinutes<1368 }) "部分日期覆盖不足，谨慎比较累计耗电" else "按自然日回顾电池表现",16)
                    Entry("日均放电功率",rows.mapNotNull { it.avgW.takeIf { watts -> watts>0 } }.average().show(" W"))
                    highest?.let { Entry("观测流出最高日",it.d+" · "+it.energy.show(" Wh")) }
                    Entry("有效满电天数","$full 天")
                    Title("建议",15)
                    Hint(if(full<2) "有效满电日期不足，建议积累更多记录后再比较容量。" else "优先比较温度和负载相近的完整日期。")
                    Hint("数据局限 · 每日摘要不能还原单次协议和耗电应用。")
                } else if(data!=null && timeline!=null) {
                    val info=data.summary
                    Title(if(info.fullEvents<2) "有效满电不足两次，暂不能判断衰减" else "本期有效满电 ${info.fullEvents} 次",16)
                    Entry("估算满电容量",info.fcc.takeIf { it>0 }.show(" mAh",0))
                    Entry("平均放电功率",info.avgDischargeW.show(" W"))
                    peak?.let { Hint(LogTime.formatFull(it.epochSec)+" 放电峰值 "+it.watts.show(" W")+"，单点峰值不能说明持续重载。") }
                    Entry("稳定效率",info.stableEff.show("%",1))
                    Hint("稳定段有 ${info.stableSamples} 组配对，充电阶段会影响效率。")
                    val hot=timeline.points.maxByOrNull { it.tbat }
                    hot?.let { Entry("最高温度","${it.tbat} ℃ · ${it.mode.title}"); Hint(LogTime.formatFull(it.epochSec)) }
                    Title("建议",15)
                    Hint("回看峰值附近的负载时长，记录多次自然充满后再比较容量。")
                    Hint("数据局限 · 缺测不计为待机，无法推断具体应用或剩余寿命。")
                }
            }
            if(trend || peak!=null) TextButton({jump(if(trend) null else peak?.epochSec)}) { Text(if(trend) "查看放电趋势 ›" else "定位放电峰值 ›") }
        } }
    }
    if(confirm) AlertDialog(onDismissRequest={confirm=false},title={ Text("发送给 DeepSeek？") },
        text={Text("仅发送页面所列摘要，不发送原始日志、目录或设备标识。可能产生 API 费用。结果仅供参考。")},
        confirmButton={TextButton({
            confirm=false
            offline=false
            busy=true
            scope.launch {
                try { report = java.time.LocalDateTime.now(LogTime.zone).withNano(0).toString()+"\n"+api.explain(summary) }
                catch (error: Exception) { report="分析失败，请检查网络和密钥后手动重试。" }
                finally { busy=false }
            }
        }) {Text("确认发送")}},dismissButton={TextButton({confirm=false}) { Text("取消") }})
}
