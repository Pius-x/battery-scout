package com.batteryscout.app.ui.screens

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.batteryscout.app.SyncNotifications
import com.batteryscout.app.autoStartPage
import com.batteryscout.app.data.HealthCalculator
import com.batteryscout.app.data.ThresholdRules
import com.batteryscout.app.data.model.BatteryData
import com.batteryscout.app.data.update.UpdateCheckResult
import com.batteryscout.app.openSystemPage
import com.batteryscout.app.ui.UpdateUiState
import com.batteryscout.app.ui.components.BsButton
import com.batteryscout.app.ui.components.BsCard
import com.batteryscout.app.ui.components.BsChip
import com.batteryscout.app.ui.components.BsText
import com.batteryscout.app.ui.components.CardHead
import com.batteryscout.app.ui.components.CardHeadChip
import com.batteryscout.app.ui.components.Format
import com.batteryscout.app.ui.components.SyncToggleRow
import com.batteryscout.app.ui.theme.BatteryScoutColors
import com.batteryscout.app.ui.theme.color
import com.batteryscout.app.ui.theme.healthStyle

/**
 * 设置页：电池配置（设计容量，实时联动健康度）+ 后台采集 + 日志数据 + 阈值参考 + 关于（版本与检查更新）。
 *
 * 设计容量 / 后台开关 / 日志目录均通过 DataStore 持久化，与概览页、趋势页联动。
 * 版本更新：手动查询 GitHub Releases。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    data: BatteryData?,
    designCapacity: Int,
    logDir: String,
    syncOn: Boolean,
    syncing: Boolean,
    lastSync: String?,
    needsDirectory: Boolean,
    onSyncNow: () -> Unit,
    updateState: UpdateUiState,
    onSaveDesign: suspend (Int) -> Boolean,
    onToggleSync: (Boolean) -> Unit,
    onOpenDirSheet: () -> Unit,
    onCheckUpdate: () -> Unit,
    onToast: (String) -> Unit,
) {
    val summary = data?.summary
    val fcc = summary?.fcc ?: 0
    val scrollState = rememberScrollState()

    var designInput by remember(designCapacity) {
        mutableStateOf(designCapacity.takeIf { it > 0 }?.toString().orEmpty())
    }
    val inputValue = designInput.trim().toIntOrNull()?.takeIf { it in 500..30000 }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    val save: () -> Unit = {
        if (inputValue == null) {
            onToast("请输入 500–30000 之间的容量")
        } else if (!saving) {
            saving = true
            scope.launch(Dispatchers.Main.immediate) {
                if (onSaveDesign(inputValue)) {
                    designInput = inputValue.toString()
                    focus.clearFocus(force = true)
                    keyboard?.hide()
                    onToast("设计容量已更新为 $inputValue mAh")
                } else {
                    onToast("容量未保存，请重试")
                }
                saving = false
            }
        }
    }
    val hasFcc = fcc > 0
    val previewValid = inputValue != null && hasFcc
    val previewRawPct = if (previewValid) {
        HealthCalculator.rawPercent(fcc, inputValue!!)
    } else {
        0.0
    }
    val previewPct = if (previewValid) {
        HealthCalculator.percent(fcc, inputValue!!)
    } else {
        0.0
    }
    val previewStyle = healthStyle(previewRawPct)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
    ) {
        // Header
        Column(
            modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 8.dp, bottom = 12.dp),
        ) {
            BsText(
                text = "设置",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.2.sp,
                lineHeight = 25.sp,
            )
            Spacer(Modifier.height(3.dp))
            BsText(
                text = "电池参数与日志数据",
                fontSize = 11.5.sp,
                color = BatteryScoutColors.Muted,
                lineHeight = 15.sp,
            )
        }

        UpdateCard(updateState, onCheckUpdate)
        Spacer(Modifier.height(12.dp))

        // 电池配置
        BsCard {
            CardHead(title = "电池配置", trailing = "")
            BsText(
                text = "设计容量（mAh）",
                fontSize = 11.sp,
                color = BatteryScoutColors.Muted,
                lineHeight = 15.sp,
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DesignCapacityField(
                    value = designInput,
                    onDone = save,
                    onValueChange = { raw ->
                        designInput = raw.filter { it.isDigit() }.take(8)
                    },
                    modifier = Modifier.weight(1f),
                )
                BsButton(
                    text = "保存",
                    primary = true,
                    modifier = Modifier.testTag("save_design"),
                    onClick = save,
                )
            }
            BsText(
                text = if (hasFcc) {
                    "出厂标称容量，可在手机参数或电池标签查到。健康度估算 = 满电容量（FCC）${fcc} mAh ÷ 设计容量 × 100%。"
                } else {
                    "出厂标称容量，可在手机参数或电池标签查到。暂无满电容量（FCC）数据。"
                },
                fontSize = 10.5.sp,
                color = BatteryScoutColors.Muted2,
                lineHeight = 17.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.035f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BsText(
                        text = "健康度估算",
                        fontSize = 12.sp,
                        color = BatteryScoutColors.Muted,
                        lineHeight = 18.sp,
                    )
                    BsText(
                        text = when {
                            !hasFcc -> "数据不足"
                            previewValid -> "${Format.jsNumber(previewPct)}%"
                            else -> "—"
                        },
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (previewValid) previewStyle.color else BatteryScoutColors.ThresholdUnknown,
                        lineHeight = 18.sp,
                        modifier = Modifier.testTag("settings_health_preview"),
                    )
                    if (previewValid) {
                        BsText("（${previewStyle.verdict.label}）", color = previewStyle.color, fontSize = 12.sp, lineHeight = 18.sp)
                    }
                }
                if (previewValid && previewRawPct > ThresholdRules.CHECK_DESIGN) {
                    BsText(
                        "估算值超过 ${ThresholdRules.CHECK_DESIGN}%，请核对设计容量是否与电池标称容量一致。",
                        color = previewStyle.color, fontSize = 12.sp, lineHeight = 18.sp,
                    )
                }
                val events = summary?.fullEvents ?: 0
                val confidence = ThresholdRules.healthConfidence(events)
                BsText(
                    "估算可信度：${confidence.label}（满电事件 $events 次）",
                    modifier = Modifier.padding(top = 4.dp),
                    color = confidence.color(), fontSize = 12.sp, lineHeight = 18.sp,
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        // 后台采集
        BsCard {
            CardHeadChip(
                title = "后台采集",
                chipText = when {
                    needsDirectory -> "未选择目录"
                    syncing -> "同步中"
                    syncOn -> "已开启"
                    else -> "已关闭"
                },
                chipColor = if (!needsDirectory && syncOn) BatteryScoutColors.Green else BatteryScoutColors.Muted,
                chipBgAlpha = if (!needsDirectory && syncOn) 0.14f else 0.08f,
            )
            SyncToggleRow(
                title = "自动同步日志",
                subtitle = when {
                    needsDirectory -> "请先选择日志目录，再开启自动同步"
                    syncOn -> "约每天一次，具体时间由系统安排"
                    else -> "已暂停 · 不会自动读取新日志"
                },
                checked = syncOn,
                onCheckedChange = onToggleSync,
            )
            Spacer(Modifier.height(8.dp))
            if (!needsDirectory) KvRow("上次同步", lastSync ?: "暂无记录")

            SystemSettingsRows(onToast)
            Spacer(Modifier.height(10.dp))
            BsButton(
                text = when {
                    syncing -> "同步中…"
                    needsDirectory -> "选择目录后同步"
                    else -> "立即同步"
                },
                onClick = {
                    if (!syncing) {
                        if (needsDirectory) onOpenDirSheet() else onSyncNow()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(12.dp))

        // 日志数据
        BsCard {
            CardHead(title = "日志数据", trailing = "")
            if (needsDirectory) KvRow("日志目录", "未选择目录") else LogDirRow(logDir = logDir)
            if (summary != null) {
                KvRow("文件", "${summary.files} 个 · ${Format.thousand(summary.totalRows)} 行")
                BsText("时间范围 · UTC+8", Modifier.padding(top = 9.dp), color = BatteryScoutColors.Muted, fontSize = 12.sp)
                BsText(summary.timeRange, Modifier.padding(vertical = 5.dp), fontSize = 12.sp)
                KvRow("日志跨度", Format.duration(summary.spanSeconds), showDivider = false)
            }
            BsText(
                text = if (needsDirectory) "选择并授权日志目录后，可同步本机日志。" else "如目录移动或授权失效，请重新选择日志目录。",
                fontSize = 10.5.sp,
                color = BatteryScoutColors.Muted2,
                lineHeight = 17.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
            Spacer(Modifier.height(10.dp))
            BsButton(
                text = "选择日志目录",
                onClick = onOpenDirSheet,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(12.dp))

        KeySetting()
        Spacer(Modifier.height(12.dp))
        var expanded by remember { mutableStateOf(false) }
        BsCard {
            androidx.compose.material3.TextButton({ expanded = !expanded }) {
                BsText(if (expanded) "阈值参考 ▴" else "阈值参考 ▾")
            }
            if (!expanded) return@BsCard
            BsText(
                "以下区间是通用锂电池经验值，不是厂商诊断结果。点开指标可查看计算方法和等级区间。",
                color = BatteryScoutColors.Muted, fontSize = 11.5.sp, lineHeight = 17.sp,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            ThresholdRules.Kind.entries.forEach { kind ->
                HorizontalDivider(thickness = 1.dp, color = BatteryScoutColors.Line)
                ThresholdRow(kind)
            }
        }
        Spacer(Modifier.height(12.dp))

        BsText("支持 Flyme mpower 日志 · 本地分析 · AI 联网需手动确认", color = BatteryScoutColors.Muted2, fontSize = 11.sp)
    }
}

@Composable
internal fun UpdateCard(state: UpdateUiState, onClick: () -> Unit) {
    val available = state.latest
    val action = when {
        state.checking -> "检查中…"
        state.verifying -> "校验中…"
        state.progress == 1f -> "安装更新"
        state.progress != null -> "下载中 ${(state.progress * 100).toInt()}%"
        state.downloadError != null -> "重新检查"
        available != null -> "下载更新"
        state.result == UpdateCheckResult.Failed -> "重新检查"
        else -> "检查更新"
    }
    val status = when (state.result) {
        is UpdateCheckResult.Available -> state.downloadError ?: "发现新版本 v${available?.versionName}"
        UpdateCheckResult.Unavailable -> "新版安装包暂不可用，请稍后重试"
        UpdateCheckResult.UpToDate -> "已是最新版本"
        UpdateCheckResult.NoRelease -> "暂无正式发布版本"
        UpdateCheckResult.Failed -> "检查失败，请稍后重试"
        null -> null
    }
    val accent = if (available != null) BatteryScoutColors.Green else BatteryScoutColors.Blue
    BsCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BsText("应用更新", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                BsText(
                    "${state.displayVersionName} (build ${state.displayVersionCode})",
                    Modifier.testTag("version_text"), color = BatteryScoutColors.Muted, fontSize = 12.sp,
                )
            }
            BsText(
                action,
                Modifier.clip(RoundedCornerShape(10.dp)).background(accent.copy(alpha = 0.13f))
                    .testTag("check_update").clickable(enabled = !state.checking, onClick = onClick)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                color = accent, fontWeight = FontWeight.SemiBold,
            )
        }
        if (state.checking) {
            androidx.compose.material3.LinearProgressIndicator(Modifier.padding(top = 10.dp).fillMaxWidth(), color = accent)
        } else if (status != null) {
            BsText(status, Modifier.padding(top = 9.dp).testTag("update_status"), fontSize = 12.sp, color = when (state.result) {
                UpdateCheckResult.Failed -> BatteryScoutColors.Orange
                UpdateCheckResult.NoRelease -> BatteryScoutColors.Muted
                else -> BatteryScoutColors.Green
            })
        }
    }
}

/** 设计容量输入框（原型 `.field input`）：42dp 高、聚焦时绿色描边。 */
@Composable
private fun DesignCapacityField(
    value: String,
    onValueChange: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val borderColor by animateColorAsState(
        targetValue = if (focused) BatteryScoutColors.Green.copy(alpha = 0.55f) else BatteryScoutColors.Line,
        animationSpec = tween(durationMillis = 160),
        label = "designBorder",
    )
    val shape = RoundedCornerShape(12.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .height(42.dp)
            .testTag("design_capacity_input")
            .onFocusChanged { focused = it.isFocused },
        singleLine = true,
        textStyle = TextStyle(
            color = BatteryScoutColors.Text,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        ),
        cursorBrush = SolidColor(BatteryScoutColors.Green),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        decorationBox = { inner ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .background(BatteryScoutColors.Card2)
                    .border(1.dp, borderColor, shape)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                inner()
            }
        },
    )
}

