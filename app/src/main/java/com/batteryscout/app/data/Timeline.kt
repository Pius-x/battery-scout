package com.batteryscout.app.data

import com.batteryscout.app.data.model.*
import java.io.Serializable
import kotlin.math.abs

enum class Mode(val title: String) {
    ALL("全部"), IN("充电"), OUT("放电"), FULL("满电保持"), UNKNOWN("未知")
}

val FuelGaugeSample.mode get() = when (status) {
    "Charging" -> Mode.IN
    "Discharging" -> Mode.OUT
    "Full" -> Mode.FULL
    else -> Mode.UNKNOWN
}
val FuelGaugeSample.watts get() = v * i

data class Period(val start: Long, val end: Long, val plugged: Boolean, val estimated: Boolean, val partial: Boolean) : Serializable

data class Timeline(
    val points: List<FuelGaugeSample>,
    val usb: Map<Long, ChgUsbSample>,
    private val events: List<ChargerEvent>,
    val start: Long,
    val end: Long,
) : Serializable {
    val periods = buildList {
        val edges = mutableListOf<Pair<Long, Boolean>>()
        events.forEach { event ->
            val plugged = event.usbIn != 0 || event.wlsIn != 0
            if (edges.lastOrNull()?.second != plugged) edges.add(event.epochSec to plugged)
        }
        if (edges.isNotEmpty()) {
            if (edges.first().first > start) edges.add(0, start to !edges.first().second)
            edges.forEachIndexed { index, (time, plugged) ->
                val stop = edges.getOrNull(index + 1)?.first ?: end
                if (stop > time) add(Period(time, stop, plugged, false,
                    index == edges.lastIndex || time < events.first().epochSec))
            }
        } else {
            var pending: Period? = null
            points.zipWithNext { point, next ->
                val gap = next.epochSec - point.epochSec
                val kind = point.mode
                val plugged = kind != Mode.OUT
                if (gap > 300) {
                    pending?.let { add(it.copy(end = point.epochSec)) }
                    pending = null
                } else if (gap > 0 && kind != Mode.UNKNOWN && next.mode != Mode.UNKNOWN &&
                    plugged == (next.mode != Mode.OUT) && pending?.plugged != plugged) {
                    pending?.let { add(it.copy(end = point.epochSec)) }
                    pending = Period(point.epochSec, end, plugged, true, true)
                }
            }
            pending?.let { add(it.copy(end = points.last().epochSec)) }
        }
    }

    fun slice(from: Long = start, to: Long = end, session: Boolean = false): Map<Mode, Reading> {
        val groups = Mode.entries.associateWith { Reading() }
        val begin = points.lowerBound(from)
        val limit = points.lowerBound(to, inclusive = to == end || session && periods.none { it.start == to })
        for (index in maxOf(0, begin - 1) until limit) {
            val point = points[index]
            val next = points.getOrNull(index + 1)
            val seconds = if (next == null || next.epochSec - point.epochSec !in 1..300) 0L
                else (minOf(next.epochSec, to) - maxOf(point.epochSec, from)).coerceAtLeast(0)
            fun collect(reading: Reading) {
                if (index >= begin) reading.sample(point, usb[point.epochSec])
                if (next == null || next.epochSec - point.epochSec !in 1..300) return
                val delta = next.uiSoc - point.uiSoc
                if (if (session) index >= begin else index + 1 < limit) reading.delta += delta
                if (index >= begin && index + 1 < limit) {
                    reading.rateSeconds += seconds
                    reading.rateDelta += delta
                }
                if (seconds > 0) reading.interval(point, seconds)
            }
            collect(groups.getValue(Mode.ALL))
            collect(groups.getValue(point.mode))
        }
        return groups
    }
}

private fun List<FuelGaugeSample>.lowerBound(time: Long, inclusive: Boolean = false): Int {
    var low = 0
    var high = size
    while (low < high) {
        val middle = (low + high) ushr 1
        if (get(middle).epochSec < time || inclusive && get(middle).epochSec == time) low = middle + 1
        else high = middle
    }
    return low
}

class Reading {
    val points = mutableListOf<FuelGaugeSample>()
    val pairs = mutableListOf<ChgUsbSample>()
    val efficiency = mutableListOf<Double>()
    val stable = mutableListOf<Double>()
    var seconds = 0L
    var incoming = 0.0
    var outgoing = 0.0
    var delta = 0
    var rateSeconds = 0L
    var rateDelta = 0
    val speed get() = if (rateSeconds >= 60 && rateDelta != 0) rateDelta * 3600.0 / rateSeconds else null
    private var amps = 0.0
    private var volts = 0.0
    private var degrees = 0.0
    val current get() = amps / seconds
    val voltage get() = volts / seconds
    val temperature get() = degrees / seconds
    val power get() = (incoming - outgoing) * 3600 / seconds
    val hot = LongArray(2)
    val load = LongArray(6)
    val thermal = LongArray(5)
    val stages = LongArray(3)
    val stagePower = DoubleArray(3)

    fun sample(point: FuelGaugeSample, input: ChgUsbSample?) {
        points.add(point)
        if (input == null || point.mode != Mode.IN) return
        pairs.add(input)
        if (input.inputPowerW <= 0) return
        val ratio = 100 * point.watts / input.inputPowerW
        if (ratio <= 0 || ratio > 100) return
        efficiency.add(ratio)
        if (point.uiSoc in 20..80 && input.inputPowerW >= ThresholdRules.STABLE_W) stable.add(ratio)
    }

    fun interval(point: FuelGaugeSample, duration: Long) {
        seconds += duration
        val energy = point.watts * duration / 3600
        if (energy > 0) incoming += energy else outgoing -= energy
        amps += point.i * duration
        volts += point.v * duration
        degrees += point.tbat * duration
        if (point.tbat >= 40) hot[0] += duration
        if (point.tbat >= 45) hot[1] += duration
        thermal[when {
            point.tbat < 20 -> 0
            point.tbat < 35 -> 1
            point.tbat < 40 -> 2
            point.tbat < 45 -> 3
            else -> 4
        }] += duration
        if (point.mode == Mode.OUT) load[ThresholdRules.loadIndex(abs(point.watts))] += duration
        if (point.mode == Mode.IN) {
            val stage = if (point.uiSoc < 20) 0 else if (point.uiSoc <= 80) 1 else 2
            stages[stage] += duration
            stagePower[stage] += point.watts * duration
        }
    }
}
