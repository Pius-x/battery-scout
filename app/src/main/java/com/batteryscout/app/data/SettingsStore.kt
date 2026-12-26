package com.batteryscout.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn
import java.io.IOException
import com.batteryscout.app.data.model.TrendDay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import org.json.JSONArray
import org.json.JSONObject

private const val DATASTORE_NAME = "battery_scout_settings"

private val Context.batteryScoutDataStore: DataStore<Preferences> by preferencesDataStore(name = DATASTORE_NAME)

/**
 * 应用设置（DataStore Preferences）：设计容量、日志目录、后台采集开关。
 *
 * 对外暴露 [settings] StateFlow，以及 suspend 更新方法。
 */
class SettingsStore(context: Context, scope: CoroutineScope) {
    data class SavedAiReport(
        val trend: Boolean,
        val range: String,
        val createdAt: String,
        val markdown: String,
        val offline: Boolean = false,
    )
    /** 设置项快照。 */
    data class Settings(
        val designCapacity: Int = SettingsStore.DEFAULT_DESIGN_CAPACITY,
        val logDir: String = SettingsStore.DEFAULT_LOG_DIR,
        val syncOn: Boolean = SettingsStore.DEFAULT_SYNC_ON,
        val treeUri: String? = null,
        val replacement: Long? = null,
        val lastSync: String? = null,
    )

    private val dataStore: DataStore<Preferences> = context.applicationContext.batteryScoutDataStore

    private val snapshots = dataStore.data.map { prefs ->
        val uri = prefs[TREE_URI_KEY]
        Settings(
            designCapacity = prefs[DESIGN_CAPACITY_KEY] ?: DEFAULT_DESIGN_CAPACITY,
            // 旧版本只存过展示路径，不代表已获目录授权。
            logDir = if (uri == null) DEFAULT_LOG_DIR else prefs[LOG_DIR_KEY] ?: "已选日志目录",
            syncOn = prefs[SYNC_ON_KEY] ?: DEFAULT_SYNC_ON,
            treeUri = uri,
            replacement = uri?.let { prefs[stringPreferencesKey("replacement:$it")]?.toLongOrNull() },
            lastSync = prefs[LAST_SYNC],
        )
    }

    val settings: StateFlow<Settings> = snapshots
        .retryWhen { cause, attempt ->
            if (cause !is IOException) return@retryWhen false
            delay(1_000L * (attempt + 1).coerceAtMost(30L))
            true
        }
        .stateIn(scope, SharingStarted.Eagerly, Settings())

    // 读取日志必须等待磁盘快照，避免把未初始化的授权目录当作未选择。
    suspend fun current(): Settings = snapshots.first()

    /** 更新设计容量（mAh）；非正数忽略。 */
    suspend fun setReplacement(source: String, time: Long?) {
        dataStore.edit { prefs ->
            check(source == prefs[TREE_URI_KEY])
            val key = stringPreferencesKey("replacement:$source")
            if (time == null) prefs.remove(key) else prefs[key] = time.toString()
        }
    }

    suspend fun setDesignCapacity(value: Int) {
        if (value <= 0) return
        dataStore.edit { prefs -> prefs[DESIGN_CAPACITY_KEY] = value }
    }

    /** 记住日志目录。 */
    internal suspend fun setLogDir(uri: String, label: String) {
        dataStore.edit { prefs ->
            if (prefs[TREE_URI_KEY] != uri) prefs.remove(LAST_SYNC)
            prefs[TREE_URI_KEY] = uri
            prefs[LOG_DIR_KEY] = label
        }
    }

