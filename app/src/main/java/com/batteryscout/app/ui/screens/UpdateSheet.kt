package com.batteryscout.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.batteryscout.app.data.update.UpdateInfo
import com.batteryscout.app.ui.components.BsButton
import com.batteryscout.app.ui.components.BsChip
import com.batteryscout.app.ui.components.BsText
import com.batteryscout.app.ui.components.Format
import com.batteryscout.app.ui.theme.BatteryScoutColors
import kotlin.math.roundToInt

/**
 * 「发现新版本」底部弹层宿主：遮罩淡入 200ms + 面板自底部滑入 240ms，覆盖整个界面。
 *
 * 关闭仅收起弹层。下载状态由调用方持有，校验期间即使进度已满也不允许安装。
 */
@Composable
fun UpdateSheetHost(
    visible: Boolean,
    info: UpdateInfo?,
    currentVersion: String,
    downloadProgress: Float?,
    onDismiss: () -> Unit,
    onStartDownload: () -> Unit,
    onInstall: () -> Unit,
    onCancelDownload: () -> Unit = onDismiss,
    error: String? = null,
    verifying: Boolean = false,
) {
    BackHandler(enabled = visible, onBack = onDismiss)

    // 安装完成后 latest 会被清空，清空瞬间弹层还在做退出动画；
    // 保留最后一次非空 info，让滑出动画内容完整。
    var lastInfo by remember { mutableStateOf(info) }
    if (info != null) lastInfo = info
    val shownInfo = info ?: lastInfo

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(animationSpec = tween(durationMillis = 200)),
            exit = fadeOut(animationSpec = tween(durationMillis = 200)),
        ) {
            val interactionSource = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
        }
        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(
                animationSpec = tween(durationMillis = 240, easing = SheetEasing),
            ) { fullHeight -> fullHeight },
            exit = slideOutVertically(
                animationSpec = tween(durationMillis = 220, easing = SheetEasing),
            ) { fullHeight -> fullHeight },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            if (shownInfo != null) {
                UpdateSheetContent(
                    info = shownInfo,
                    currentVersion = currentVersion,
                    downloadProgress = downloadProgress,
                    onDismiss = onDismiss,
                    onStartDownload = onStartDownload,
                    onInstall = onInstall,
                    onCancelDownload = onCancelDownload,
                    error = error,
                    verifying = verifying,
                )
            }
        }
    }
}

@Composable
private fun UpdateSheetContent(
    info: UpdateInfo,
    currentVersion: String,
    downloadProgress: Float?,
    onDismiss: () -> Unit,
    onStartDownload: () -> Unit,
    onInstall: () -> Unit,
    onCancelDownload: () -> Unit,
    error: String?,
    verifying: Boolean,
) {
    val shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    val failed = !error.isNullOrBlank()
    val ready = !failed && !verifying && downloadProgress != null && downloadProgress >= 1f
    val downloading = !failed && !verifying && downloadProgress != null && !ready
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .shadow(
                elevation = 24.dp,
                shape = shape,
                clip = false,
                ambientColor = Color.Black,
                spotColor = Color.Black,
            )
            .clip(shape)
            .background(BatteryScoutColors.Sheet)
            .drawBehind {
                drawLine(
                    color = Color.White.copy(alpha = 0.08f),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, 0f),
                    strokeWidth = 1.dp.toPx(),
                )
            }
            // 消费面板空白处的点击，避免穿透到下层遮罩误关闭弹层
            .pointerInput(Unit) { detectTapGestures(onTap = {}) }
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 16.dp)
            .testTag("update_sheet"),
    ) {
        // 只滚动正文，长更新日志不挤走底部操作。
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
        ) {
            // 标题行：发现新版本 + 版本 chip
            Row(verticalAlignment = Alignment.CenterVertically) {
                BsText(
                    text = "发现新版本",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 21.sp,
                    modifier = Modifier.testTag("update_sheet_title"),
                )
                Spacer(Modifier.width(6.dp))
                BsChip(
                    text = "v${info.versionName}",
                    color = BatteryScoutColors.Blue,
                    modifier = Modifier.testTag("update_sheet_version"),
                )
            }
            Spacer(Modifier.height(4.dp))
            BsText(
                text = buildString {
                    append("当前版本 $currentVersion")
                    if (info.apkSizeMb > 0) append(" · 安装包 ${Format.jsNumber(info.apkSizeMb)} MB")
                    if (info.publishedAt.isNotBlank()) append(" · 发布于 ${info.publishedAt}")
                },
                fontSize = 11.5.sp,
                color = BatteryScoutColors.Muted,
                lineHeight = 18.sp,
            )
            Spacer(Modifier.height(12.dp))
            when {
                failed -> BsText(
                    text = error.orEmpty(),
                    color = BatteryScoutColors.Red,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    modifier = Modifier.testTag("update_error"),
                )
                verifying -> BsText(
                    text = "校验中",
                    fontSize = 13.sp,
                    modifier = Modifier.testTag("update_verifying"),
                )
                downloading -> DownloadProgress(info = info, progress = requireNotNull(downloadProgress))
                ready -> BsText(
                    text = "更新包已校验，点击「开始安装」打开系统安装器。",
                    fontSize = 12.sp,
                    color = BatteryScoutColors.Muted,
                    lineHeight = 18.sp,
                    modifier = Modifier.testTag("update_installed_note"),
                )
            }
            if (downloading || (verifying && !failed)) {
                BsText(
                    text = "关闭不会中断${if (verifying) "校验" else "下载"}，可从设置重新打开。",
                    fontSize = 11.sp,
                    color = BatteryScoutColors.Muted2,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(top = 8.dp),
                )
            } else if (info.changelog.isNotEmpty()) {
                if (failed || ready) Spacer(Modifier.height(12.dp))
                ChangelogCard(info)
            }
        }
        Spacer(Modifier.height(16.dp))
        when {
            verifying && !failed -> BsButton(
                text = "关闭",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().testTag("update_close"),
                height = 44.dp,
            )
            downloading -> SheetActions(
                leftText = "取消下载",
                leftTag = "update_cancel_download",
                onLeft = onCancelDownload,
                rightText = "关闭",
                rightTag = "update_close",
                onRight = onDismiss,
            )
            ready -> SheetActions(
                leftText = "稍后",
                leftTag = "update_later",
                onLeft = onDismiss,
                rightText = "开始安装",
                rightTag = "update_install",
                onRight = onInstall,
            )
            else -> SheetActions(
                leftText = "稍后再说",
                leftTag = "update_close",
                onLeft = onDismiss,
                rightText = if (failed) "重试" else "下载更新",
                rightTag = "update_start_download",
                onRight = onStartDownload,
            )
        }
    }
}

