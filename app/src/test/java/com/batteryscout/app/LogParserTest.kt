package com.batteryscout.app

import com.batteryscout.app.data.LogParser
import com.batteryscout.app.data.model.ChargerEvent
import com.batteryscout.app.data.model.ChgUsbSample
import com.batteryscout.app.data.model.FuelGaugeSample
import com.batteryscout.app.data.model.INVALID_TTF_TTE_PLACEHOLDER
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** [LogParser] 三种日志行解析与畸形行容错。 */
class LogParserTest {

    private val fuelGaugeLine =
        "[2026-12-21 01:57:21][2165884][mpower][fuelgauge] " +
            "<ui_soc=49><status=Charging><health=Good><ibat=1830000><vbat=4240000>" +
            "<tbat=27><remaining_cap=1176><cycle=1310><TTF=3600><TTE=3932100>" +
            "<lpd_en=1><lpd_sta=0>"

    private val chgUsbLine =
        "[2026-12-21 01:57:21][2165884][mpower][chg_usb] " +
            "<usb_online=1><real_type=PD><ibus=2819000><vbus=4438000><usb_temp=25>" +
            "<usb_icl=3000000><wired_level=10><thermal_fcc=0>"

    private val chargerLine =
        "[2026-12-21 01:57:16][2165879][mpower][charger] usb_in = 1, wls_in = 0"

    @Test
    fun replacementSeparatesReadingsAndRejectsTransientReset() {
        val seed = LogParser.parseLine(fuelGaugeLine) as FuelGaugeSample
        val old = seed.copy(status = "Full", uiSoc = 100, remainingCap = 2900)
        val fresh = seed.copy(epochSec = seed.epochSec + 30, cycle = 0, status = "Discharging", uiSoc = 37)
        val next = fresh.copy(epochSec = fresh.epochSec + 120, uiSoc = 36)
        val timeline = com.batteryscout.app.data.Timeline(
            listOf(old, fresh, next), emptyMap(), emptyList(), old.epochSec, next.epochSec
        )
        val analyzer = com.batteryscout.app.data.BatteryAnalyzer
        assertNull(analyzer.replacementCandidate(timeline.copy(points = listOf(old, fresh, next.copy(cycle = old.cycle)))))
        assertEquals(fresh.epochSec, analyzer.replacementCandidate(timeline))
        val (before, after) = analyzer.compareBatteries(timeline, fresh.epochSec)
        assertEquals(2900, before.fcc)
        assertEquals(0, after.fullEvents)
        assertEquals(120L, after.dischargeSeconds)
        assertEquals(30.0, after.drain!!, 0.001)
        assertEquals(3, timeline.points.size)
    }

    @Test
    fun parsesSpacePaddedIdsAfterRestart() {
        val line = fuelGaugeLine.replace("[2165884]", "[   62]").replace("cycle=1310", "cycle=0")
        val sample = LogParser.parseLine(line) as FuelGaugeSample
        assertEquals(62L, sample.pid)
        assertEquals(0, sample.cycle)
        assertEquals(sample.epochSec, LogParser.eventTime(line))
        assertEquals(6124L, (LogParser.parseLine(chgUsbLine.replace("[2165884]", "[ 6124]")) as ChgUsbSample).pid)
        assertEquals(7L, (LogParser.parseLine(chargerLine.replace("[2165879]", "[    7]")) as ChargerEvent).pid)
        assertNull(LogParser.parseLine(line.replace("[   62]", "[     ]")))
        assertNull(LogParser.parseLine(line.replace("[   62]", "[ 6 2]")))
    }

    @Test
    fun skipsUninitializedGaugeButKeepsZeroCycleReading() {
        val boot = "[2026-12-25 15:28:21][   62][mpower][fuelgauge] " +
            "<ui_soc=0><status=Unknown><health=Unknown><ibat=0><vbat=0><tbat=0>" +
            "<remaining_cap=0><cycle=0><TTF=0><TTE=0><lpd_en=0><lpd_sta=0>"
        assertNull(LogParser.parseLine(boot))
        assertNotNull(LogParser.parseLine(boot.replace("vbat=0", "vbat=3809000")))
    }

    @Test
    fun parsesFuelGaugeLine() {
        val entry = LogParser.parseLine(fuelGaugeLine)
        assertTrue(entry is FuelGaugeSample)
        val fg = entry as FuelGaugeSample

        assertEquals("2026-12-21 01:57:21", fg.ts)
        assertEquals(1797818241L, fg.epochSec)
        assertEquals(2165884L, fg.pid)
        assertEquals(49, fg.uiSoc)
        assertEquals("Charging", fg.status)
        assertEquals("Good", fg.health)
        assertEquals(1830000L, fg.ibat)
        assertEquals(4240000L, fg.vbat)
        assertEquals(27, fg.tbat)
        assertEquals(1176, fg.remainingCap)
        assertEquals(1310, fg.cycle)
        assertEquals(3600, fg.ttf)
        assertEquals(INVALID_TTF_TTE_PLACEHOLDER, fg.tte)
        assertEquals(1, fg.lpdEn)
        assertEquals(0, fg.lpdSta)

        // 原始量纲 µA / µV → A / V
        assertEquals(1.83, fg.i, 1e-9)
        assertEquals(4.24, fg.v, 1e-9)

        // TTF 有效（3600s → 60 分钟），TTE 为占位值 3932100 → 无效
        assertTrue(fg.ttfValid)
        assertEquals(60, fg.ttfMin)
        assertFalse(fg.tteValid)
    }

