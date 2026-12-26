package com.batteryscout.app.ui

import android.app.Application
import com.batteryscout.app.data.DeepSeek
import com.batteryscout.app.data.AnalysisFailure
import com.batteryscout.app.data.LogTime
import android.net.Uri
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.batteryscout.app.data.LoadedLogs
import com.batteryscout.app.data.LogSync
import com.batteryscout.app.data.update.GitHubUpdateRepository
import com.batteryscout.app.data.update.ApkDownloader
import com.batteryscout.app.data.update.UpdateCheckResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.asStateFlow
import com.batteryscout.app.data.SettingsStore
import com.batteryscout.app.data.model.BatteryData
import com.batteryscout.app.data.model.LogFileInfo
import com.batteryscout.app.data.model.TrendDay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BatteryUiState(
    val source: String? = null,
    val replacement: Long? = null,
    val loading: Boolean = true,
    val data: BatteryData? = null,
    val designCapacity: Int = SettingsStore.DEFAULT_DESIGN_CAPACITY,
    val logDir: String = SettingsStore.DEFAULT_LOG_DIR,
    val syncOn: Boolean = false,
    val needsDirectory: Boolean = true,
    val lastSync: String? = null,
    val history: List<TrendDay> = emptyList(),
    val logFiles: List<LogFileInfo> = emptyList(),
    val error: String? = null,
)

