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
        Hint("密钥经 Android Keystore 加密，仅保存在本机。手动确认后才发送摘要，可能产生 API 费用。")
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

@Composable
internal fun AnalysisScreen(data: BatteryData?, days: List<TrendDay>, capacity: Int, trend: Boolean,
    from: LocalDate, to: LocalDate, apply: (LocalDate, LocalDate)->Unit, switch: (Boolean)->Unit,
    settings: ()->Unit, back: ()->Unit, jump: (Long?)->Unit) {
    val context = LocalContext.current
    val api = remember { DeepSeek(context) }
    val scope = rememberCoroutineScope()
    val timeline = data?.timeline
    val peak = remember(timeline) { timeline?.points?.filter { it.mode==Mode.OUT }?.minByOrNull { it.watts } }
    val summary = remember(data,days,capacity,trend,from,to) {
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
                if (previous.size.toLong()==count && current.size==previous.size && (previous+current).all { it.coverageMinutes>=1368 })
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
    var confirm by remember(summary) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var report by rememberSaveable(summary) { mutableStateOf("") }
    LazyColumn(contentPadding=padding,verticalArrangement=spacing) {
        item {
            TextButton(back) { Text("‹ 返回") }
            Title("AI 电池分析")
            Choices(listOf("近期分析","趋势分析"),if(trend) 1 else 0) { if(!busy) switch(it==1) }
            if(trend && days.isNotEmpty() && !busy) DayPicker(days,from,to,apply)
        }
        item { Panel("分析摘要") {
            Hint(summary.ifBlank { "没有可用数据，请选择其他范围。" })
            if(summary.isNotEmpty()) {
                if(api.configured()) Button(enabled=!busy,onClick={confirm=true}) { Text(if(busy) "分析中…" else "开始分析") }
                else TextButton(settings) { Text("去设置 DeepSeek 密钥 ›") }
                TextButton(enabled=!busy,onClick={
                    report="离线预览 · 未调用 AI\n"+summary+"\n建议结合覆盖率复核峰值附近负载，积累多次满电事件后再判断变化。"
                }) { Text("离线预览报告") }
            }
        } }
        if(report.isNotEmpty()) item { Panel("分析结果") {
            Text(report,color=Ink.Text)
            if(trend || peak!=null) TextButton({jump(if(trend) null else peak?.epochSec)}) { Text(if(trend) "查看放电趋势 ›" else "定位放电峰值 ›") }
        } }
    }
    if(confirm) AlertDialog(onDismissRequest={confirm=false},title={ Text("发送给 DeepSeek？") },
        text={Text("仅发送页面所列摘要，不发送原始日志、目录或设备标识。可能产生 API 费用。结果仅供参考。")},
        confirmButton={TextButton({
            confirm=false
            busy=true
            scope.launch {
                try { report = java.time.LocalDateTime.now(LogTime.zone).withNano(0).toString()+"\n"+api.explain(summary) }
                catch (error: Exception) { report="分析失败，请检查网络和密钥后手动重试。" }
                finally { busy=false }
            }
        }) {Text("确认发送")}},dismissButton={TextButton({confirm=false}) { Text("取消") }})
}