/** 更新内容卡（`.chg`）：标题 + 带圆点的条目（加粗 tag + 正文）。 */
@Composable
private fun ChangelogCard(info: UpdateInfo) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.035f))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("update_changelog"),
    ) {
        BsText(
            text = "更新内容",
            fontSize = 10.5.sp,
            color = BatteryScoutColors.Muted,
            lineHeight = 15.sp,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        info.changelog.forEach { change ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 1.5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(BatteryScoutColors.Blue),
                )
                Spacer(Modifier.width(6.dp))
                BsText(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = BatteryScoutColors.Text, fontWeight = FontWeight.SemiBold)) {
                            append(change.tag)
                        }
                        append(" ")
                        append(change.text)
                    },
                    fontSize = 11.5.sp,
                    color = BatteryScoutColors.ChangeText,
                    lineHeight = 19.sp,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** 下载中：6dp 进度条 + 百分比/大小行（`.dlbar` + `.dlmeta`）。 */
@Composable
private fun DownloadProgress(
    info: UpdateInfo,
    progress: Float,
) {
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 120),
        label = "updateDownloadProgress",
    )
    val pct = (progress * 100f).roundToInt().coerceIn(0, 100)
    val doneMb = info.apkSizeMb * progress.coerceIn(0f, 1f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 6.dp)
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(Color.White.copy(alpha = 0.09f))
            .progressSemantics(progress.coerceIn(0f, 1f))
            .testTag("update_download_bar"),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction = animated)
                .fillMaxHeight()
                .clip(RoundedCornerShape(3.dp))
                .background(BatteryScoutColors.Green),
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
            .testTag("update_download_meta"),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        BsText(
            text = "正在下载更新包 · $pct%",
            fontSize = 10.5.sp,
            color = BatteryScoutColors.Muted,
            lineHeight = 14.sp,
        )
        if (info.apkSizeMb > 0) BsText(
            text = "${Format.jsFixed(doneMb, 1)} / ${Format.jsNumber(info.apkSizeMb)} MB",
            fontSize = 10.5.sp,
            color = BatteryScoutColors.Muted,
            lineHeight = 14.sp,
        )
    }
}

/** 底部双按钮行：左 ghost、右 primary。 */
@Composable
private fun SheetActions(
    leftText: String,
    leftTag: String,
    onLeft: () -> Unit,
    rightText: String,
    rightTag: String,
    onRight: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        BsButton(
            text = leftText,
            onClick = onLeft,
            modifier = Modifier.weight(1f).testTag(leftTag),
            height = 44.dp,
        )
        BsButton(
            text = rightText,
            onClick = onRight,
            modifier = Modifier.weight(1f).testTag(rightTag),
            primary = true,
            height = 44.dp,
        )
    }
}
