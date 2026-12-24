package com.batteryscout.app

import com.batteryscout.app.data.BatteryAnalyzer
import com.batteryscout.app.data.LogTime
import com.batteryscout.app.data.model.LogFile
import com.batteryscout.app.ui.components.Format
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LogTimeTest {
    private fun sample(time: String) = "[$time][1][mpower][fuelgauge] <ui_soc=50><status=Discharging>" +
        "<health=Good><ibat=-1000000><vbat=4000000><tbat=28><remaining_cap=1500><cycle=9>" +
        "<TTF=60><TTE=60><lpd_en=1><lpd_sta=0>"

    @Test
    fun eventBoundsIgnoreFileDatesAndOrderingAcrossNewYear() {
        val data = BatteryAnalyzer.analyze(listOf(
            LogFile("a", sample("2026-12-31 16:01:00") + "\n[2026-12-31 16:01:02][1][mpower][other] tail", 1000),
            LogFile("b", sample("2026-12-31 15:59:00") + "\n[2026-12-31 15:58:59][1][mpower][charger] usb_in = 1, wls_in = 0"),
            LogFile("mbattery_charger_log_2028_01_01", "bad", 2000),
        ))
        assertEquals("2026-12-31 23:58:59 → 2027-01-01 00:01:02", data.summary.timeRange)
        assertEquals(123L, data.summary.spanSeconds)
        assertEquals("2027-01-01 00:01:00", data.summary.latest.ts)
        assertEquals(listOf("2026-12-31", "2027-01-01"), data.days.map { it.day })
        assertEquals(listOf(1, 1), data.days.map { it.disMin })
        assertEquals("12-31 23:59 → 01-01 00:01", Format.sessionRange("12-31 23:59", "01-01 00:01"))
    }

    @Test
    fun onlyMissingEventsAllowFileFallback() {
        val modified = checkNotNull(LogTime.parseUtc("2026-01-01 20:00:01")) * 1000
        val data = BatteryAnalyzer.analyze(listOf(LogFile("mbattery_charger_log_2025_01_01", "", modified)))
        assertEquals("2026-01-02 04:00:01", data.summary.timeRange)
        assertEquals(0L, data.summary.spanSeconds)
        assertEquals("—", BatteryAnalyzer.analyze(emptyList()).summary.timeRange)
        assertNull(LogTime.parseUtc("2026-02-29 12:00:00"))
        assertNull(LogTime.parseUtc("2026-01-01 24:00:00"))
    }
}
