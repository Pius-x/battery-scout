package com.batteryscout.app.data.model

/** TTF / TTE 的不适用占位值（原型约定：3932100 表示无效）。 */
const val INVALID_TTF_TTE_PLACEHOLDER = 3_932_100

/** 一个待解析的日志文件（文件名 + 全文）。 */
data class LogFile(
    val name: String,
    val content: String,
    val modifiedMillis: Long? = null,
) : java.io.Serializable

/** 三种 mpower 日志行的公共字段。 */
sealed interface LogEntry : java.io.Serializable {
    val ts: String
    val epochSec: Long
    val pid: Long
}

/**
 * fuelgauge 采样行。
 * 原始量纲：ibat 为 µA、vbat 为 µV；[i] / [v] 转换为 A / V。
 */
data class FuelGaugeSample(
    override val ts: String,
    override val epochSec: Long,
    override val pid: Long,
    val uiSoc: Int,
    val status: String,
    val health: String,
    val ibat: Long,
    val vbat: Long,
    val tbat: Int,
    val remainingCap: Int,
    val cycle: Int,
    val ttf: Int,
    val tte: Int,
    val lpdEn: Int,
    val lpdSta: Int,
) : LogEntry {
    val i: Double get() = ibat / 1_000_000.0
    val v: Double get() = vbat / 1_000_000.0
    val ttfValid: Boolean get() = ttf != INVALID_TTF_TTE_PLACEHOLDER
    val tteValid: Boolean get() = tte != INVALID_TTF_TTE_PLACEHOLDER

    /** 预计充满剩余分钟；TTF 为占位值时视为无效返回 null。 */
    val ttfMin: Int? get() = if (ttfValid) Math.round(ttf / 60.0).toInt() else null
}

/**
 * chg_usb 采样行。
 * 原始量纲：ibus 为 µA、vbus 为 µV；[ibusA] / [vbusV] / [inputPowerW] 已换算。
 */
data class ChgUsbSample(
    override val ts: String,
    override val epochSec: Long,
    override val pid: Long,
    val usbOnline: Int,
    val realType: String,
    val ibus: Long,
    val vbus: Long,
    val usbTemp: Int,
    val usbIcl: Long,
    val wiredLevel: Int,
    val thermalFcc: Int,
) : LogEntry {
    val ibusA: Double get() = ibus / 1_000_000.0
    val vbusV: Double get() = vbus / 1_000_000.0
    val inputPowerW: Double get() = vbusV * ibusA
}

/** charger 插拔事件行：usb_in 1 为插入、0 为拔出。 */
data class ChargerEvent(
    override val ts: String,
    override val epochSec: Long,
    override val pid: Long,
    val usbIn: Int,
    val wlsIn: Int,
) : LogEntry

/** 最新一次 fuelgauge 快照（原型 summary.latest）。 */
data class LatestSnapshot(
    val ts: String,
    val soc: Int,
    val status: String,
    val i: Double,
    val v: Double,
    val tbat: Int,
    val cap: Int,
    val cycle: Int,
    val ttfMin: Int?,
    val type: String,
) : java.io.Serializable

/** 各状态累计时长（分钟，时间加权，相邻采样间隔 > 300s 的不计入）。 */
data class StatusDuration(
    val charging: Int,
    val discharging: Int,
    val full: Int,
) : java.io.Serializable

/** 概览 / 充电 / 放电页使用的汇总指标（原型 summary）。 */
data class BatterySummary(
    val files: Int,
    val totalRows: Int,
    val fgRows: Int,
    val usbRows: Int,
    val chargerRows: Int,
    val firstTs: String,
    val lastTs: String,
    val spanSeconds: Long,
    val fcc: Int,
    val cycleStart: Int,
    val cycleEnd: Int,
    val latest: LatestSnapshot,
    val internalResist: Int,
    val resistSamples: Int,
    val effMedian: Int,
    val effAvg: Int,
    val effSamples: Int,
    val statusDur: StatusDuration,
    val maxI: Double,
    val minV: Double,
    val maxV: Double,
    val minT: Int,
    val maxT: Int,
    val ttfMax: Int,
    val tteMax: Int,
    val sessions: Int,
    val closedSessions: Int,
    val avgDischargeI: Double,
    val avgDischargeW: Double,
    val totalChargeMin: Int,
    val fullEvents: Int = 0,
    val stableEff: Double? = null,
    val stableSamples: Int = 0,
    val reliableResistSamples: Int = 0,
    val chargePeakTemp: Int? = null,
    val dischargePeakTemp: Int? = null,
    /** 两档均为累计值：[≥40°C, ≥45°C]。 */
    val chargeHotMinutes: List<Int> = listOf(0, 0),
    val dischargeHotMinutes: List<Int> = listOf(0, 0),
    val loadMinutes: List<Int> = List(6) { 0 },
    val resistanceBaseline: Double? = null,
) : java.io.Serializable {
    val timeRange: String get() = com.batteryscout.app.data.LogTime.label(firstTs, lastTs)
}