/** 键值行（原型 `.kvrow`）：左侧灰色标签 + 右侧加粗值 + 底部 1dp 分隔线。 */
@Composable
private fun KvRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    showDivider: Boolean = true,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BsText(
                text = label,
                fontSize = 12.sp,
                color = BatteryScoutColors.Muted,
                lineHeight = 16.sp,
                maxLines = 1,
                softWrap = false,
            )
            Spacer(Modifier.width(10.dp))
            BsText(
                text = value,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                softWrap = false,
            )
        }
        if (showDivider) {
            HorizontalDivider(thickness = 1.dp, color = BatteryScoutColors.Line)
        }
    }
}

/** 日志目录行：目录值 + 绿色「已记住」chip。 */
@Composable
private fun LogDirRow(logDir: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BsText(
                text = "日志目录",
                fontSize = 12.sp,
                color = BatteryScoutColors.Muted,
                lineHeight = 16.sp,
                maxLines = 1,
                softWrap = false,
            )
            Spacer(Modifier.width(10.dp))
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BsText(
                    text = logDir,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(5.dp))
                BsChip(
                    text = "已记住",
                    color = BatteryScoutColors.Green,
                    backgroundAlpha = 0.14f,
                )
            }
        }
        HorizontalDivider(thickness = 1.dp, color = BatteryScoutColors.Line)
    }
}

