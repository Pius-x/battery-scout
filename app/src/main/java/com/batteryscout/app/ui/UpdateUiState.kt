package com.batteryscout.app.ui

import com.batteryscout.app.data.update.UpdateCheckResult
import com.batteryscout.app.data.update.UpdateInfo

/** 只有用户主动检查后才有结果；重新检查时清空上一次结果。 */
data class UpdateUiState(
    val currentVersionName: String = "",
    val currentVersionCode: Int = 0,
    val checking: Boolean = false,
    val result: UpdateCheckResult? = null,
    val sheetOpen: Boolean = false,
    val progress: Float? = null,
    val verifying: Boolean = false,
    val downloadError: String? = null,
) {
    val latest: UpdateInfo? get() = (result as? UpdateCheckResult.Available)?.info
    val hasUpdate: Boolean get() = latest != null
    val displayVersionName: String get() = currentVersionName
    val displayVersionCode: Int get() = currentVersionCode
}
