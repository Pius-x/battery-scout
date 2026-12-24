package com.batteryscout.app.data

data class ThresholdVerdict(val level: String, val label: String)

class ThresholdBand(
    val range: String,
    val verdict: ThresholdVerdict,
    private val upper: Double,
    private val inclusive: Boolean,
) {
    val label get() = verdict.label
    internal fun accepts(value: Double) = value < upper || (inclusive && value == upper)
}

/** 每个指标按数值升序排列，同一组边界同时生成说明和判定。 */
object ThresholdRules {
    const val LEVEL_OK = "ok"
    const val LEVEL_INFO = "info"
    const val LEVEL_CAUTION = "caution"
    const val LEVEL_WARN = "warn"
    const val LEVEL_BAD = "bad"
    const val LEVEL_UNKNOWN = "unknown"

    const val HEALTH_REFERENCE = 80
    const val EFF_REFERENCE = 85
    const val DAILY_WARM_C = 30
    const val HOT_C = 40
    const val HIGH_C = 45
    const val LOW_SOC = 20
    const val CRITICAL_SOC = 5
    const val STABLE_W = 5.0
    const val MIN_RELIABLE_SAMPLES = 5
    const val CHECK_DESIGN = 105

    enum class Kind(val title: String, val description: String) {
        HEALTH("电池健康度", "最近 5 次 Full 且电量 100% 的事件，各取剩余容量峰值，再以中位数除以设计容量。少于 3 次为初步估算；超过 105% 请核对设计容量。"),
        CYCLE("循环次数", "采用电池计量芯片上报的累计循环次数，描述使用程度，不等同于插拔次数或剩余寿命。"),
        RESISTANCE("估算内阻", "取相邻同状态采样 ΔV/ΔI 的中位数，电流变化至少 1 A。优先采用间隔 ≤10 秒、电量 20–80%、温度 20–35℃ 的样本。少于 5 个可靠样本只展示估算，不评级。"),
        RESISTANCE_CHANGE("内阻变化", "最近可靠日与此前最多 30 个可靠日的内阻中位数比较。至少需要 5 天基线；温度和负载不同也会影响结果。"),
        EFFICIENCY("充电效率", "同秒电池功率 ÷ USB 输入功率，取有效比值的中位数。稳定阶段仅取输入 ≥5 W、电量 20–80% 的样本。手机自身耗电也会影响比值。"),
        CHARGE_TEMP("充电温度", "仅统计充电时的电池温度。关注峰值及 ≥40℃、≥45℃ 的累计时长。高温时可暂停快充、降低负载。"),
        DISCHARGE_TEMP("放电温度", "仅统计放电时的电池温度。高温时建议降低负载，避免持续发热。分档不代表硬件保护温度。"),
        DAILY_TEMP("日均温度", "按当天有效采样时长加权，排除超过 5 分钟的断档。覆盖不完整时仅代表已记录时段，不是瞬时峰温。"),
        SOC("剩余电量", "按显示电量分档。≤20% 记录低电量事件；电量 >5% 但剩余容量为零时单独记录读数异常。"),
        LOAD_POWER("放电负载", "电池电压 × 放电电流绝对值。负载仅描述耗电强度，低功率不等于待机。"),
        CHARGE_POWER("充电功率", "USB 输入电压 × 输入电流。仅描述实测功率，不代表协议认证；接近充满时功率下降很常见。"),
    }

    private fun ok(label: String) = ThresholdVerdict(LEVEL_OK, label)
    private fun info(label: String) = ThresholdVerdict(LEVEL_INFO, label)
    private fun caution(label: String) = ThresholdVerdict(LEVEL_CAUTION, label)
    private fun warn(label: String) = ThresholdVerdict(LEVEL_WARN, label)
    private fun bad(label: String) = ThresholdVerdict(LEVEL_BAD, label)
    private fun unknown(label: String) = ThresholdVerdict(LEVEL_UNKNOWN, label)

    private fun scale(
        unit: String,
        boundaries: List<Number>,
        vararg labels: ThresholdVerdict,
        inclusive: Boolean = false,
        min: String? = null,
        max: String? = null,
        integer: Boolean = false,
    ): List<ThresholdBand> {
        require(labels.size == boundaries.size + 1)
        return labels.mapIndexed { index, verdict ->
            val low = boundaries.getOrNull(index - 1)
            val high = boundaries.getOrNull(index)
            val lower = if (low == null) min else if (inclusive) ">$low" else "≥$low"
            val upper = if (high == null) max else if (inclusive) "≤$high" else "<$high"
            val range = when {
                integer -> {
                    val first = (low?.toInt() ?: -1) + 1
                    val last = high?.toInt() ?: max?.toInt()
                    when (last) {
                        null -> "≥$first"
                        first -> first.toString()
                        else -> "$first–$last"
                    }
                }
                lower == null -> upper.orEmpty()
                upper == null -> lower
                else -> "${lower.removePrefix("≥")} 至 $upper"
            }
            ThresholdBand(range + unit, verdict, high?.toDouble() ?: Double.POSITIVE_INFINITY, inclusive)
        }
    }