    // 只保存每日摘要，不复制原始日志。不同授权目录的历史互相隔离。
    suspend fun history(source: String): List<TrendDay> {
        val json = dataStore.data.first()[stringPreferencesKey("trend:$source")] ?: return emptyList()
        val rows = JSONArray(json)
        return List(rows.length()) { index ->
            val row = rows.getJSONArray(index)
            // 旧七列摘要仅凭 Full 状态记录容量，无法事后验证，等原始日志重算。
            TrendDay(
                d = row.getString(0),
                fcc = if (row.length() > 7) row.getInt(1) else 0,
                cycle = row.getInt(2),
                tAvg = row.optDouble(3, Double.NaN),
                charges = row.getInt(4),
                avgW = row.getDouble(5),
                eff = row.getInt(6),
                coverageMinutes = row.optInt(7, -1),
                resistance = row.optInt(8, 0).takeIf { it > 0 },
                legacyUtc = row.optBoolean(9, true),
                energy = row.optDouble(10, Double.NaN).takeIf { it.isFinite() },
                drain = row.optDouble(11, Double.NaN).takeIf { it.isFinite() },
                stable = row.optDouble(12, Double.NaN).takeIf { it.isFinite() },
                chargePower = row.optDouble(13, Double.NaN).takeIf { it.isFinite() },
                chargePeak = row.optDouble(14, Double.NaN).takeIf { it.isFinite() },
                dischargePeak = row.optDouble(15, Double.NaN).takeIf { it.isFinite() },
                hotMinutes = row.optDouble(16, Double.NaN).takeIf { it.isFinite() },
                highMinutes = row.optDouble(17, Double.NaN).takeIf { it.isFinite() },
            )
        }
    }

    suspend fun saveHistory(source: String, fresh: List<TrendDay>): List<TrendDay> {
        val merged = history(source).associateBy { it.d }.toMutableMap()
        for (day in fresh) {
            val old = merged[day.d]
            if (old == null || (old.legacyUtc && !day.legacyUtc) ||
                (old.legacyUtc == day.legacyUtc && day.coverageMinutes >= old.coverageMinutes)) {
                merged[day.d] = day
            }
        }
        val days = merged.toSortedMap().values.toList()
        val rows = JSONArray()
        for (day in days) {
            rows.put(JSONArray().put(day.d).put(day.fcc).put(day.cycle).put(day.tAvg.takeIf { it.isFinite() })
                .put(day.charges).put(day.avgW).put(day.eff)
                .put(day.coverageMinutes).put(day.resistance).put(day.legacyUtc)
                .put(day.energy).put(day.drain).put(day.stable).put(day.chargePower)
                .put(day.chargePeak).put(day.dischargePeak).put(day.hotMinutes).put(day.highMinutes))
        }
        dataStore.edit { prefs ->
            check(prefs[TREE_URI_KEY] == source)
            prefs[stringPreferencesKey("trend:$source")] = rows.toString()
            prefs[LAST_SYNC] = LocalDateTime.now(LogTime.zone).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
        }
        return days
    }

    /** 开关后台采集。 */
    suspend fun setSyncOn(value: Boolean) {
        dataStore.edit { prefs -> prefs[SYNC_ON_KEY] = value }
    }

    private fun reports(json: String?): List<SavedAiReport> {
        if (json == null) return emptyList()
        val rows = JSONArray(json)
        return List(rows.length()) { index ->
            val row = rows.getJSONObject(index)
            SavedAiReport(row.getBoolean("trend"), row.getString("range"), row.getString("createdAt"),
                row.getString("markdown"), row.optBoolean("offline"))
        }
    }

    fun aiReports(source: String, trend: Boolean) = dataStore.data.map {
        reports(it[reportKey(source, trend)])
    }

    private fun reportKey(source: String, trend: Boolean) = stringPreferencesKey("ai:$trend:$source")

    suspend fun saveAiReport(source: String, report: SavedAiReport) {
        require(report.markdown.isNotBlank())
        val key = reportKey(source, report.trend)
        dataStore.edit { prefs ->
            val output = JSONArray()
            (listOf(report) + reports(prefs[key]).take(2)).forEach { item ->
                output.put(JSONObject().put("trend", item.trend).put("range", item.range)
                    .put("createdAt", item.createdAt).put("markdown", item.markdown).put("offline", item.offline))
            }
            prefs[key] = output.toString()
        }
    }

    companion object {
        const val DEFAULT_DESIGN_CAPACITY = 0
        const val DEFAULT_LOG_DIR = "未选择目录"
        private val TREE_URI_KEY = stringPreferencesKey("log_tree_uri")
        const val DEFAULT_SYNC_ON = false
        private val LAST_SYNC = stringPreferencesKey("last_sync")

        private val DESIGN_CAPACITY_KEY = intPreferencesKey("design_capacity")
        private val LOG_DIR_KEY = stringPreferencesKey("log_dir")
        private val SYNC_ON_KEY = booleanPreferencesKey("sync_on")
    }
}
