package com.batteryscout.app.ui

import androidx.compose.animation.AnimatedVisibility
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import androidx.core.content.FileProvider
import com.batteryscout.app.ui.screens.UpdateSheetHost
import kotlinx.coroutines.launch
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.outlined.BatteryStd
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Tune
import com.batteryscout.app.ui.components.BsButton
import com.batteryscout.app.ui.components.BsCard
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.batteryscout.app.ui.components.BsText
import com.batteryscout.app.ui.screens.ChargeScreen
import com.batteryscout.app.ui.screens.DirPickerSheetHost
import com.batteryscout.app.ui.screens.DischargeScreen
import com.batteryscout.app.ui.screens.OverviewScreen
import com.batteryscout.app.ui.screens.SessionDetailScreen
import com.batteryscout.app.ui.screens.SettingsScreen
import com.batteryscout.app.ui.screens.TrendScreen
import com.batteryscout.app.ui.theme.BatteryScoutColors
import kotlinx.coroutines.delay

/** 底部 5 个一级 Tab。 */
private enum class MainTab(val label: String) {
    OVERVIEW("概览"),
    CHARGE("充电"),
    DISCHARGE("放电"),
    TREND("趋势"),
    SETTINGS("设置");

    val icon: ImageVector
        get() = when (this) {
            OVERVIEW -> Icons.Outlined.GridView
            CHARGE -> Icons.Filled.Bolt
            DISCHARGE -> Icons.Outlined.BatteryStd
            TREND -> Icons.AutoMirrored.Outlined.TrendingUp
            SETTINGS -> Icons.Outlined.Tune
        }
}

private data class ToastData(val id: Long, val message: String)