/** 充电会话曲线上的一个点（m 为相对会话开始的分钟数）。 */
data class SessionPoint(
    val m: Double,
    val soc: Int,
    val i: Double,
    val v: Double,
    val t: Int,
    val p: Double?,
) : java.io.Serializable

/** 一次充电会话（charger usb_in 1→0 配对；未闭合会话 closed=false、end=null）。 */
data class ChargeSession(
    val id: Int,
    val start: String,
    val end: String?,
    val durMin: Int,
    val startSoc: Int,
    val endSoc: Int,
    val startCap: Int,
    val endCap: Int,
    val maxI: Double,
    val maxT: Int,
    val maxUsbT: Int,
    val peakInW: Double,
    val type: String,
    val eff: Int?,
    val cycle: Int,
    val closed: Boolean,
    val pts: List<SessionPoint>,
    val chargePeakTemp: Int? = null,
    val stableEff: Double? = null,
    val stableSamples: Int = 0,
    val hotMinutes: List<Int> = listOf(0, 0),
) : java.io.Serializable

/** 每日摘要（原型 days）；cycles = [当日首个 cycle, 当日末个 cycle]。 */
data class DaySummary(
    val day: String,
    val chargeMin: Int,
    val disMin: Int,
    val fullMin: Int,
    val charges: Int,
    val socMin: Int,
    val socMax: Int,
    val tbatMin: Int,
    val tbatMax: Int,
    val tbatAvg: Double,
    val cycles: List<Int>,
    val samples: Int,
    val coverageMinutes: Int = -1,
) : java.io.Serializable

/** 低电量与容量异常分别记录，时间可重叠。 */
data class LowEvent(
    val start: String,
    val end: String,
    val durMin: Int,
    val minSoc: Int = 0,
    val capacityAnomaly: Boolean = false,
) : java.io.Serializable

/** 放电曲线降采样点（m 为相对拔电时刻的分钟数）。 */
data class DischargePoint(
    val m: Int,
    val soc: Int,
    val i: Double,
    val v: Double,
    val tbat: Int,
) : java.io.Serializable

/** 长期趋势中的一天（原型 trend.days 元素）。 */
data class TrendDay(
    val d: String,
    val fcc: Int,
    val cycle: Int,
    val tAvg: Double,
    val charges: Int,
    val avgW: Double,
    val eff: Int,
    /** -1 为历史未知，0 表示无有效区间，此时 tAvg 仅为占位。 */
    val coverageMinutes: Int = -1,
    val resistance: Int? = null,
    val legacyUtc: Boolean = false,
    val energy: Double? = null,
    val drain: Double? = null,
    val stable: Double? = null,
    val chargePower: Double? = null,
    val chargePeak: Double? = null,
    val dischargePeak: Double? = null,
    val hotMinutes: Double? = null,
    val highMinutes: Double? = null,
) : java.io.Serializable

/** 日志目录中的一个文件（「选择日志目录」弹层列表行）：lines 为非空行数，isLog 表示是否为 mpower 日志。 */
data class LogFileInfo(
    val name: String,
    val lines: Int,
    val isLog: Boolean,
) : java.io.Serializable

/** 一次日志分析的完整结果。 */
data class BatteryData(
    val summary: BatterySummary,
    val sessions: List<ChargeSession>,
    val dischargePts: List<DischargePoint>,
    val days: List<DaySummary>,
    val tempHist: Map<Int, Int>,
    val lowEvents: List<LowEvent>,
    val trend: List<TrendDay>,
    /** 放电曲线所选区间的起止时间（MM-dd HH:mm）；无放电区间时为空串。 */
    val dischargeStart: String = "",
    val dischargeEnd: String = "",
    val timeline: com.batteryscout.app.data.Timeline? = null,
) : java.io.Serializable
