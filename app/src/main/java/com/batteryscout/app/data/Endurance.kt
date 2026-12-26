package com.batteryscout.app.data

import kotlin.math.abs

internal data class DischargeRun(
    val start: Long, val end: Long, val top: Int, val bottom: Int,
    val energy: Double, val charge: Double, val temperature: Double,
    val endEstimate: Double, val voltage: Double
) {
    val seconds get() = end - start
    val drop get() = top - bottom
    val watts get() = energy * 3600 / seconds
    val bucket get() = ThresholdRules.loadIndex(watts)
}

internal class Endurance(val runs: List<DischargeRun>) {
    val seconds = runs.sumOf { it.seconds }
    val drop = runs.sumOf { it.drop }
    val energy = runs.sumOf { it.energy }
    val charge = runs.sumOf { it.charge }
    val power = energy * 3600 / seconds
    val perHour = drop * 3600.0 / seconds
    val qualified = runs.filter { it.drop >= 5 && it.energy > 0 && it.charge > 0 }
    val covered = qualified.flatMap { it.bottom until it.top }.distinct().size
    private val total = qualified.sumOf { it.energy }
    private val loss = qualified.sumOf { it.drop }
    val spread = qualified.sumOf { abs(it.endEstimate - it.energy) } / total
    val enough = covered >= 50 && loss >= 60 && qualified.size >= 2 && spread <= .2
    val equivalentWh = (total * 100 / loss).takeIf { enough }
    val equivalentMah = (qualified.sumOf { it.charge } * 100 / loss).takeIf { enough }
    val confidence = when {
        enough -> "初步估算"
        covered < 50 -> "电量覆盖不足"
        loss < 60 || qualified.size < 2 -> "放电段不足"
        else -> "采样波动较大"
    }
}

internal fun Timeline.endurance(boundary: Long?, old: Boolean = false, bands: Boolean = false): Endurance {
    val runs = mutableListOf<DischargeRun>()
    var first = 0
    var energy = 0.0
    var charge = 0.0
    var temperature = 0.0
    var voltage = 0.0
    var alternate = 0.0
    var periodIndex = 0
    fun finish(last: Int) {
        if (last > first) {
            val begin = points[first]
            val stop = points[last]
            val duration = stop.epochSec - begin.epochSec
            if (duration > 0) runs.add(DischargeRun(begin.epochSec,stop.epochSec,begin.uiSoc,stop.uiSoc,
                energy,charge,temperature/duration,alternate,voltage/duration))
        }
        energy = 0.0
        charge = 0.0
        alternate = 0.0
        temperature = 0.0
        voltage = 0.0
    }
    for (index in 0 until points.lastIndex) {
        val point = points[index]
        val next = points[index+1]
        val dt = next.epochSec - point.epochSec
        while (periodIndex < periods.size && periods[periodIndex].end <= point.epochSec) periodIndex++
        val period = periods.getOrNull(periodIndex)
        val sameBattery = if (old) boundary != null && next.epochSec < boundary
            else boundary == null || point.epochSec >= boundary
        if (!sameBattery || point.mode != Mode.OUT || next.mode != Mode.OUT || dt !in 1..300 ||
            point.uiSoc !in 0..100 || next.uiSoc !in 0..100 || point.vbat<=0 || next.vbat<=0 ||
            period == null || period.plugged || point.epochSec < period.start || next.epochSec > period.end) {
            finish(index)
            first = index+1
            continue
        }
        if (bands && (point.uiSoc-1).coerceAtLeast(0)/10 != (points[first].uiSoc-1).coerceAtLeast(0)/10) {
            finish(index)
            first=index
        }
        energy -= point.watts * dt / 3600
        alternate -= next.watts * dt / 3600
        charge -= point.i * dt / 3.6
        temperature += point.tbat * dt.toDouble()
        voltage += point.v * dt
    }
    finish(points.lastIndex)
    return Endurance(runs)
}

internal fun comparable(old: Endurance, fresh: Endurance, strict: Boolean): Pair<Endurance,Endurance> {
    val previous = old.qualified.toMutableList()
    val pairs = fresh.qualified.mapNotNull { current ->
        val match = previous.filter { prior ->
            prior.bucket == current.bucket && abs(prior.watts-current.watts) <= current.watts*.2 &&
                (!strict || (abs(prior.temperature-current.temperature)<=5 &&
                    abs(prior.top-current.top)<=5 && abs(prior.bottom-current.bottom)<=5))
        }.minByOrNull { abs(it.watts-current.watts) } ?: return@mapNotNull null
        previous.remove(match)
        match to current
    }
    return Endurance(pairs.map { it.first }) to Endurance(pairs.map { it.second })
}
