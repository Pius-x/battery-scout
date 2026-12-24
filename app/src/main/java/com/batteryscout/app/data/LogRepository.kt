package com.batteryscout.app.data

import android.content.Context
import android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.batteryscout.app.data.model.BatteryData
import com.batteryscout.app.data.model.LogFile
import com.batteryscout.app.data.model.LogFileInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream

/** 数据和清单总是来自同一次读取。 */
data class LoadedLogs(val data: BatteryData, val files: List<LogFileInfo>) : java.io.Serializable

class LogRepository(context: Context, private val settingsStore: SettingsStore) {
    private val app = context.applicationContext
    private val resolver = app.contentResolver

    suspend fun load(): LoadedLogs = readLogs {
        val tree = Uri.parse(checkNotNull(settingsStore.current().treeUri))
        if (!hasGrant(tree)) throw SecurityException()
        readTree(tree)
    }

    /** 先用临时授权完整读取并校验，再持久化。失败时不替换正在使用的目录。 */
    suspend fun selectDirectory(uri: Uri): LoadedLogs = readLogs {
        val previous = settingsStore.current().treeUri?.let { Uri.parse(it) }
        val loaded = readTree(uri)
        val label = directoryLabel(uri)
        val alreadyGranted = hasGrant(uri)
        currentCoroutineContext().ensureActive()
        withContext(NonCancellable) {
            resolver.takePersistableUriPermission(uri, FLAG_GRANT_READ_URI_PERMISSION)
            try {
                if (!hasGrant(uri)) throw SecurityException()
                settingsStore.setLogDir(uri.toString(), label)
            } catch (e: Exception) {
                if (!alreadyGranted) release(uri)
                throw e
            }
            if (previous != null && previous != uri) release(previous)
        }
        loaded
    }

    private fun directoryLabel(tree: Uri): String {
        val id = DocumentsContract.getTreeDocumentId(tree)
        val root = DocumentsContract.buildDocumentUriUsingTree(tree, id)
        val name = try {
            resolver.query(root, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        } catch (_: RuntimeException) {
            null // 目录名仅用于展示，不影响已读取的日志。
        }
        return name?.takeIf { it.isNotBlank() } ?: id.ifBlank { "已选日志目录" }
    }

    private fun hasGrant(uri: Uri) = resolver.persistedUriPermissions.any {
        it.uri == uri && it.isReadPermission
    }

    private fun release(uri: Uri) {
        // 旧目录可能已被撤权，清理失败不能把已保存的新目录报告为选择失败。
        try {
            resolver.releasePersistableUriPermission(uri, FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: RuntimeException) {
            // 部分提供方已不存在。
        }
    }

    private suspend fun readLogs(block: suspend () -> LoadedLogs): LoadedLogs = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: LogError) {
            throw e
        } catch (e: SecurityException) {
            throw LogError("无法读取或保留目录授权，请重新选择日志目录", e)
        } catch (e: Exception) {
            throw LogError("无法读取日志或保存设置，请检查目录是否可用后重试", e)
        }
    }

    private suspend fun readTree(tree: Uri): LoadedLogs {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_LAST_MODIFIED)
        data class Source(val name: String, val uri: Uri, val modified: Long?)
        val documents = mutableListOf<Source>()
        val cursor = resolver.query(children, columns, null, null, null)
            ?: throw LogError("无法列出目录内容，请重新选择日志目录")
        cursor.use {
            val idColumn = it.getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID)
            val nameColumn = it.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME)
            val typeColumn = it.getColumnIndexOrThrow(Document.COLUMN_MIME_TYPE)
            val modifiedColumn = it.getColumnIndex(Document.COLUMN_LAST_MODIFIED)
            while (it.moveToNext()) {
                val name = it.getString(nameColumn) ?: continue
                if (!name.startsWith(PREFIX) || it.getString(typeColumn) == Document.MIME_TYPE_DIR) continue
                val uri = DocumentsContract.buildDocumentUriUsingTree(tree, it.getString(idColumn))
                val modified = if (modifiedColumn >= 0 && !it.isNull(modifiedColumn)) it.getLong(modifiedColumn) else null
                documents += Source(name, uri, modified)
            }
            if (it.extras.getBoolean(DocumentsContract.EXTRA_LOADING) || it.extras.containsKey(DocumentsContract.EXTRA_ERROR)) {
                throw LogError("目录内容未完整加载，请稍后刷新")
            }
        }
        if (documents.isEmpty()) throw LogError("此目录中没有 ${PREFIX} 开头的日志，请选择日志所在文件夹")

        var remaining = MAX_CHARS
        val logs = documents.sortedBy { it.name }.map { (name, uri, modified) ->
            currentCoroutineContext().ensureActive()
            val stream = resolver.openInputStream(uri) ?: throw LogError("无法打开日志：$name")
            val text = readText(stream, remaining)
            remaining -= text.length
            LogFile(name, text.removePrefix("\uFEFF"), modified)
        }
        return analyze(logs)
    }

    // 分块检查实际读取量，不依赖提供方可空或过期的文件大小；超限不做截断分析。
    private suspend fun readText(stream: InputStream, remaining: Int): String = stream.bufferedReader().use { reader ->
        val buffer = CharArray(DEFAULT_BUFFER_SIZE)
        val text = StringBuilder()
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = reader.read(buffer)
            if (count < 0) break
            if (text.length + count > remaining) throw LogError("日志总量过大，请分批选择较小的日志目录")
            text.append(buffer, 0, count)
        }
        text.toString()
    }

    private suspend fun analyze(logs: List<LogFile>): LoadedLogs {
        currentCoroutineContext().ensureActive()
        val data = BatteryAnalyzer.analyze(logs)
        if (data.summary.fgRows == 0) {
            val hint = if (data.summary.firstTs.isBlank()) "" else "参考范围：${data.summary.timeRange}"
            throw LogError("没有可解析的电池采样，请检查 Flyme 日志内容。$hint")
        }
        val files = logs.map { file ->
            LogFileInfo(name = file.name, lines = file.content.lineSequence().count { it.isNotBlank() }, isLog = true)
        }
        return LoadedLogs(data, files)
    }

    private class LogError(message: String, cause: Throwable? = null) : IOException(message, cause)

    private companion object {
        const val PREFIX = "mbattery_charger_log_"
        const val MAX_CHARS = 16 * 1024 * 1024
    }
}
