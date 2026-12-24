package com.batteryscout.app

import com.batteryscout.app.data.update.GitHubUpdateRepository
import com.batteryscout.app.data.update.UpdateCheckResult
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class UpdateMetadataTest {
    private val name = "Battery-Scout-0.2.0.apk"
    private val releases = "https://github.com/Pius-x/battery-scout/releases"
    private val url = "$releases/download/v0.2.0/$name"
    private val hash = "Ab09".repeat(16)

    private fun apk() = JSONObject()
        .put("name", name)
        .put("state", "uploaded")
        .put("browser_download_url", url)
        .put("size", 5_767_168)
        .put("digest", "sha256:$hash")

    private fun check(vararg assets: JSONObject, current: String = "0.1.0"): UpdateCheckResult = runBlocking {
        val release = JSONObject()
            .put("tag_name", "v0.2.0")
            .put("published_at", "2026-12-24T09:00:00Z")
            .put("body", "## 更新说明\n- 新增：电池曲线")
            .put("assets", JSONArray().apply { assets.forEach { put(it) } })
        GitHubUpdateRepository { release.toString() }.checkLatest(current)
    }

    @Test
    fun selectsExactApkAndReadsItsMetadata() {
        val other = apk().put("name", "debug.apk").put("size", 1_000_000)
        val info = (check(other, apk()) as UpdateCheckResult.Available).info
        assertEquals("0.2.0", info.versionName)
        assertEquals("$releases/tag/v0.2.0", info.releaseUrl)
        assertEquals(url, info.apkUrl)
        assertEquals(5_767_168L, info.apkBytes)
        assertEquals(5.5, info.apkSizeMb, 0.001)
        assertEquals(hash.lowercase(), info.sha256)
        assertEquals("2026-12-24", info.publishedAt)
        assertEquals("电池曲线", info.changelog.single().text)
    }

    @Test
    fun onlyNewerReleaseNeedsValidMetadata() {
        assertEquals(UpdateCheckResult.UpToDate, check(current = "0.2.0"))
        assertEquals(UpdateCheckResult.Unavailable, check())
        for (asset in listOf(
            apk().put("name", "Battery-Scout-0.1.0.apk"),
            apk().put("state", "starter"),
            apk().apply { remove("digest") },
            apk().put("digest", "sha512:$hash"),
            apk().put("digest", "sha256:${hash.drop(1)}"),
            apk().put("digest", "sha256:${hash.drop(1)}z"),
            apk().put("size", 0),
            apk().put("size", 5_767_168.5),
            apk().put("size", 4_294_967_296L),
        )) assertEquals(UpdateCheckResult.Unavailable, check(asset))
    }

    @Test
    fun rejectsAnythingButCanonicalDownloadUrl() {
        for (invalid in listOf(
            url.replace("https:", "http:"),
            url.replace("github.com", "github.com.example.org"),
            url.replace("Pius-x", "other"),
            url.replace("v0.2.0", "v0.1.0"),
            url.replace(name, "debug.apk"),
            "$url?redirect=x", "$url#fragment",
        )) {
            assertEquals(invalid, UpdateCheckResult.Unavailable, check(apk().put("browser_download_url", invalid)))
        }
    }
}
