package com.batteryscout.app.ui.components

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.abs

/**
 * 展示层数字格式化：语义对齐原型 JS 的 `toFixed` / 模板字符串 / `toLocaleString`。
 *
 * 原型 JS 的 `toFixed` 按 double 的精确二进制值四舍五入（如 24.15 → "24.1"），
 * 这里用 `BigDecimal(double)` 精确构造以保持完全一致。
 */
object Format {
    /** 对应 JS `value.toFixed(decimals)`。 */
    fun jsFixed(value: Double, decimals: Int): String {
        if (value.isNaN() || value.isInfinite()) return "—"
        val clean = if (value == 0.0) 0.0 else value
        return BigDecimal(clean).setScale(decimals, RoundingMode.HALF_UP).toPlainString()
    }

    /** 对应 JS 模板字符串中的数字（如 33.0 → "33"，28.8 → "28.8"）。 */
    fun jsNumber(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "—"
        return if (value == Math.rint(value) && abs(value) < 1e15) {
            value.toLong().toString()
        } else {
            value.toString()
        }
    }

    /** 对应原型 `fmtMetric(v, m)`：百分比不加空格，其余单位前加一个空格；空值返回 "—"。 */
    fun fmtMetric(value: Double?, unit: String, decimals: Int): String {
        if (value == null || value.isNaN()) return "—"
        val num = jsFixed(value, decimals)
        return if (unit == "%") "$num%" else "$num $unit"
    }

    /** 对应原型 `fmtMin(m)`：60 分钟以内显示 `Nm`，否则 `NhMMm`。 */
    fun fmtMin(minutes: Int): String {
        if (minutes < 60) return "${minutes}m"
        return "${minutes / 60}h${(minutes % 60).toString().padStart(2, '0')}m"
    }

    fun duration(seconds: Long): String =
        "${seconds / 3600} 小时 ${seconds / 60 % 60} 分 ${seconds % 60} 秒"

    fun sessionRange(start: String, end: String): String {
        val sameDay = start.substringBefore(' ') == end.substringBefore(' ')
        return "$start → ${if (sameDay) end.substringAfter(' ') else end}"
    }

    /** 分钟转小时字符串（默认 1 位小数，如 418 → "7.0"）。 */
    fun minutesToHours(minutes: Int, decimals: Int = 1): String =
        jsFixed(minutes / 60.0, decimals)

    /** 对应原型 `part / total * 100` 的 `toFixed(decimals)`。 */
    fun percent(part: Int, total: Int, decimals: Int = 0): String {
        if (total == 0) return jsFixed(0.0, decimals)
        return jsFixed(part * 100.0 / total, decimals)
    }

    /** 千分位（如 5444 → "5,444"）。 */
    fun thousand(value: Int): String = String.format(Locale.US, "%,d", value)
}
