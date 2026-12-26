package com.batteryscout.app

import androidx.test.platform.app.InstrumentationRegistry
import com.batteryscout.app.data.SettingsStore
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

class ReportHistoryTest {
    @Test fun reportsSurviveReopeningAndRespectScope() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = SettingsStore(context, scope)
            for (index in 1..4) {
                store.saveAiReport("sample", SettingsStore.SavedAiReport(false, "same", "$index", "**$index**"))
            }
            store.saveAiReport("sample", SettingsStore.SavedAiReport(true, "trend", "5", "trend"))
            val reopened = SettingsStore(context, scope)
            assertEquals(listOf("**4**", "**3**", "**2**"), reopened.aiReports("sample",false).first().map { it.markdown })
            assertTrue(reopened.aiReports("other",false).first().isEmpty())
            assertEquals("trend", reopened.aiReports("sample",true).first().first().markdown)
        } finally {
            scope.cancel()
        }
    }
}
