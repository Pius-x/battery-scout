package com.batteryscout.app.data

import com.batteryscout.app.data.model.LogFile
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

/** 日志行是 UTC，时间差始终按时间戳计算，展示和自然日统一使用东八区。 */
object LogTime {
    val zone: ZoneOffset = ZoneOffset.ofHours(8)
    private val full = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss", Locale.ROOT)
        .withResolverStyle(ResolverStyle.STRICT)
    private val short = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.ROOT)
    fun parseUtc(text: String): Long? = try {
        LocalDateTime.parse(text, full).toEpochSecond(ZoneOffset.UTC)
    } catch (_: DateTimeException) {
        null
    }

    private fun local(seconds: Long) = Instant.ofEpochSecond(seconds).atOffset(zone)
    fun secondsToMidnight(seconds: Long): Long = 86_400L - local(seconds).toLocalTime().toSecondOfDay()
    fun formatFull(seconds: Long): String = local(seconds).format(full)
    fun formatShort(seconds: Long): String = local(seconds).format(short)
    fun formatDay(seconds: Long): String = local(seconds).toLocalDate().toString()

    /** 只有整批文件都没有有效事件时才用文件时间，避免复制文件改变真实范围。 */
    fun range(events: LongRange?, files: List<LogFile>): LongRange? {
        if (events != null) return events
        val times = files.mapNotNull { it.modifiedMillis?.takeIf { millis -> millis > 0 }?.div(1000) }
        return if (times.isEmpty()) null else times.min()..times.max()
    }

    fun label(first: String, last: String): String {
        if (first.isBlank() || last.isBlank()) return "—"
        if (first == last) return first
        return if (first.take(4) == last.take(4)) "${first.drop(5)} → ${last.drop(5)}" else "$first → $last"
    }
}
