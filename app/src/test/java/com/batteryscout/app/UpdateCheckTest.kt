package com.batteryscout.app

import com.batteryscout.app.data.update.GitHubUpdateRepository
import com.batteryscout.app.data.update.UpdateCheckResult
import com.batteryscout.app.data.update.latestTagForStatus
import com.batteryscout.app.data.update.releaseChanges
import com.batteryscout.app.ui.UpdateUiState
import java.net.SocketTimeoutException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckTest {
    @Test
    fun manualCheckRecognizesNewerNumericVersionWithoutOfferingMissingApk() = runBlocking {
        var calls = 0
        val repository = GitHubUpdateRepository {
            calls++
            latestTagForStatus(200) { "v0.10.0" }
        }
        val initial = UpdateUiState(currentVersionName = "0.9.9", currentVersionCode = 1)
        assertEquals(0, calls)
        assertNull(initial.result)
        assertFalse(initial.hasUpdate)

        val state = initial.copy(result = repository.checkLatest(initial.currentVersionName))
        assertEquals(1, calls)
        assertEquals(UpdateCheckResult.Unavailable, state.result)
        assertFalse(state.hasUpdate)
        assertNull(state.latest)
        assertEquals("0.9.9", state.displayVersionName)
        assertEquals(1, state.displayVersionCode)
    }

    @Test
    fun equalOrOlderReleaseIsUpToDate() = runBlocking {
        val repository = GitHubUpdateRepository { "1.2.0" }
        for (current in listOf("1.2", "v1.2.0", "1.2.1", "2.0.0")) {
            assertEquals(UpdateCheckResult.UpToDate, repository.checkLatest(current))
        }
    }

    @Test
    fun noReleaseIsDistinctFromCurrentAndFailed() = runBlocking {
        val repository = GitHubUpdateRepository { latestTagForStatus(404) { error("不应解析错误响应") } }
        assertEquals(UpdateCheckResult.NoRelease, repository.checkLatest("0.1.0"))
        for (status in listOf(403, 429, 500)) {
            val failed = GitHubUpdateRepository { latestTagForStatus(status) { error("不应解析错误响应") } }
            assertEquals(UpdateCheckResult.Failed, failed.checkLatest("0.1.0"))
        }
    }

    @Test
    fun invalidVersionsAreNotReportedAsCurrent() = runBlocking {
        for (tag in listOf("", "latest", "v1.2.3-beta", "1.2.invalid", "v1.2.999999999999")) {
            assertEquals(UpdateCheckResult.Failed, GitHubUpdateRepository { tag }.checkLatest("0.1.0"))
        }
        assertEquals(UpdateCheckResult.Failed, GitHubUpdateRepository { "1.0.0" }.checkLatest(""))
    }

    @Test
    fun timeoutAllowsManualRetryWithoutAutomaticRequest() = runBlocking {
        var calls = 0
        val repository = GitHubUpdateRepository {
            if (++calls == 1) throw SocketTimeoutException()
            "v0.1.1"
        }
        assertEquals(UpdateCheckResult.Failed, repository.checkLatest("0.1.0"))
        assertEquals(1, calls)
        assertEquals(UpdateCheckResult.Unavailable, repository.checkLatest("0.1.0"))
        assertEquals(2, calls)
    }

    @Test
    fun notesSkipHeadingsAndBoundTheSummary() {
        val body = "## 版本说明\n\n- **修复**：电量显示\n**Full Changelog**: https://github.com/\n" +
            ("x".repeat(150) + "\n").repeat(8)
        val changes = releaseChanges(body)
        assertEquals(5, changes.size)
        assertEquals("修复", changes.first().tag)
        assertEquals("电量显示", changes.first().text)
        assertTrue(changes.drop(1).all { it.text == "x".repeat(120) })
    }
}
