package com.batteryscout.app.data

import com.batteryscout.app.data.model.FuelGaugeSample

internal enum class Check(val title: String, val metric: Int, val note: String) {
    HOT("高温",4,"电池达到 45 ℃。减少负载、远离热源，留意设备温度提示。"),
    COLD_CHARGE("充电低温",4,"低于 0 ℃ 时充电，请核对设备允许的充电温度。"),
    CRITICAL("极低电量",0,"电量降至 5% 或以下，建议及时补电。单次低电量不能说明电池损坏。"),
    CAPACITY("容量读数异常",5,"电量高于 5%，剩余容量却为零。请检查相邻读数，不能据此判断电池耗尽。"),
    WARM("偏热",4,"电池温度达到 40 ℃，留意持续时间和当时的负载。"),
    LOAD("极高负载",3,"放电功率达到 7 W。短时峰值可能来自正常使用，建议对照同时段温度。"),
    REVERSE("充电时电流反向",1,"工作状态为充电，电池实际流出电流。瞬时负载可能超过输入，建议观察是否反复发生。"),
    COLD("低温",4,"低温可能影响电池表现，请核对设备规格。"),
    LOW("低电量",0,"电量降至 20% 或以下，建议规划补电。");

    fun matches(point: FuelGaugeSample) = when(this) {
        HOT -> point.tbat >= ThresholdRules.HIGH_C
        COLD_CHARGE -> point.mode == Mode.IN && point.tbat < 0
        CRITICAL -> point.uiSoc <= ThresholdRules.CRITICAL_SOC
        CAPACITY -> point.uiSoc > ThresholdRules.CRITICAL_SOC && point.remainingCap == 0
        WARM -> point.tbat in ThresholdRules.HOT_C until ThresholdRules.HIGH_C
        LOAD -> point.mode == Mode.OUT && point.watts <= -7
        REVERSE -> point.mode == Mode.IN && point.i < 0
        COLD -> point.mode != Mode.IN && point.tbat < 0
        LOW -> point.uiSoc <= ThresholdRules.LOW_SOC
    }

    fun score(point: FuelGaugeSample) = when(this) {
        HOT,WARM -> point.tbat.toDouble()
        COLD,COLD_CHARGE -> -point.tbat.toDouble()
        LOAD -> -point.watts
        REVERSE -> -point.i
        else -> -point.uiSoc.toDouble()
    }
}

internal class Occurrence(val start: Long, var sample: FuelGaugeSample, var seconds: Long = 0, var count: Int = 0)
internal class Attention(val rule: Check, val runs: List<Occurrence>) {
    val strongest = runs.indices.maxBy { rule.score(runs[it].sample) }
    val count = runs.sumOf { it.count }
    val seconds = runs.sumOf { it.seconds }
}

internal fun Timeline.attention(reading: Reading, end: Long): List<Attention> {
    val results = mutableListOf<Attention>()
    for (rule in Check.entries) {
        if (rule == Check.LOW && results.any { it.rule == Check.CRITICAL }) continue
        val runs = mutableListOf<Occurrence>()
        var lastIndex = -2
        for (point in reading.points) {
            if (!rule.matches(point)) continue
            val index = points.binarySearchBy(point.epochSec) { it.epochSec }
            var actual = index
            while (actual > 0 && points[actual-1].epochSec == point.epochSec) actual--
            while (points[actual] !== point) actual++
            if (actual != lastIndex+1 || point.epochSec-points[lastIndex].epochSec>300) {
                runs.add(Occurrence(point.epochSec,point))
            }
            val run = runs.last()
            if (rule.score(point)>rule.score(run.sample)) run.sample=point
            run.count++
            val next = points.getOrNull(actual+1)?.epochSec
            if (next!=null && next-point.epochSec in 1..300) run.seconds += minOf(end,next)-point.epochSec
            lastIndex=actual
        }
        if(runs.isNotEmpty()) results.add(Attention(rule,runs))
    }
    return results
}