/** 应用根界面：加载态 + 内容页+ 底部 Tab 栏 + Toast。 */
@Composable
fun BatteryScoutApp(viewModel: BatteryViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val pages = rememberSaveableStateHolder()
    var tabName by rememberSaveable { mutableStateOf(MainTab.OVERVIEW.name) }
    var sessionId by rememberSaveable { mutableStateOf<Int?>(null) }
    var showDirSheet by rememberSaveable { mutableStateOf(false) }
    val currentTab = MainTab.entries.firstOrNull { it.name == tabName } ?: MainTab.OVERVIEW
    BackHandler(sessionId != null) { sessionId = null }

    var toast by remember { mutableStateOf<ToastData?>(null) }
    val showToast: (String) -> Unit = { message ->
        toast = ToastData(System.nanoTime(), message)
    }
    val scope = rememberCoroutineScope()
    fun installUpdate() {
        scope.launch {
            val apk = viewModel.verifiedUpdate() ?: return@launch
            runCatching {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
                context.startActivity(Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            }.onFailure { showToast("无法打开系统安装器，请检查安装权限") }
        }
    }
    val installPermission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            showToast("未允许安装，授权后可再次点击开始安装")
        } else if (viewModel.updateState.value.progress == 1f) {
            installUpdate()
        } else {
            viewModel.checkUpdate()
        }
    }
    val onToggleSync: (Boolean) -> Unit = { enabled ->
        if (state.needsDirectory) showDirSheet = true else viewModel.setSyncOn(enabled)
    }
    LaunchedEffect(toast?.id) {
        val current = toast ?: return@LaunchedEffect
        delay(1900)
        if (toast?.id == current.id) toast = null
    }

    LaunchedEffect(viewModel) { viewModel.events.collect { showToast(it) } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BatteryScoutColors.Background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                val data = state.data
                when {
                    currentTab == MainTab.SETTINGS -> pages.SaveableStateProvider("settings") {
                        SettingsScreen(
                            data = data,
                            designCapacity = state.designCapacity,
                            logDir = state.logDir,
                            syncOn = state.syncOn,
                            updateState = updateState,
                            syncing = state.loading,
                            lastSync = state.lastSync,
                            needsDirectory = state.needsDirectory,
                            onSyncNow = { viewModel.refresh() },
                            onSaveDesign = viewModel::setDesignCapacity,
                            onToggleSync = onToggleSync,
                            onOpenDirSheet = { showDirSheet = true },
                            onCheckUpdate = viewModel::checkUpdate,
                            onToast = showToast,
                        )
                    }
                    currentTab == MainTab.TREND && data == null && state.history.isNotEmpty() -> TrendScreen(
                        trend = state.history, designCapacity = state.designCapacity, logDir = state.logDir,
                        lastSync = state.lastSync, syncOn = state.syncOn, onToggleSync = onToggleSync,
                    )
                    data == null && state.error != null && !state.needsDirectory -> ErrorView(
                        message = state.error.orEmpty(),
                        onRetry = { viewModel.refresh() },
                        onChoose = { showDirSheet = true },
                    )
                    data == null -> StartView(currentTab, state.loading) { showDirSheet = true }
                    else -> {
                        val screenKey = when (currentTab) {
                            MainTab.OVERVIEW -> "overview"
                            MainTab.CHARGE -> sessionId?.let { "session:$it" } ?: "charge"
                            MainTab.DISCHARGE -> "discharge"
                            MainTab.TREND -> "trend"
                            MainTab.SETTINGS -> "settings"
                        }
                        // 直接切换可交互页面，过渡只作用于新页面的绘制层。
                        val currentData = data
                        pages.SaveableStateProvider(screenKey) {
                            val entrance = remember { Animatable(0f) }
                            LaunchedEffect(Unit) { entrance.animateTo(1f, tween(110)) }
                            Box(Modifier.fillMaxSize().graphicsLayer {
                                alpha = 0.82f + 0.18f * entrance.value
                                translationY = 5.dp.toPx() * (1f - entrance.value)
                            }) {
                                val key = screenKey
                                when {
                                    key == "overview" -> OverviewScreen(
                                        data = currentData,
                                        logDir = state.logDir,
                                        designCapacity = state.designCapacity,
                                        onRefresh = { viewModel.refresh() },
                                        refreshing = state.loading,
                                        onOpenChargeAll = {
                                            tabName = MainTab.CHARGE.name
                                            sessionId = null
                                        },
                                        onOpenSession = { id ->
                                            tabName = MainTab.CHARGE.name
                                            sessionId = id
                                        },
                                    )
                                    key == "charge" -> ChargeScreen(
                                        data = currentData,
                                        onOpenSession = { id -> sessionId = id },
                                    )
                                    key.startsWith("session:") -> {
                                        val id = key.removePrefix("session:").toIntOrNull()
                                        val session = currentData.sessions.firstOrNull { it.id == id }
                                        if (session != null) {
                                            SessionDetailScreen(
                                                session = session,
                                                onBack = { sessionId = null },
                                            )
                                        } else {
                                            ChargeScreen(
                                                data = currentData,
                                                onOpenSession = { sid -> sessionId = sid },
                                            )
                                        }
                                    }
                                    key == "discharge" -> DischargeScreen(data = currentData)
                                    key == "trend" -> TrendScreen(
                                        trend = currentData.trend,
                                        lastSync = state.lastSync,
                                        designCapacity = state.designCapacity,
                                        logDir = state.logDir,
                                        syncOn = state.syncOn,
                                        onToggleSync = onToggleSync,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            BottomTabBar(
                selected = currentTab,
                hasUpdate = updateState.hasUpdate,
                onSelect = { tab ->
                    tabName = tab.name
                    sessionId = null
                    showDirSheet = false
                },
            )
        }

        // 「选择日志目录」底部弹层（覆盖含 Tab 栏的整个界面，位于 Toast 之下）
        DirPickerSheetHost(
            visible = showDirSheet,
            logDir = state.logDir,
            files = state.logFiles,
            logFileCount = state.data?.summary?.files ?: 0,
            totalRows = state.data?.summary?.totalRows ?: 0,
            onDismiss = { showDirSheet = false },
            onDirectorySelected = { uri ->
                showDirSheet = false
                sessionId = null
                viewModel.refresh(uri)
            },
        )
        UpdateSheetHost(
            visible = updateState.sheetOpen,
            info = updateState.latest,
            currentVersion = updateState.displayVersionName,
            downloadProgress = updateState.progress,
            verifying = updateState.verifying,
            error = updateState.downloadError,
            onDismiss = { viewModel.showUpdateSheet(false) },
            onStartDownload = viewModel::downloadUpdate,
            onCancelDownload = viewModel::cancelDownload,
            onInstall = {
                if (context.packageManager.canRequestPackageInstalls()) {
                    installUpdate()
                } else {
                    runCatching {
                        installPermission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.fromParts("package", context.packageName, null)))
                    }.onFailure { showToast("请在系统设置中允许电池监控安装应用") }
                }
            },
        )
        if (state.loading && state.data != null && currentTab != MainTab.OVERVIEW) {
            androidx.compose.material3.LinearProgressIndicator(Modifier.statusBarsPadding().fillMaxWidth(), color = BatteryScoutColors.Green)
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 92.dp),
        ) {
            ToastHost(toast = toast)
        }
    }
}

@Composable
private fun BottomTabBar(
    selected: MainTab,
    hasUpdate: Boolean,
    onSelect: (MainTab) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(BatteryScoutColors.Background)
            .navigationBarsPadding(),
    ) {
        // 62dp 总高（含 1dp 顶部边框，与原型 box-sizing: border-box 一致）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp)
                .drawBehind {
                    drawRect(
                        color = BatteryScoutColors.Line,
                        topLeft = Offset.Zero,
                        size = Size(size.width, 1.dp.toPx()),
                    )
                }
                .padding(start = 10.dp, end = 10.dp, top = 7.dp, bottom = 8.dp),
        ) {
            MainTab.entries.forEach { tab ->
                val active = tab == selected
                val tint by animateColorAsState(
                    targetValue = if (active) BatteryScoutColors.Green else BatteryScoutColors.Muted2,
                    animationSpec = tween(durationMillis = 90),
                    label = "tabTint",
                )
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(12.dp))
                            .testTag("tab_${tab.name}")
                            .clickable { onSelect(tab) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            tint = if (active) BatteryScoutColors.Green else tint,
                            modifier = Modifier.size(21.dp),
                        )
                        Spacer(Modifier.height(3.dp))
                        BsText(
                            text = tab.label,
                            fontSize = 10.5.sp,
                            color = if (active) BatteryScoutColors.Green else tint,
                            lineHeight = 13.sp,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    if (hasUpdate && tab == MainTab.SETTINGS) {
                        Box(Modifier.align(Alignment.TopCenter).padding(start = 25.dp).size(7.dp)
                            .background(BatteryScoutColors.Green, androidx.compose.foundation.shape.CircleShape)
                            .testTag("update_tab_dot"))
                    }
                }
            }
        }
    }
}