    private fun temperature(cold: ThresholdVerdict) = scale(
        "℃", listOf(0, 10, 20, 35, HOT_C, HIGH_C, 50), cold, info("低温"), info("偏凉"), ok("舒适"),
        caution("温热"), warn("偏热"), bad("高温"), bad("严重高温"),
    )

    private val scales = mapOf(
        Kind.HEALTH to scale("%", listOf(70, HEALTH_REFERENCE, 85, 90, 95),
            bad("严重衰减"), warn("明显衰减"), caution("尚可"), info("良好"), ok("健康"), ok("优秀"), min = ">0", max = "≤$CHECK_DESIGN"),
        Kind.CYCLE to scale(" 次", listOf(100, 300, 500, 800, 1000),
            ok("低循环"), ok("较低循环"), info("中等循环"), caution("较高循环"), warn("高循环"), warn("超高循环"), inclusive = true, integer = true),
        Kind.RESISTANCE to scale(" mΩ", listOf(50, 100, 150, 200, 300),
            ok("很低"), ok("较低"), info("中等"), caution("偏高"), warn("较高"), bad("显著偏高"), inclusive = true),
        Kind.RESISTANCE_CHANGE to scale("%", listOf(10, 20, 40, 60),
            ok("稳定"), info("轻微上升"), caution("明显上升"), warn("大幅上升"), bad("建议检测"), inclusive = true),
        Kind.EFFICIENCY to scale("%", listOf(70, 80, EFF_REFERENCE, 90, 95),
            bad("较低"), warn("偏低"), caution("一般"), info("良好"), ok("优秀"), ok("很高"), min = ">0", max = "≤100"),
        Kind.CHARGE_TEMP to temperature(bad("极低温")),
        Kind.DISCHARGE_TEMP to temperature(info("极低温")),
        Kind.DAILY_TEMP to scale("℃", listOf(10, 20, DAILY_WARM_C, 35, HOT_C),
            info("低温"), info("偏凉"), ok("适宜"), caution("较暖"), warn("长期偏热"), bad("持续高温")),
        Kind.SOC to scale("%", listOf(0, CRITICAL_SOC, 10, LOW_SOC, 79),
            bad("电量耗尽"), bad("极低电量"), warn("电量很低"), caution("低电量"), ok("正常"), ok("高电量"), inclusive = true, max = "100", integer = true),
        Kind.LOAD_POWER to scale(" W", listOf(0.3, 0.8, 2, 4, 7),
            info("极低负载"), info("低负载"), ok("轻载"), ok("中载"), caution("重载"), warn("极高负载")),
        Kind.CHARGE_POWER to scale(" W", listOf(STABLE_W.toInt(), 10, 18, 33, 65, 100),
            info("低功率充电"), info("普通充电"), info("较快充电"), ok("快充"), ok("高功率快充"), ok("超高功率快充"), ok("百瓦级快充")),
    )

    fun bands(kind: Kind): List<ThresholdBand> = scales.getValue(kind)
    fun loadIndex(watts: Double): Int = bands(Kind.LOAD_POWER).indexOfFirst { it.accepts(watts) }

    fun judge(kind: Kind, value: Number?): ThresholdVerdict? {
        val v = value?.toDouble()?.takeIf { it.isFinite() } ?: return null
        when (kind) {
            Kind.HEALTH -> if (v <= 0) return unknown("数据不足") else if (v > CHECK_DESIGN) return caution("核对容量")
            Kind.EFFICIENCY -> if (v <= 0 || v > 100) return unknown("无效采样")
            Kind.SOC -> if (v !in 0.0..100.0 || v % 1 != 0.0) return unknown("无效采样")
            Kind.RESISTANCE, Kind.CHARGE_POWER -> if (v <= 0) return unknown("数据不足")
            Kind.CYCLE, Kind.LOAD_POWER -> if (v < 0) return unknown("无效采样")
            else -> Unit
        }
        return bands(kind).first { it.accepts(v) }.verdict
    }

    fun health(value: Number) = judge(Kind.HEALTH, value) ?: unknown("数据不足")

    fun healthConfidence(events: Int) = when {
        events < 1 -> unknown("数据不足")
        events < 3 -> unknown("初步估算")
        else -> info("多次估算")
    }

    fun stableEfficiency(value: Double?, samples: Int) = when {
        value == null || samples <= 0 -> unknown("数据不足")
        samples < MIN_RELIABLE_SAMPLES -> unknown("样本较少")
        else -> judge(Kind.EFFICIENCY, value) ?: unknown("无效采样")
    }

    fun resistanceEstimate(value: Int, reliableSamples: Int) = when {
        value <= 0 -> unknown("数据不足")
        reliableSamples < MIN_RELIABLE_SAMPLES -> unknown("可信度较低")
        else -> judge(Kind.RESISTANCE, value) ?: unknown("数据不足")
    }
}