    @Test
    fun parsesChgUsbLine() {
        val entry = LogParser.parseLine(chgUsbLine)
        assertTrue(entry is ChgUsbSample)
        val usb = entry as ChgUsbSample

        assertEquals("2026-12-21 01:57:21", usb.ts)
        assertEquals(1797818241L, usb.epochSec)
        assertEquals(2165884L, usb.pid)
        assertEquals(1, usb.usbOnline)
        assertEquals("PD", usb.realType)
        assertEquals(2819000L, usb.ibus)
        assertEquals(4438000L, usb.vbus)
        assertEquals(25, usb.usbTemp)
        assertEquals(3000000L, usb.usbIcl)
        assertEquals(10, usb.wiredLevel)
        assertEquals(0, usb.thermalFcc)

        assertEquals(2.819, usb.ibusA, 1e-9)
        assertEquals(4.438, usb.vbusV, 1e-9)
        assertEquals(12.51, usb.inputPowerW, 0.01)
    }

    @Test
    fun parsesChargerLine() {
        val entry = LogParser.parseLine(chargerLine)
        assertTrue(entry is ChargerEvent)
        val event = entry as ChargerEvent

        assertEquals("2026-12-21 01:57:16", event.ts)
        assertEquals(1797818236L, event.epochSec)
        assertEquals(2165879L, event.pid)
        assertEquals(1, event.usbIn)
        assertEquals(0, event.wlsIn)

        val unplug = LogParser.parseLine(
            "[2026-12-21 02:08:34][2166557][mpower][charger] usb_in = 0, wls_in = 0",
        ) as ChargerEvent
        assertEquals(0, unplug.usbIn)
    }

    @Test
    fun placeholderTtfAndTteAreInvalid() {
        val line = fuelGaugeLine
            .replace("<TTF=3600>", "<TTF=$INVALID_TTF_TTE_PLACEHOLDER>")
            .replace("<TTE=3932100>", "<TTE=$INVALID_TTF_TTE_PLACEHOLDER>")
        val fg = LogParser.parseLine(line) as FuelGaugeSample

        assertEquals(INVALID_TTF_TTE_PLACEHOLDER, fg.ttf)
        assertEquals(INVALID_TTF_TTE_PLACEHOLDER, fg.tte)
        assertFalse(fg.ttfValid)
        assertFalse(fg.tteValid)
        assertNull(fg.ttfMin)
    }

    @Test
    fun validTtfAndTteAreReported() {
        val line = fuelGaugeLine
            .replace("<TTF=3600>", "<TTF=7320>")
            .replace("<TTE=3932100>", "<TTE=400440>")
        val fg = LogParser.parseLine(line) as FuelGaugeSample

        assertTrue(fg.ttfValid)
        assertTrue(fg.tteValid)
        assertEquals(122, fg.ttfMin)
    }

    @Test
    fun malformedLinesReturnNullWithoutThrowing() {
        val malformed = listOf(
            "",
            "   ",
            "not a log line at all",
            // 截断 / 缺字段
            "[2026-12-21 01:57:21][2165884][mpower][fuelgauge] <ui_soc=49><status=Charging>",
            "[2026-12-21 01:57:21][2165884][mpower][fuelgauge] <ui_soc=49><status=Charging><health=Good><ibat=1830000><vbat=4240000><tbat=27><remaining_cap=1176><cycle=1310><TTF=3600><TTE=3932100><lpd_en=1>",
            "[2026-12-21 01:57:21][2165884][mpower][chg_usb] <usb_online=1><real_type=PD><ibus=2819000>",
            "[2026-12-21 01:57:16][2165879][mpower][charger] usb_in = 1",
            // 非法时间
            "[2026-13-45 99:99:99][2165884][mpower][fuelgauge] <ui_soc=49><status=Charging><health=Good><ibat=1830000><vbat=4240000><tbat=27><remaining_cap=1176><cycle=1310><TTF=3600><TTE=3932100><lpd_en=1><lpd_sta=0>",
            // 未知模块
            "[2026-12-21 01:57:21][2165884][mpower][thermal] <ui_soc=49>",
            // 行尾多余内容
            "$fuelGaugeLine extra",
            // 数字溢出
            fuelGaugeLine.replace("<ui_soc=49>", "<ui_soc=99999999999999999999>"),
            fuelGaugeLine.replace("[2165884]", "[99999999999999999999]"),
        )

        for (line in malformed) {
            val result = try {
                LogParser.parseLine(line)
            } catch (t: Throwable) {
                throw AssertionError("parseLine threw on malformed input: $line", t)
            }
            assertNull("expected null for: $line", result)
        }
    }

    @Test
    fun parseLineDoesNotThrowOnRandomGarbage() {
        val samples = listOf(
            "[]",
            "[][][]",
            "[2026-12-21 01:57:21][1][mpower]",
            "[2026-12-21 01:57:21][1][mpower][charger] usb_in = x, wls_in = 0",
            "<ui_soc=49>",
        )
        for (line in samples) {
            assertNull(LogParser.parseLine(line))
        }
    }

    @Test
    fun lastSampleInLogParsesAsExpected() {
        // 日志中 status=Full 的一行：TTF 有效、TTE 占位
        val line = "[2026-12-21 02:40:31][2168207][mpower][fuelgauge] " +
            "<ui_soc=86><status=Full><health=Good><ibat=367000><vbat=4500000>" +
            "<tbat=28><remaining_cap=2066><cycle=1310><TTF=1980><TTE=3932100>" +
            "<lpd_en=1><lpd_sta=0>"
        val entry = LogParser.parseLine(line)
        assertNotNull(entry)
        val fg = entry as FuelGaugeSample
        assertEquals("Full", fg.status)
        assertEquals(2066, fg.remainingCap)
        assertEquals(0.367, fg.i, 1e-9)
        assertEquals(4.5, fg.v, 1e-9)
        assertTrue(fg.ttfValid)
        assertFalse(fg.tteValid)
        assertEquals(33, fg.ttfMin)
    }
}
