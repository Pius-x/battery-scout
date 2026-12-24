package com.batteryscout.app.data.update

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

private const val REPOSITORY = "Pius-x/battery-scout"
private const val LATEST_RELEASE = "https://api.github.com/repos/$REPOSITORY/releases/latest"

data class UpdateChange(val tag: String, val text: String)

data class UpdateInfo(
    val versionName: String,
    val releaseUrl: String,
    // 保留旧版 UpdateSheet 和 UpdateBanner 的展示字段。
    val apkSizeMb: Double = 0.0,
    val publishedAt: String = "",
    val changelog: List<UpdateChange> = emptyList(),
    val apkUrl: String = "",
    val apkBytes: Long = 0L,
    val sha256: String = "",
)

sealed interface UpdateCheckResult {
    data class Available(val info: UpdateInfo) : UpdateCheckResult
    data object Unavailable : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
    data object NoRelease : UpdateCheckResult
    data object Failed : UpdateCheckResult
}

fun interface UpdateRepository {
    suspend fun checkLatest(currentVersionName: String): UpdateCheckResult
}

class GitHubUpdateRepository(
    // 保留旧的裸标签注入方式；只有完整的 release JSON 才能提供可下载的更新。
    private val fetchLatestTag: () -> String? = ::requestLatestRelease,
) : UpdateRepository {
    override suspend fun checkLatest(currentVersionName: String): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val response = fetchLatestTag() ?: return@withContext UpdateCheckResult.NoRelease
            val release = if (response.trimStart().startsWith('{')) JSONObject(response) else null
            val tag = release?.getString("tag_name") ?: response
            val current = versionParts(currentVersionName) ?: return@withContext UpdateCheckResult.Failed
            val latest = versionParts(tag) ?: return@withContext UpdateCheckResult.Failed
            val index = latest.indices.firstOrNull { latest[it] != current[it] }
            if (index == null || latest[index] < current[index]) return@withContext UpdateCheckResult.UpToDate

            val info = release?.updateInfo(tag) ?: return@withContext UpdateCheckResult.Unavailable
            UpdateCheckResult.Available(info)
        } catch (_: IOException) {
            UpdateCheckResult.Failed
        } catch (_: JSONException) {
            UpdateCheckResult.Failed
        } catch (_: SecurityException) {
            UpdateCheckResult.Failed
        }
    }
}

private const val MAX_APK_BYTES = 200L * 1024 * 1024
private val digestPattern = Regex("sha256:([0-9a-fA-F]{64})")

private fun JSONObject.updateInfo(tag: String): UpdateInfo? {
    val version = tag.removePrefix("v").removePrefix("V")
    val filename = "Battery-Scout-$version.apk"
    val url = "https://github.com/$REPOSITORY/releases/download/$tag/$filename"
    val assets = optJSONArray("assets") ?: return null
    for (index in 0 until assets.length()) {
        val asset = assets.optJSONObject(index) ?: continue
        if (asset.opt("name") != filename || asset.opt("browser_download_url") != url) continue
        if (asset.has("state") && asset.opt("state") != "uploaded") continue
        val bytes = when (val size = asset.opt("size")) {
            is Int -> size.toLong()
            is Long -> size
            else -> continue
        }
        if (bytes !in 65_536L..MAX_APK_BYTES) continue
        val digest = asset.opt("digest") as? String ?: continue
        val hash = digestPattern.matchEntire(digest)?.groupValues?.get(1) ?: continue
        return UpdateInfo(
            versionName = version,
            releaseUrl = "https://github.com/$REPOSITORY/releases/tag/$tag",
            apkSizeMb = kotlin.math.round(bytes * 10.0 / (1024 * 1024)) / 10.0,
            publishedAt = (opt("published_at") as? String).orEmpty().substringBefore('T'),
            changelog = releaseChanges((opt("body") as? String).orEmpty()),
            apkUrl = url,
            apkBytes = bytes,
            sha256 = hash.lowercase(),
        )
    }
    return null
}

internal fun releaseChanges(body: String): List<UpdateChange> = body.lineSequence()
    .map { it.trim().trimStart('-', '*', '+', '•', ' ').replace("**", "") }
    .filter { it.isNotBlank() && !it.startsWith('#') && !it.startsWith("Full Changelog:", ignoreCase = true) }
    .take(5)
    .map { line ->
        val tag = listOf("新增", "优化", "修复").firstOrNull { line.startsWith(it) } ?: "更新"
        val text = line.removePrefix(tag).trimStart('：', ':', ' ')
        UpdateChange(tag, text.take(120))
    }
    .toList()

// 只接受稳定版数字标签，避免把无法识别的版本误报为「已是最新」。
private val versionPattern = Regex("""[vV]?([0-9]+)\.([0-9]+)(?:\.([0-9]+))?""")

private fun versionParts(version: String): List<Int>? {
    val match = versionPattern.matchEntire(version) ?: return null
    return match.groupValues.drop(1).map { it.ifEmpty { "0" }.toIntOrNull() ?: return null }
}

private fun requestLatestRelease(): String? {
    val connection = URL(LATEST_RELEASE).openConnection() as HttpsURLConnection
    try {
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        connection.useCaches = false
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "BatteryScout")
        return latestTagForStatus(connection.responseCode) {
            connection.inputStream.bufferedReader().use { it.readText() }
        }
    } finally {
        connection.disconnect()
    }
}

internal fun latestTagForStatus(status: Int, readTag: () -> String): String? = when (status) {
    HttpURLConnection.HTTP_OK -> readTag()
    HttpURLConnection.HTTP_NOT_FOUND -> null
    else -> throw IOException("HTTP $status")
}
