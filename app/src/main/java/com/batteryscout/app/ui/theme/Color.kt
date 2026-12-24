package com.batteryscout.app.ui.theme

import androidx.compose.ui.graphics.Color
import com.batteryscout.app.data.ThresholdRules
import com.batteryscout.app.data.ThresholdVerdict

/** 阈值专用色，不改变按钮、充电协议等非评级元素的主题色。 */
fun ThresholdVerdict.color(): Color = when (level) {
    ThresholdRules.LEVEL_OK -> Color(0xFF45DF8A)
    ThresholdRules.LEVEL_INFO -> BatteryScoutColors.Blue
    ThresholdRules.LEVEL_CAUTION -> BatteryScoutColors.Yellow
    ThresholdRules.LEVEL_WARN -> BatteryScoutColors.Orange
    ThresholdRules.LEVEL_BAD -> BatteryScoutColors.Red
    else -> BatteryScoutColors.ThresholdUnknown
}

/** 原型 CSS 变量（:root）对应的主题色板。 */
object BatteryScoutColors {
    val Background = Color(0xFF0C1017)      // --bg: #0c1017
    val Card = Color(0xFF141A24)            // --card: #141a24
    val Card2 = Color(0xFF1A2231)           // --card2: #1a2231
    val Line = Color(0x12FFFFFF)            // --line: rgba(255,255,255,.07)
    val Text = Color(0xFFE9EDF5)            // --text: #e9edf5
    val Muted = Color(0xFF8C97A9)           // --mut: #8c97a9
    val Muted2 = Color(0xFF647086)          // --mut2: #647086
    val Green = Color(0xFF4ADE80)           // --green: #4ade80
    val Blue = Color(0xFF60A5FA)            // --blue: #60a5fa
    val Cyan = Color(0xFF22D3EE)            // --cyan: #22d3ee
    val Orange = Color(0xFFFB923C)          // --orange: #fb923c
    val Purple = Color(0xFFA78BFA)          // --purple: #a78bfa
    val Red = Color(0xFFF87171)             // --red: #f87171
    val Yellow = Color(0xFFFACC15)          // --yellow: #facc15

    val Sheet = Color(0xFF18202D)           // .sheet 背景
    val SegmentActive = Color(0xFF263147)   // .seg button.active 背景
    val PrimaryInk = Color(0xFF082113)      // .btn.primary 文字

    val ThresholdUnknown = Color(0xFF94A3B8)
    val ChartAxis = Color(0xFF6B7689)       // SVG 坐标轴文字
    val ChartDotRing = Color(0xFF12171F)    // 折线末端圆点描边
    val RefreshInk = Color(0xFF9CC4FF)      // .refreshbtn 文字 / 图标
    val DesignInk = Color(0xFFCFE2FF)       // .designrow b / .updatebanner .ub-txt b
    val ChangeText = Color(0xFFC3CDDC)      // .chg li 更新内容正文
    val ToastBg = Color(0xFF1E2736)         // .toast 背景
}