@Composable
private fun SystemSettingsRows(onToast: (String) -> Unit) {
    val context = LocalContext.current
    var exempt by remember { mutableStateOf<Boolean?>(null) }
    var notifications by remember { mutableStateOf(false) }
    var permissionDenied by remember { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionDenied = !granted
        notifications = SyncNotifications.enabled(context)
        if (!granted) onToast("通知未授权，可在系统设置中开启")
    }
    LifecycleResumeEffect(context) {
        exempt = context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName)
        notifications = SyncNotifications.enabled(context)
        onPauseOrDispose { }
    }
    val needsPermission = !notifications && !permissionDenied && Build.VERSION.SDK_INT >= 33 &&
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    Column(modifier = Modifier.padding(top = 8.dp)) {
        KeepRow(
            title = "忽略电池优化",
            subtitle = when (exempt) {
                true -> "已忽略电池优化"
                false -> "当前受优化限制，可在全部应用中选择「电池监控」"
                null -> "请在系统设置中确认"
            },
            actionText = "去设置",
            onAction = { context.openSystemPage(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), onToast) },
        )
        HorizontalDivider(thickness = 1.dp, color = BatteryScoutColors.Line)
        KeepRow(
            title = "允许自启动",
            subtitle = "请在手机管家或应用设置中手动确认自启动与后台运行权限",
            actionText = "去设置",
            onAction = { context.openSystemPage(autoStartPage(), onToast) },
        )
        HorizontalDivider(thickness = 1.dp, color = BatteryScoutColors.Line)
        KeepRow(
            title = "消息通知",
            subtitle = if (notifications) "日志同步通知已开启" else "日志同步通知未开启",
            actionText = if (needsPermission) "申请权限" else "去设置",
            onAction = {
                if (Build.VERSION.SDK_INT >= 33 && needsPermission) {
                    request.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    val appEnabled = context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() == true
                    val page = if (appEnabled) {
                        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_CHANNEL_ID, SyncNotifications.CHANNEL)
                    } else {
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    }
                    context.openSystemPage(page.putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName), onToast)
                }
            },
        )
        if (notifications) {
            BsButton(
                text = "发送测试通知",
                onClick = {
                    if (!SyncNotifications.post(context, "这是一条日志同步测试通知", id = 2)) {
                        notifications = SyncNotifications.enabled(context)
                        onToast("未能发送，请检查系统通知设置")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** 系统授权入口。 */
@Composable
private fun KeepRow(
    title: String,
    subtitle: String,
    actionText: String,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onAction)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BsText(
                text = title,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 15.sp,
            )
            Spacer(Modifier.height(2.dp))
            BsText(
                text = subtitle,
                fontSize = 10.sp,
                color = BatteryScoutColors.Muted2,
                lineHeight = 14.5.sp,
            )
        }
        Spacer(Modifier.width(8.dp))
        val shape = RoundedCornerShape(7.dp)
        Box(
            modifier = Modifier
                .clip(shape)
                .background(Color.White.copy(alpha = 0.05f))
                .border(1.dp, BatteryScoutColors.Line, shape)
                .padding(horizontal = 10.dp, vertical = 7.dp),
        ) {
            BsText(
                text = actionText,
                fontSize = 10.sp,
                color = BatteryScoutColors.Muted,
                lineHeight = 13.sp,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun ThresholdRow(kind: ThresholdRules.Kind) {
    var expanded by rememberSaveable(kind) { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth()
            .testTag("threshold_${kind.name}")
            .clickable { expanded = !expanded }
            .padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BsText(kind.title, Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp)
        BsText(if (expanded) "收起" else "展开", color = BatteryScoutColors.Blue, fontSize = 12.sp)
    }
    if (!expanded) return
    Column(
        modifier = Modifier.fillMaxWidth().testTag("threshold_details_${kind.name}").padding(bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BsText(kind.description, color = BatteryScoutColors.Muted, fontSize = 12.sp, lineHeight = 18.sp)
        ThresholdRules.bands(kind).forEach { band ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BsText(band.range, Modifier.weight(1.2f), fontSize = 12.sp, lineHeight = 17.sp)
                BsText(
                    band.label, Modifier.weight(1f), color = band.verdict.color(),
                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold, lineHeight = 17.sp,
                )
            }
        }
    }
}
