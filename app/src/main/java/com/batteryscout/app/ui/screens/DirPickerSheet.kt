package com.batteryscout.app.ui.screens

import android.content.ActivityNotFoundException
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.batteryscout.app.data.model.LogFileInfo
import com.batteryscout.app.ui.components.BsButton
import com.batteryscout.app.ui.components.BsText
import com.batteryscout.app.ui.components.Format
import com.batteryscout.app.ui.theme.BatteryScoutColors

/** 弹层滑入 / 滑出缓动（原型 cubic-bezier(.2,.8,.25,1)），目录弹层与更新弹层共用。 */
internal val SheetEasing = CubicBezierEasing(0.2f, 0.8f, 0.25f, 1f)

/**
 * 「选择日志目录」底部弹层宿主：遮罩淡入 200ms + 面板自底部滑入 240ms，
 * 覆盖整个界面（含底部 Tab 栏）；内容来自当前日志目录与真实文件清单。
 */
@Composable
fun DirPickerSheetHost(
    visible: Boolean,
    logDir: String,
    files: List<LogFileInfo>,
    logFileCount: Int,
    totalRows: Int,
    onDismiss: () -> Unit,
    onDirectorySelected: (Uri) -> Unit,
) {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) onDirectorySelected(uri)
    }
    BackHandler(enabled = visible, onBack = onDismiss)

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
            DirPickerSheetContent(
                logDir = logDir,
                files = files,
                logFileCount = logFileCount,
                totalRows = totalRows,
                onCancel = onDismiss,
                onPick = {
                    try {
                        picker.launch(null)
                    } catch (_: ActivityNotFoundException) {
                        Toast.makeText(context, "系统未提供目录选择器", Toast.LENGTH_LONG).show()
                    } catch (_: SecurityException) {
                        Toast.makeText(context, "系统禁止打开目录选择器", Toast.LENGTH_LONG).show()
                    }
                },
            )
        }
    }
}

@Composable
private fun DirPickerSheetContent(
    logDir: String,
    files: List<LogFileInfo>,
    logFileCount: Int,
    totalRows: Int,
    onCancel: () -> Unit,
    onPick: () -> Unit,
) {
    val shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    val consumeInteraction = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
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
            .clickable(
                interactionSource = consumeInteraction,
                indication = null,
                onClick = {},
            )
            .navigationBarsPadding()
            .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 26.dp),
    ) {
        BsText(
            text = "选择日志目录",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 21.sp,
        )
        Spacer(Modifier.height(4.dp))
        BsText(
            text = "请选择直接包含 mbattery_charger_log_ 文件的文件夹。只读取本层日志，不上传。",
            fontSize = 11.5.sp,
            color = BatteryScoutColors.Muted,
            lineHeight = 18.sp,
        )
        Spacer(Modifier.height(14.dp))

        // 当前目录卡
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.035f))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            BsText(
                text = "📁 $logDir",
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 19.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BsText(
                text = "$logFileCount 个日志文件 · ${Format.thousand(totalRows)} 行",
                fontSize = 10.5.sp,
                color = BatteryScoutColors.Muted2,
                lineHeight = 15.sp,
                modifier = Modifier.padding(top = 1.dp),
            )
        }
        Spacer(Modifier.height(10.dp))

        // 文件列表
        if (files.isNotEmpty()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.03f))
                    .padding(horizontal = 11.dp, vertical = 4.dp),
            ) {
                itemsIndexed(files) { index, file ->
                    FileRow(file)
                    if (index < files.lastIndex) {
                        HorizontalDivider(thickness = 1.dp, color = BatteryScoutColors.Line)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        } else {
            Spacer(Modifier.height(4.dp))
        }

        BsText(
            text = "Android 使用系统目录选择器（SAF）授权一次并持久保存，之后无需再次选择。",
            fontSize = 10.5.sp,
            color = BatteryScoutColors.Muted2,
            lineHeight = 17.sp,
        )
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            BsButton(
                text = "取消",
                onClick = onCancel,
                modifier = Modifier.weight(1f),
                height = 44.dp,
            )
            BsButton(
                text = "选择文件夹",
                onClick = onPick,
                modifier = Modifier.weight(1f),
                primary = true,
                height = 44.dp,
            )
        }
    }
}

/** 文件行（`.filerow`）：绿色 ✓ 勾选框 + 文件名 + 行数。 */
@Composable
private fun FileRow(file: LogFileInfo) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(BatteryScoutColors.Green),
            contentAlignment = Alignment.Center,
        ) {
            BsText(
                text = "✓",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = BatteryScoutColors.PrimaryInk,
                lineHeight = 12.sp,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(9.dp))
        BsText(
            text = file.name,
            fontSize = 11.5.sp,
            lineHeight = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            softWrap = false,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(9.dp))
        BsText(
            text = "${Format.thousand(file.lines)} 行",
            fontSize = 10.sp,
            color = BatteryScoutColors.Muted2,
            lineHeight = 13.sp,
            maxLines = 1,
            softWrap = false,
        )
    }
}