class BatteryViewModel(
    application: Application,
    private val logLoader: (suspend () -> LoadedLogs)?,
) : AndroidViewModel(application) {
    constructor(application: Application) : this(application, null)

    private val store = SettingsStore(application, viewModelScope)
    private val sync = LogSync(application, store)
    private val logs = MutableStateFlow(BatteryUiState())
    private val messages = Channel<String>(Channel.BUFFERED)
    val events = messages.receiveAsFlow()
    private val updates = GitHubUpdateRepository()
    private val version = MutableStateFlow(application.packageManager.getPackageInfo(application.packageName, 0).let {
        UpdateUiState(it.versionName.orEmpty(), PackageInfoCompat.getLongVersionCode(it).toInt())
    })
    val updateState = version.asStateFlow()

    private val downloader = ApkDownloader(application)
    private var downloadJob: Job? = null

    fun showUpdateSheet(open: Boolean) {
        version.update { it.copy(sheetOpen = open) }
    }

    fun checkUpdate() {
        val current = version.value
        if (current.checking) return
        if (current.hasUpdate && current.downloadError == null) {
            showUpdateSheet(true)
            return
        }
        version.value = current.copy(checking = true, result = null, downloadError = null)
        viewModelScope.launch {
            val result = updates.checkLatest(current.currentVersionName)
            val info = (result as? UpdateCheckResult.Available)?.info
            val saved = if (info == null) null else try {
                downloader.verify(downloader.target, info)
                1f
            } catch (_: IOException) {
                null
            }
            version.value = current.copy(checking = false, result = result, sheetOpen = info != null,
                progress = saved, downloadError = null)
        }
    }

    fun downloadUpdate() {
        val info = version.value.latest ?: return
        if (downloadJob?.isActive == true || version.value.verifying) return
        version.update { it.copy(progress = 0f, downloadError = null) }
        downloadJob = viewModelScope.launch {
            val job = coroutineContext[Job]!!
            try {
                downloader.download(info) { progress ->
                    version.update { if (job.isActive) it.copy(progress = progress, verifying = progress == 1f) else it }
                }
                ensureActive()
                version.update { it.copy(progress = 1f, verifying = false) }
            } catch (e: IOException) {
                version.update { it.copy(progress = null, verifying = false, downloadError = e.message) }
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        version.update { it.copy(progress = null, verifying = false, downloadError = null) }
    }

    suspend fun verifiedUpdate(): File? {
        val state = version.value
        val info = state.latest ?: return null
        if (state.verifying || state.progress != 1f) return null
        version.update { it.copy(verifying = true) }
        return try {
            downloader.verify(downloader.target, info)
            downloader.target
        } catch (e: IOException) {
            version.update { it.copy(progress = null, downloadError = e.message) }
            null
        } finally {
            version.update { it.copy(verifying = false) }
        }
    }

    val uiState = combine(store.settings, logs) { settings, state ->
        state.copy(
            source = settings.treeUri,
            replacement = settings.replacement,
            designCapacity = settings.designCapacity,
            logDir = settings.logDir,
            syncOn = settings.syncOn && settings.treeUri != null,
            needsDirectory = settings.treeUri == null,
            lastSync = settings.lastSync,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, BatteryUiState())

    init {
        refresh(silent = true)
        viewModelScope.launch {
            store.settings.dropWhile { it.treeUri == null }.map { it.syncOn to it.treeUri }.distinctUntilChanged().collect { (enabled, _) ->
                try {
                    sync.schedule()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    if (enabled) store.setSyncOn(false)
                    messages.send("系统未能安排后台同步，请检查应用权限")
                }
            }
        }
    }

    fun refresh(uri: Uri? = null, silent: Boolean = false) {
        if (logs.value.loading && !silent) return
        val previous = logs.value
        logs.value = previous.copy(loading = true, error = null)
        viewModelScope.launch {
            try {
                if (silent && logLoader == null) {
                    val source = store.current().treeUri
                    if (source == null) {
                        logs.value = BatteryUiState(loading = false)
                        return@launch
                    }
                    sync.cached(source)?.let { saved ->
                        logs.value = BatteryUiState(data = saved.data, logFiles = saved.files)
                    }
                }
                val loaded = logLoader?.invoke() ?: checkNotNull(sync.read(uri))
                logs.value = BatteryUiState(loading = false, data = loaded.data, logFiles = loaded.files)
                if (!silent) {
                    val action = if (uri == null) "已重新加载" else "已记住并读取日志目录"
                    val summary = loaded.data.summary
                    messages.send("$action · ${summary.files} 个文件 · ${summary.totalRows} 行")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = e.message ?: "日志读取失败"
                logs.value = if (uri != null && previous.data != null) {
                    previous.copy(loading = false)
                } else {
                    val history = withContext(Dispatchers.IO) {
                        runCatching { store.current().treeUri?.let { store.history(it) } }.getOrNull().orEmpty()
                    }
                    BatteryUiState(loading = false, error = reason, history = history)
                }
                if (!silent) messages.send(reason)
            }
        }
    }

    suspend fun setDesignCapacity(capacity: Int): Boolean = try {
        store.setDesignCapacity(capacity)
        true
    } catch (_: java.io.IOException) {
        false
    }

    private val analyzing = MutableStateFlow(false)
    val analysisBusy = analyzing.asStateFlow()
    fun reports(source: String, trend: Boolean) = store.aiReports(source, trend)

    fun analyze(source: String, trend: Boolean, range: String, summary: String, preview: String?) {
        if (!analyzing.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                val body = preview ?: DeepSeek(getApplication()).explain(summary)
                if (body.isBlank()) throw AnalysisFailure("没有收到报告，请重试")
                val time = java.time.LocalDateTime.now(LogTime.zone).withNano(0).toString().replace('T',' ')
                store.saveAiReport(source, SettingsStore.SavedAiReport(trend, range, time, body, preview != null))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                messages.send(if (error is AnalysisFailure) error.message.orEmpty() else "分析或保存失败，请检查网络和本机存储后重试")
            } finally {
                analyzing.value = false
            }
        }
    }

    fun markReplacement(time: Long?) {
        val source = uiState.value.source ?: return
        viewModelScope.launch {
            try {
                store.setReplacement(source, time)
                messages.send(if (time == null) "已撤销换电标记" else "已标记换电，历史记录已保留")
            } catch (error: java.io.IOException) {
                messages.send("换电标记保存失败")
            } catch (error: IllegalStateException) {
                messages.send("目录已改变，请重新选择")
            }
        }
    }

    fun setSyncOn(enabled: Boolean) {
        viewModelScope.launch {
            store.setSyncOn(enabled)
            messages.send(if (enabled) "已开启后台同步" else "已关闭后台同步")
        }
    }
}
