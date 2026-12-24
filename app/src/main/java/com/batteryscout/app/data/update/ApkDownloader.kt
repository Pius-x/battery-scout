package com.batteryscout.app.data.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.SocketTimeoutException
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val MAX_BYTES = 200L * 1024 * 1024
private const val MAX_REDIRECTS = 5
private val downloadLock = Mutex()
private val shaPattern = Regex("[0-9a-fA-F]{64}")
private val allowedHosts = setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com")

class ApkDownloader(context: Context) {
    private val app = context.applicationContext
    val target = File(app.cacheDir, "updates/update.apk")

    suspend fun download(info: UpdateInfo, onProgress: (Float) -> Unit): File =
        apkIo("下载更新失败，请检查网络和存储空间") {
            downloadLock.withLock {
                checkMetadata(info)
                val directory = File(app.cacheDir, "updates")
                if (!directory.mkdirs() && !directory.isDirectory) throw ApkError("无法创建更新目录")
                // 临时文件也使用 .apk 后缀，供 PackageManager 在替换前解析。
                val temp = File.createTempFile("update-", ".apk", directory)
                try {
                    fetch(info, temp, onProgress)
                    onProgress(1f)
                    verify(temp, info)
                    currentCoroutineContext().ensureActive()
                    Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                    target
                } finally {
                    temp.delete()
                }
            }
        }

    suspend fun verify(file: File, info: UpdateInfo): Unit = apkIo("无法校验安装包，请重新下载") {
        checkMetadata(info)
        if (!file.isFile || file.length() != info.apkBytes) throw ApkError("安装包不存在或大小不符")
        file.inputStream().use { checkApkDigest(it, info.apkBytes, info.sha256) }
        currentCoroutineContext().ensureActive()
        checkPackage(file, info.versionName)
    }

    private suspend fun fetch(info: UpdateInfo, file: File, onProgress: (Float) -> Unit) {
        var uri = apkUri(info.apkUrl)
        onProgress(0f)
        val context = currentCoroutineContext()
        for (hop in 0..MAX_REDIRECTS) {
            context.ensureActive()
            val connection = uri.toURL().openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 10_000
                connection.readTimeout = 20_000
                connection.useCaches = false
                connection.setRequestProperty("Accept-Encoding", "identity")
                connection.setRequestProperty("User-Agent", "BatteryScout")
                when (val status = runInterruptible { connection.responseCode }) {
                    301, 302, 303, 307, 308 -> {
                        if (hop == MAX_REDIRECTS) throw ApkError("安装包下载跳转次数过多")
                        val location = connection.getHeaderField("Location") ?: throw ApkError("缺少下载跳转地址")
                        uri = apkUri(location, uri)
                    }
                    200 -> {
                        val length = connection.contentLengthLong
                        if (length >= 0 && length != info.apkBytes) throw ApkError("安装包下载大小与发布信息不符")
                        runInterruptible {
                            connection.inputStream.use { input ->
                                file.outputStream().use { output ->
                                    readApk(input, info.apkBytes, context) { buffer, count, total ->
                                        output.write(buffer, 0, count)
                                        onProgress((total.toFloat() / info.apkBytes).coerceAtMost(0.99f))
                                    }
                                }
                            }
                        }
                        return
                    }
                    else -> throw ApkError("下载更新失败（HTTP $status）")
                }
            } finally {
                connection.disconnect()
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun checkPackage(file: File, versionName: String) {
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val manager = app.packageManager
        val archive = manager.getPackageArchiveInfo(file.absolutePath, flags) ?: throw ApkError("安装包损坏或签名无效")
        if (archive.packageName != app.packageName) throw ApkError("安装包与当前应用的包名不一致")
        val installed = manager.getPackageInfo(app.packageName, flags)
        val signers = archive.currentSigners()
        if (signers.isEmpty() || signers != installed.currentSigners()) throw ApkError("安装包与当前应用的签名不一致")
        if (archive.versionName != versionName) throw ApkError("安装包版本名与发布信息不符")
        if (!isNewerApkVersion(versionName, installed.versionName) || archive.code() <= installed.code()) {
            throw ApkError("安装包版本名和版本号必须高于当前版本")
        }
    }

    @Suppress("DEPRECATION")
    private fun PackageInfo.currentSigners(): Set<Signature> =
        if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners?.toSet().orEmpty()
        else signatures?.toSet().orEmpty()

    @Suppress("DEPRECATION")
    private fun PackageInfo.code(): Long = if (Build.VERSION.SDK_INT >= 28) longVersionCode else versionCode.toLong()
}

private class ApkError(message: String, cause: Throwable? = null) : IOException(message, cause)

private suspend fun <T> apkIo(message: String, block: suspend () -> T): T = withContext(Dispatchers.IO) {
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        when (e) {
            is ApkError -> throw e
            is SocketTimeoutException -> throw ApkError("下载更新超时，请重试", e)
            else -> throw ApkError(message, e)
        }
    }
}

private fun checkMetadata(info: UpdateInfo) {
    if (info.apkBytes !in 1..MAX_BYTES) throw ApkError("安装包大小无效或超过 200 MiB")
    if (!shaPattern.matches(info.sha256)) throw ApkError("安装包 SHA-256 格式无效")
}

internal fun apkUri(value: String, base: URI? = null): URI {
    val uri = try {
        val parsed = URI(value)
        base?.resolve(parsed) ?: parsed
    } catch (e: java.net.URISyntaxException) {
        throw ApkError("安装包下载地址格式无效", e)
    }
    if (value.isBlank() || !uri.scheme.equals("https", ignoreCase = true) ||
        uri.host?.lowercase() !in allowedHosts || uri.rawUserInfo != null ||
        (uri.port != -1 && uri.port != 443)
    ) throw ApkError("安装包下载地址不受信任")
    return uri
}

internal fun isNewerApkVersion(candidate: String, installed: String?): Boolean {
    fun parts(name: String?): List<Int>? {
        val values = name?.split('.') ?: return null
        if (values.size !in 2..3) return null
        return values.map { part ->
            if (part.any { it !in '0'..'9' }) return null
            part.toIntOrNull() ?: return null
        }
    }
    val next = parts(candidate) ?: return false
    val current = parts(installed) ?: return false
    for (i in 0..2) {
        val comparison = (next.getOrElse(i) { 0 }).compareTo(current.getOrElse(i) { 0 })
        if (comparison != 0) return comparison > 0
    }
    return false
}

internal suspend fun checkApkDigest(input: InputStream, size: Long, sha256: String) {
    val digest = MessageDigest.getInstance("SHA-256")
    readApk(input, size, currentCoroutineContext()) { buffer, count, _ -> digest.update(buffer, 0, count) }
    val actual = digest.digest().joinToString("") { "%02x".format(it) }
    if (!actual.equals(sha256, ignoreCase = true)) throw ApkError("安装包 SHA-256 校验失败，请重新下载")
}

private inline fun readApk(
    input: InputStream,
    size: Long,
    context: kotlin.coroutines.CoroutineContext,
    consume: (ByteArray, Int, Long) -> Unit,
) {
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        context.ensureActive()
        val count = input.read(buffer)
        context.ensureActive()
        if (count < 0) break
        total += count
        if (total > size) throw ApkError("安装包超过声明大小")
        consume(buffer, count, total)
    }
    if (total != size) throw ApkError("安装包不完整，请重新下载")
}
