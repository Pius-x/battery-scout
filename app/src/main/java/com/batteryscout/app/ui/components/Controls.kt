package com.batteryscout.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.batteryscout.app.ui.theme.BatteryScoutColors

/** 卡片头部：左侧标题 + 右侧状态 chip（如「运行中 / 已关闭」）。 */
@Composable
fun CardHeadChip(
    title: String,
    chipText: String,
    chipColor: Color,
    modifier: Modifier = Modifier,
    chipBgAlpha: Float = 0.14f,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BsText(
            text = title,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 18.sp,
        )
        BsChip(
            text = chipText,
            color = chipColor,
            backgroundAlpha = chipBgAlpha,
        )
    }
}

/** 后台采集开关行：标题 + 副标题 + 右侧 Toggle。 */
@Composable
fun SyncToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BsText(
                text = title,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 17.sp,
            )
            Spacer(Modifier.height(3.dp))
            BsText(
                text = subtitle,
                fontSize = 10.5.sp,
                color = BatteryScoutColors.Muted,
                lineHeight = 15.sp,
            )
        }
        Spacer(Modifier.width(10.dp))
        ToggleSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

/** 原型 `.toggle`：44x26 轨道 + 20dp 白色圆滑块，180ms 动画。 */
@Composable
fun ToggleSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) BatteryScoutColors.Green else Color.White.copy(alpha = 0.14f),
        animationSpec = tween(durationMillis = 100),
        label = "toggleTrack",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 21.dp else 3.dp,
        animationSpec = tween(durationMillis = 100),
        label = "toggleThumb",
    )
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(width = 44.dp, height = 26.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(trackColor)
            .toggleable(
                value = checked,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            ),
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset, y = 3.dp)
                .size(20.dp)
                .shadow(
                    elevation = 2.dp,
                    shape = CircleShape,
                    clip = false,
                    ambientColor = Color.Black,
                    spotColor = Color.Black,
                )
                .background(Color.White, CircleShape),
        )
    }
}

/** 通用按钮（原型 `.btn`）：primary 为绿色实心，ghost 为白色 6% 透明底。 */
@Composable
fun BsButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    height: Dp = 42.dp,
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(if (primary) BatteryScoutColors.Green else Color.White.copy(alpha = 0.06f))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        BsText(
            text = text,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (primary) BatteryScoutColors.PrimaryInk else BatteryScoutColors.Text,
            lineHeight = 17.sp,
            maxLines = 1,
            softWrap = false,
        )
    }
}
