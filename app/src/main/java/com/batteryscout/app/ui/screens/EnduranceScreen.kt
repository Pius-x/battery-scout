package com.batteryscout.app.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.batteryscout.app.data.*
import com.batteryscout.app.ui.theme.BatteryScoutColors as Ink
import kotlin.math.roundToLong

private fun Endurance.runtime(watts: Double) = equivalentWh?.let { (3600*it/watts).roundToLong().elapsed() }

@Composable
internal fun EnduranceCard(timeline: Timeline, boundary: Long?) {
    val current = remember(timeline,boundary) { timeline.endurance(boundary) }
    var open by rememberSaveable { mutableStateOf(false) }
    Panel(gradient=listOf(Color(0xff15353a), Ink.Card)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween) {
            Title("续航表现",16)
            Text("查看详情  ›", Modifier.clickable { open=true }.padding(4.dp), color=Ink.Blue)
        }
        Title(current.runtime(2.0)?.let { "2 W 下约 $it" } ?: "还需积累放电数据",21)
        Hint(current.confidence+" · 已覆盖 ${current.covered} 个电量百分点")
        if(current.seconds>0) Entry("有效放电",current.seconds.elapsed()+" · "+current.power.show(" W"))
    }
    if (!open) return
    val old=remember(timeline,boundary) { timeline.endurance(boundary,true) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var watts by rememberSaveable { mutableFloatStateOf(2f) }
    val result=if(tab==1) old else current
    Dialog({open=false},DialogProperties(usePlatformDefaultWidth=false)) {
        Column(Modifier.fillMaxSize().background(Ink.Background).systemBarsPadding().padding(14.dp),verticalArrangement=spacing) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                TextButton({open=false}) { Text("‹ 返回") }
                Title("续航分析",20)
            }
            if(boundary!=null) Choices(listOf("当前电池","旧电池","新旧对比"),tab){tab=it}
            key(tab) {
                Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=spacing) {
                    if(tab==2) Comparison(old,current)
                    else {
                        Panel(gradient=listOf(Color(0xff15353a),Ink.Card)) {
                            Pill(result.confidence,Ink.Cyan)
                            Title(result.runtime(watts.toDouble()) ?: "暂不推算满电续航",24)
                            Hint("恒定 "+watts.show(" W",1)+" · 有效样本覆盖 ${result.covered} 个百分点")
                            if(result.enough) {
                                Slider(value=watts,onValueChange={watts=it},valueRange=.5f..8f,steps=14)
                                Entry("等效满电能量",result.equivalentWh.show(" Wh"))
                                Entry("积分等效容量",result.equivalentMah.show(" mAh",0))
                                for(power in listOf(1,2,3,5)) {
                                    Entry("$power W",result.runtime(power.toDouble()).orEmpty())
                                    LinearProgressIndicator(progress={1f/power},modifier=Modifier.fillMaxWidth(),color=Ink.Cyan,trackColor=Ink.Card2)
                                }
                                Hint("按当前样本外推，不能当作亮屏时间。")
                            } else Hint("继续正常使用即可，无需刻意放空电池。")
                        }
                        Panel("实际放电") {
                            Entry("有效时长",result.seconds.elapsed())
                            Entry("平均功耗",result.power.show(" W"))
                            Entry("每小时耗电",result.perHour.takeIf { it>0 }.show(" 个百分点",1))
                            Entry("每 1% 用时",if(result.drop>0) (result.seconds/result.drop).elapsed() else "—")
                            Entry("净释放能量",result.energy.takeIf {result.seconds>0}.show(" Wh"))
                            Entry("积分容量",result.charge.takeIf {result.seconds>0}.show(" mAh",0))
                        }
                        val bands=remember(timeline,boundary,tab) { timeline.endurance(boundary,tab==1,bands=true) }
                        Panel("哪个电量段更耐用？") {
                            var index by rememberSaveable { mutableIntStateOf(0) }
                            Choices(listOf("能量","容量","时间","功率","电压"),index) { index=it }
                            val values=(9 downTo 0).map { slot ->
                                bands.runs.filter { it.top==(slot+1)*10 && it.bottom==slot*10 && it.energy>0 }.map {
                                    when(index) { 0->it.energy; 1->it.charge; 2->it.seconds/60.0; 3->it.watts; else->it.voltage }
                                }.average()
                            }
                            val max=values.filter { it.isFinite() }.maxOrNull() ?: 1.0
                            values.forEachIndexed { position,value ->
                                Entry("${100-position*10}% → ${90-position*10}%",value.show(listOf(" Wh"," mAh"," 分"," W"," V")[index]))
                                LinearProgressIndicator(progress={if(value.isFinite()) (value/max).toFloat() else 0f},
                                    modifier=Modifier.fillMaxWidth(),color=Ink.Cyan,trackColor=Ink.Card2)
                            }
                            Hint("取完整走过该区间的多次均值。缺测留空，功耗和电压都会影响结果。")
                        }
                        Panel("估算依据") {
                            Entry("有效样本","${result.qualified.size} 段")
                            Entry("起止采样积分差异",(result.spread*100).show("%",1))
                            Hint("仅计未插电的连续放电，间隔不超过 300 秒。估算需至少两段各下降 5 个百分点，累计下降 60 点，覆盖 50 点，起止积分差异不超过 20%。这些是初步筛选条件。")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Comparison(old: Endurance,current: Endurance) {
    var mode by rememberSaveable { mutableIntStateOf(1) }
    Choices(listOf("实际使用","相近功耗","相近条件"),mode) {mode=it}
    val (before,after)=remember(mode,old,current) { if(mode==0) old to current else comparable(old,current,mode==2) }
    Panel("旧电池 → 当前电池") {
        val first=before.equivalentWh
        val second=after.equivalentWh
        Title(if(first==null||second==null) "可比数据不足" else "等效续航变化 "+((second/first-1)*100).show("%",1),20)
        Entry("放电时长",before.seconds.elapsed()+" → "+after.seconds.elapsed())
        Entry("平均功耗",before.power.show(" W")+" → "+after.power.show(" W"))
        Entry("每小时耗电",before.perHour.show()+" → "+after.perHour.show()+" 个百分点")
        Entry("2 W 等效续航",(before.runtime(2.0)?:"—")+" → "+(after.runtime(2.0)?:"—"))
        Hint(when(mode) {
            0 -> "实际使用受负载影响，不能直接据此判定新旧电池优劣。"
            1 -> "同一负载档且平均功耗相差不超过 20% 的连续放电段一对一匹配。"
            else -> "在相近功耗基础上，起止电量各相差不超过 5 个百分点，均温相差不超过 5℃。"
        })
    }
}
