package com.batteryscout.app.data

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import com.batteryscout.app.SyncNotifications
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Duration
import java.io.File
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import androidx.core.util.AtomicFile

/** 前台刷新和系统任务共用一把锁，避免旧目录的结果覆盖新目录。 */
class LogSync(private val context: Context, private val store: SettingsStore) {
    private val repository = LogRepository(context, store)

    // 缓存仅保存应用自己生成的分析结果，不从授权目录反序列化对象。
    private val cache by lazy { AtomicFile(File(context.cacheDir, "analysis-v5")) }

    suspend fun cached(source: String): LoadedLogs? = withContext(Dispatchers.IO) {
        lock.withLock {
            if (context.contentResolver.persistedUriPermissions.none { it.isReadPermission && it.uri.toString() == source }) {
                return@withLock null
            }
            runCatching {
                ObjectInputStream(cache.openRead().buffered()).use { input ->
                    if (input.readUTF() == source) input.readObject() as LoadedLogs else null
                }
            }.getOrNull()
        }
    }

    private fun saveCache(source: String, logs: LoadedLogs) {
        val stream = cache.startWrite()
        try {
            val output = ObjectOutputStream(stream.buffered())
            output.writeUTF(source)
            output.writeObject(logs)
            output.flush()
            cache.finishWrite(stream)
        } catch (e: Exception) {
            cache.failWrite(stream)
            throw e
        }
    }

    suspend fun read(uri: Uri? = null, background: Boolean = false): LoadedLogs? = withContext(Dispatchers.IO) {
        lock.withLock {
            val settings = store.current()
            if (background && (!settings.syncOn || settings.treeUri == null)) return@withLock null
            val logs = if (uri == null) repository.load() else repository.selectDirectory(uri)
            val source = uri?.toString() ?: settings.treeUri ?: return@withLock logs
            val days = store.saveHistory(source, logs.data.trend)
            val summary = logs.data.summary.copy(resistanceBaseline = TrendCalculator.resistanceBaseline(days))
            val result = logs.copy(data = logs.data.copy(trend = days, summary = summary))
            runCatching { saveCache(source, result) }.onFailure {
                android.util.Log.w("LogSync", "无法保存分析缓存", it)
            }
            result
        }
    }

    suspend fun schedule() = withContext(Dispatchers.IO) {
        val settings = store.current()
        val scheduler = checkNotNull(context.getSystemService(JobScheduler::class.java))
        if (!settings.syncOn || settings.treeUri == null) {
            scheduler.cancel(JOB_ID)
        } else if (scheduler.getPendingJob(JOB_ID) == null) {
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, LogSyncService::class.java))
                .setPeriodic(Duration.ofDays(1).toMillis())
                .setPersisted(true)
                .build()
            check(scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS) { "系统未能安排后台同步" }
        }
    }

    private companion object {
        const val JOB_ID = 101
        val lock = Mutex()
    }
}

class LogSyncService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val store by lazy { SettingsStore(application, scope) }
    private var task: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        task = scope.launch {
            val message = try {
                val logs = LogSync(application, store).read(background = true)
                logs?.let { "已同步 ${it.data.summary.files} 个日志文件" }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                "日志同步失败，请检查目录和读取权限"
            }
            if (message != null) SyncNotifications.post(application, message)
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        task?.cancel()
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
