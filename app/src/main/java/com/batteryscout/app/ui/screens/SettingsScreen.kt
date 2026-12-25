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
import com.batteryscout.app.data.Mode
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
    var editing by rememberSaveable { mutableStateOf(false) }
    var permissions by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val save: () -> Unit = {
        if (inputValue == null) {
            onToast("请输入 500–30000 之间的容量")
        } else if (!saving) {
            saving = true
            scope.launch(Dispatchers.Main.immediate) {
                if (onSaveDesign(inputValue)) {
                    editing=false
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
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
            Title("设置")
            if(!updateState.hasUpdate && !updateState.checking && updateState.result==null) {
                androidx.compose.material3.TextButton(onCheckUpdate,Modifier.testTag("check_update")) { BsText("检查更新",color=BatteryScoutColors.Blue) }
            }
        }
        if(updateState.hasUpdate || updateState.checking || updateState.result!=null) UpdateCard(updateState,onCheckUpdate)
        else BsText("${updateState.displayVersionName} (build ${updateState.displayVersionCode})",
            Modifier.testTag("version_text"),color=BatteryScoutColors.Muted,fontSize=12.sp)
        Spacer(Modifier.height(12.dp))
        Panel("数据来源") {
            if(needsDirectory) Hint("未选择目录") else LogDirRow(logDir)
            if(summary!=null) {
                Hint(summary.timeRange)
                Entry("日志文件","${summary.files} 个 · ${Format.thousand(summary.fgRows)} 条采样")
                val coverage=remember(data) { data?.timeline?.slice()?.get(Mode.ALL)?.seconds }
                Entry("有效覆盖",coverage?.let { it*100.0/summary.spanSeconds }.show("%",1))
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                androidx.compose.material3.TextButton(onOpenDirSheet) { BsText("选择日志目录",color=BatteryScoutColors.Blue) }
                androidx.compose.material3.FilledTonalButton(onSyncNow,enabled=!syncing && !needsDirectory) { BsText(if(syncing) "同步中…" else "立即同步") }
            }
        }
        Spacer(Modifier.height(12.dp))
        Panel {
            Row(Modifier.fillMaxWidth().testTag("edit_design").clickable {
                designInput=designCapacity.takeIf { it>0 }?.toString().orEmpty()
                editing=true
            }.padding(vertical=8.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                Hint("设计容量")
                BsText(if(designCapacity>0) "$designCapacity mAh  ›" else "未配置  ›",color=BatteryScoutColors.Blue)
            }
            if(designCapacity>0 && hasFcc) {
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    Hint("健康度估算")
                    BsText(HealthCalculator.percent(fcc,designCapacity).show("%",1),Modifier.testTag("settings_health_preview"))
                    BsText("（${HealthCalculator.rating(fcc,designCapacity).label}）")
                }
            }
            HorizontalDivider(color=BatteryScoutColors.Line)
            SyncToggleRow(title="自动同步日志",subtitle=if(needsDirectory) "请先授权日志目录" else "上次同步 · ${lastSync ?: "暂无记录"}",
                checked=syncOn,onCheckedChange=onToggleSync)
            androidx.compose.material3.TextButton({permissions=!permissions}) { BsText(if(permissions) "▾ 后台采集权限" else "▸ 后台采集权限",color=BatteryScoutColors.Blue) }
            if(permissions) SystemSettingsRows(onToast)
        }
        if(editing) androidx.compose.material3.AlertDialog(onDismissRequest={editing=false},title={BsText("设计容量（mAh）")},
            text={Column {
                DesignCapacityField(value=designInput,onDone=save,onValueChange={raw->designInput=raw.filter {it.isDigit()}.take(8)},modifier=Modifier.fillMaxWidth())
                Hint(if(inputValue==null) "请输入 500–30000 之间的容量" else if(previewValid) "预估健康度 "+previewPct.show("%",1) else "暂无有效满电数据")
            }},confirmButton={androidx.compose.material3.TextButton(save,Modifier.testTag("save_design"),enabled=!saving) { BsText("保存") }},
            dismissButton={androidx.compose.material3.TextButton({editing=false}) { BsText("取消") }})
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

        Title("关于 Battery Scout",16)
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
internal fun ThresholdRow(kind: ThresholdRules.Kind) {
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
