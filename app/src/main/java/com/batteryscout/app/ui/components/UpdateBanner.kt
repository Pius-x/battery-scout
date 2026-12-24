package com.batteryscout.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.batteryscout.app.data.update.UpdateInfo
import com.batteryscout.app.ui.theme.BatteryScoutColors

/**
 * 概览页顶部「发现新版本」横幅（原型 `.updatebanner`）。
 *
 * 整行点击查看更新内容，右侧 ✕ 忽略本次提示（只隐藏横幅，设置 Tab 红点保留）。
 */
@Composable
fun UpdateBanner(
    info: UpdateInfo,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(BatteryScoutColors.Blue.copy(alpha = 0.12f))
            .border(1.dp, BatteryScoutColors.Blue.copy(alpha = 0.32f), shape)
            .testTag("update_banner")
            .clickable(onClick = onOpen)
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 左侧图标：蓝底圆角方块 + 上传箭头
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(BatteryScoutColors.Blue.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.FileUpload,
                contentDescription = null,
                tint = BatteryScoutColors.RefreshInk,
                modifier = Modifier.size(14.dp),
            )
        }
        Spacer(Modifier.width(9.dp))
        Column(modifier = Modifier.weight(1f)) {
            BsText(
                text = "发现新版本 v${info.versionName}",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = BatteryScoutColors.DesignInk,
                lineHeight = 15.sp,
                maxLines = 1,
                softWrap = false,
            )
            Spacer(Modifier.height(2.dp))
            BsText(
                text = "安装包 ${Format.jsNumber(info.apkSizeMb)} MB · 查看更新内容",
                fontSize = 10.sp,
                color = BatteryScoutColors.Muted,
                lineHeight = 13.sp,
                maxLines = 1,
                softWrap = false,
            )
        }
        Spacer(Modifier.width(6.dp))
        BsText(
            text = "查看 →",
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = BatteryScoutColors.RefreshInk,
            lineHeight = 14.sp,
            maxLines = 1,
            softWrap = false,
        )
        Spacer(Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.07f))
                .testTag("update_banner_dismiss")
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            BsText(
                text = "✕",
                fontSize = 11.sp,
                color = BatteryScoutColors.Muted,
                lineHeight = 12.sp,
                maxLines = 1,
            )
        }
    }
}