@Composable
private fun ToastHost(toast: ToastData?) {
    var lastMessage by remember { mutableStateOf("") }
    if (toast != null) lastMessage = toast.message
    val offsetPx = with(LocalDensity.current) { 12.dp.roundToPx() }
    AnimatedVisibility(
        visible = toast != null,
        enter = fadeIn(tween(220)) + slideInVertically(tween(220)) { offsetPx },
        exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { offsetPx },
    ) {
        val shape = RoundedCornerShape(12.dp)
        Box(
            modifier = Modifier
                .clip(shape)
                .background(BatteryScoutColors.ToastBg.copy(alpha = 0.96f))
                .border(1.dp, Color.White.copy(alpha = 0.1f), shape)
                .padding(horizontal = 14.dp, vertical = 9.dp),
        ) {
            BsText(
                text = lastMessage,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                maxLines = 3,
            )
        }
    }
}

@Composable
private fun StartView(tab: MainTab, loading: Boolean, onChoose: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(18.dp)) {
        BsText(if (tab == MainTab.OVERVIEW) "Battery Scout" else tab.label, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Spacer(Modifier.height(22.dp))
        BsCard {
            Icon(Icons.Outlined.BatteryStd, null, tint = BatteryScoutColors.Green, modifier = Modifier.size(32.dp))
            Spacer(Modifier.height(14.dp))
            BsText(if (loading) "正在读取本机日志" else "从电池日志开始", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            BsText(
                if (loading) "分析完成后会自动显示结果，你可以先使用设置。" else
                    "选择包含 mbattery_charger_log_ 文件的文件夹。日志只在本机分析，不会上传。",
                color = BatteryScoutColors.Muted, lineHeight = 20.sp,
            )
            Spacer(Modifier.height(20.dp))
            if (loading) {
                androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth(), color = BatteryScoutColors.Green)
            } else {
                BsButton(text = "选择日志目录", modifier = Modifier.fillMaxWidth(), primary = true, onClick = onChoose)
            }
        }
    }
}

@Composable
private fun ErrorView(
    message: String,
    onRetry: () -> Unit,
    onChoose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        BsText(
            text = "加载失败",
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 21.sp,
        )
        Spacer(Modifier.height(6.dp))
        BsText(
            text = message.ifEmpty { "日志解析失败" },
            fontSize = 12.sp,
            color = BatteryScoutColors.Muted,
            lineHeight = 16.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(BatteryScoutColors.Green)
                .clickable(onClick = onRetry)
                .padding(horizontal = 18.dp, vertical = 10.dp),
        ) {
            BsText(
                text = "重试",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = BatteryScoutColors.PrimaryInk,
                lineHeight = 17.sp,
            )
        }
        Spacer(Modifier.height(12.dp))
        BsText(
            text = "重新选择日志目录", color = BatteryScoutColors.Green, fontSize = 14.sp,
            modifier = Modifier.clickable(onClick = onChoose).padding(12.dp),
        )
    }
}
