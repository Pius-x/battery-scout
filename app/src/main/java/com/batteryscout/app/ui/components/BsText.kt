package com.batteryscout.app.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.batteryscout.app.ui.theme.BatteryScoutColors

/**
 * 统一文本组件：显式构造 [TextStyle]，避免继承 Material3 `bodyLarge` 的 24sp 行高。
 *
 * 默认行高为字号的 1.3 倍，接近浏览器 `line-height: normal` 的表现。
 */
@Composable
fun BsText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = BatteryScoutColors.Text,
    fontSize: TextUnit = 13.sp,
    fontWeight: FontWeight = FontWeight.Normal,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    lineHeight: TextUnit = fontSize * 1.3f,
    textAlign: TextAlign = TextAlign.Start,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
) {
    Text(
        text = text,
        modifier = modifier,
        maxLines = maxLines,
        overflow = overflow,
        softWrap = softWrap,
        style = TextStyle(
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            letterSpacing = letterSpacing,
            lineHeight = lineHeight,
            textAlign = textAlign,
        ),
    )
}

/** 与 [BsText] 相同样式的富文本版本（支持局部加粗等 [AnnotatedString] 样式）。 */
@Composable
fun BsText(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = BatteryScoutColors.Text,
    fontSize: TextUnit = 13.sp,
    fontWeight: FontWeight = FontWeight.Normal,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    lineHeight: TextUnit = fontSize * 1.3f,
    textAlign: TextAlign = TextAlign.Start,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
) {
    Text(
        text = text,
        modifier = modifier,
        maxLines = maxLines,
        overflow = overflow,
        softWrap = softWrap,
        style = TextStyle(
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            letterSpacing = letterSpacing,
            lineHeight = lineHeight,
            textAlign = textAlign,
        ),
    )
}
