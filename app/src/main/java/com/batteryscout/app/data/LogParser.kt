package com.batteryscout.app.data

import com.batteryscout.app.data.model.ChargerEvent
import com.batteryscout.app.data.model.ChgUsbSample
import com.batteryscout.app.data.model.FuelGaugeSample
import com.batteryscout.app.data.model.LogEntry
import java.time.DateTimeException
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Flyme mpower 日志解析器。
 *
 * 只接受三种严格格式的行：
 * 1. `[ts][pid][mpower][fuelgauge] <ui_soc=..><status=..>...`
 * 2. `[ts][pid][mpower][chg_usb] <usb_online=..><real_type=..>...`
 * 3. `[ts][pid][mpower][charger] usb_in = 1, wls_in = 0`
 *
 * 畸形 / 不完整行一律返回 null（由调用方跳过），不抛异常。
 */
object LogParser {
    private val TS_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    private const val TS_GROUP = "\\[(\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2})\\]\\[(\\d+)\\]\\[mpower\\]"

    private val FUEL_GAUGE_REGEX = Regex(
        "^$TS_GROUP\\[fuelgauge\\] " +
            "<ui_soc=(-?\\d+)><status=([^<>]*)><health=([^<>]*)><ibat=(-?\\d+)><vbat=(-?\\d+)>" +
            "<tbat=(-?\\d+)><remaining_cap=(-?\\d+)><cycle=(-?\\d+)><TTF=(-?\\d+)><TTE=(-?\\d+)>" +
            "<lpd_en=(-?\\d+)><lpd_sta=(-?\\d+)>$"
    )

    private val CHG_USB_REGEX = Regex(
        "^$TS_GROUP\\[chg_usb\\] " +
            "<usb_online=(-?\\d+)><real_type=([^<>]*)><ibus=(-?\\d+)><vbus=(-?\\d+)><usb_temp=(-?\\d+)>" +
            "<usb_icl=(-?\\d+)><wired_level=(-?\\d+)><thermal_fcc=(-?\\d+)>$"
    )

    private val CHARGER_REGEX = Regex(
        "^$TS_GROUP\\[charger\\] usb_in = (-?\\d+), wls_in = (-?\\d+)$"
    )

    /** 解析单行日志；无法解析（畸形 / 不完整 / 时间非法）时返回 null。 */
    fun parseLine(line: String): LogEntry? = runCatching {
        parseFuelGauge(line) ?: parseChgUsb(line) ?: parseCharger(line)
    }.getOrNull()

    private fun parseFuelGauge(line: String): FuelGaugeSample? {
        val m = FUEL_GAUGE_REGEX.matchEntire(line) ?: return null
        val g = m.groupValues
        val ts = g[1]
        return FuelGaugeSample(
            ts = ts,
            epochSec = parseEpochSec(ts) ?: return null,
            pid = g[2].toLong(),
            uiSoc = g[3].toInt(),
            status = g[4],
            health = g[5],
            ibat = g[6].toLong(),
            vbat = g[7].toLong(),
            tbat = g[8].toInt(),
            remainingCap = g[9].toInt(),
            cycle = g[10].toInt(),
            ttf = g[11].toInt(),
            tte = g[12].toInt(),
            lpdEn = g[13].toInt(),
            lpdSta = g[14].toInt(),
        )
    }

    private fun parseChgUsb(line: String): ChgUsbSample? {
        val m = CHG_USB_REGEX.matchEntire(line) ?: return null
        val g = m.groupValues
        val ts = g[1]
        return ChgUsbSample(
            ts = ts,
            epochSec = parseEpochSec(ts) ?: return null,
            pid = g[2].toLong(),
            usbOnline = g[3].toInt(),
            realType = g[4],
            ibus = g[5].toLong(),
            vbus = g[6].toLong(),
            usbTemp = g[7].toInt(),
            usbIcl = g[8].toLong(),
            wiredLevel = g[9].toInt(),
            thermalFcc = g[10].toInt(),
        )
    }

    private fun parseCharger(line: String): ChargerEvent? {
        val m = CHARGER_REGEX.matchEntire(line) ?: return null
        val g = m.groupValues
        val ts = g[1]
        return ChargerEvent(
            ts = ts,
            epochSec = parseEpochSec(ts) ?: return null,
            pid = g[2].toLong(),
            usbIn = g[3].toInt(),
            wlsIn = g[4].toInt(),
        )
    }

    private fun parseEpochSec(ts: String): Long? = try {
        LocalDateTime.parse(ts, TS_FORMATTER).toEpochSecond(ZoneOffset.UTC)
    } catch (e: DateTimeException) {
        null
    }
}
