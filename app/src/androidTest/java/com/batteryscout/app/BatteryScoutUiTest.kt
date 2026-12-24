package com.batteryscout.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.batteryscout.app.data.BatteryAnalyzer
import com.batteryscout.app.data.LoadedLogs
import com.batteryscout.app.data.SettingsStore
import com.batteryscout.app.data.TrendSeedReader
import com.batteryscout.app.data.model.LogFile
import com.batteryscout.app.ui.BatteryScoutApp
import com.batteryscout.app.ui.BatteryViewModel
import com.batteryscout.app.ui.theme.BatteryScoutTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Battery Scout 主流程 Compose UI 测试。
 *
 * 从测试 APK 的 assets 解析日志和趋势种子，向界面注入分析结果。
 * 用例前统一把设计容量重置为 3200 mAh，避免 DataStore 持久化状态互相影响；
 * 修改设计容量的用例在 finally 中改回 3200。
 */
@RunWith(AndroidJUnit4::class)
class BatteryScoutUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val timeoutMs = 30_000L

    @Before
    fun resetDesignCapacityAndWaitForOverview() {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        org.junit.Assume.assumeTrue(!assets.list("sample_logs").isNullOrEmpty())
        val app = composeRule.activity.application
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            runBlocking { SettingsStore(app, scope).setDesignCapacity(3200) }
        } finally {
            scope.cancel()
        }

        fun readAsset(path: String) = assets.open(path).bufferedReader().use { it.readText() }
        val logs = assets.list("sample_logs").orEmpty()
            .filter { it.startsWith("mbattery_charger_log_") }
            .sorted()
            .map { LogFile(it, readAsset("sample_logs/$it")) }
        val seed = TrendSeedReader.parse(readAsset("trend_seed.json"))
        composeRule.setContent {
            BatteryScoutTheme {
                val batteryViewModel = viewModel {
                    BatteryViewModel(app) {
                        kotlinx.coroutines.withContext(Dispatchers.Default) {
                            LoadedLogs(BatteryAnalyzer.analyze(logs, seed), emptyList())
                        }
                    }
                }
                BatteryScoutApp(viewModel = batteryViewModel)
            }
        }
        waitForText("Battery Scout")
        waitForTagTextExact("health_pct", "90.6")
    }

    private fun waitForText(text: String, substring: Boolean = false) {
        composeRule.waitUntil(timeoutMs) {
            composeRule.onAllNodesWithText(text, substring = substring)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForTag(tag: String) {
        composeRule.waitUntil(timeoutMs) {
            composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForTagTextExact(tag: String, text: String) {
        composeRule.waitUntil(timeoutMs) {
            composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
            }
        }
    }

    private fun clickTab(tag: String) {
        composeRule.onNodeWithTag(tag).performClick()
    }

    @Test
    fun bottomTabsAreVisibleAndSwitchable() {
        // 5 个底部 tab 均可见
        val tabs = listOf(
            "tab_OVERVIEW" to "概览",
            "tab_CHARGE" to "充电",
            "tab_DISCHARGE" to "放电",
            "tab_TREND" to "趋势",
            "tab_SETTINGS" to "设置",
        )
        for ((tag, label) in tabs) {
            composeRule.onNodeWithTag(tag).assertIsDisplayed()
            composeRule.onNodeWithText(label).assertExists()
        }

        // 概览
        waitForText("Battery Scout")

        // 充电
        clickTab("tab_CHARGE")
        waitForText("充电分析")
        composeRule.onNodeWithText("充电分析").assertIsDisplayed()

        // 放电
        clickTab("tab_DISCHARGE")
        waitForText("放电分析")
        composeRule.onNodeWithText("放电分析").assertIsDisplayed()

        // 趋势
        clickTab("tab_TREND")
        waitForText("长期趋势")
        composeRule.onNodeWithText("长期趋势").assertIsDisplayed()

        // 设置
        clickTab("tab_SETTINGS")
        waitForText("电池参数与日志数据")
        composeRule.onNodeWithText("电池参数与日志数据").assertIsDisplayed()

        // 切回概览
        clickTab("tab_OVERVIEW")
        waitForText("Battery Scout")
        composeRule.onNodeWithText("Battery Scout").assertIsDisplayed()
    }

    @Test
    fun overviewShowsUtcPlusEightLogTimeRange() {
        composeRule.onNodeWithTag("log_time_range").assertIsDisplayed()
            .assertTextEquals("12-21 08:10:24 → 12-24 10:12:25")
    }

    @Test
    fun overviewShowsHealthFccDesignCapacityAndRefreshButton() {
        // 健康度 90.6%（圆环与设置页保留相同精度）
        composeRule.onNodeWithTag("health_pct").assertIsDisplayed().assertTextEquals("90.6")
        // 2900 mAh 满电容量
        composeRule.onNodeWithTag("hero_fcc").assertIsDisplayed().assertTextEquals("2900")
        composeRule.onNodeWithText("mAh 满电容量").assertIsDisplayed()
        // 设计容量 3200 mAh
        composeRule.onNodeWithText("设计容量 3200 mAh", substring = true).assertIsDisplayed()
        // 刷新按钮可见且可点击（点击后展示重新加载 toast）
        composeRule.onNodeWithTag("refresh_button").assertIsDisplayed()
        composeRule.onNodeWithText("刷新").assertIsDisplayed()
        composeRule.onNodeWithTag("refresh_button").performClick()
        waitForText("已重新加载", substring = true)
    }

    @Test
    fun chargeShows22SessionsAndOpensSessionDetail() {
        clickTab("tab_CHARGE")
        waitForText("充电分析")

        // 22 次会话、21 次完整
        composeRule.onNodeWithText("22 次充电会话 · 21 次完整").assertIsDisplayed()
        composeRule.onNodeWithText("充电会话").assertExists()

        // 点击 12-24 08:56 那次会话（id=21，列表按时间倒序靠前）
        composeRule.onNodeWithTag("session_row_21").performScrollTo().performClick()
        waitForTag("session_detail_title")

        // 详情页：标题「充电会话」+ 5 个指标分段
        composeRule.onNodeWithTag("session_detail_title").assertIsDisplayed().assertTextEquals("充电会话")
        val metrics = listOf("soc", "i", "v", "t", "p")
        for (key in metrics) {
            composeRule.onNodeWithTag("session_metric_$key").performScrollTo().assertIsDisplayed()
        }
        // 分段文案（电量 / 电流 / 电压 / 温度 / 功率；「电量」在数据卡与分段中各出现一次）
        for (label in listOf("电量", "电流", "电压", "温度", "功率")) {
            assertTrue(
                "missing metric label: $label",
                composeRule.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty(),
            )
        }
        // 会话数据卡
        composeRule.onNodeWithText("12-24 08:56 → 09:01 · PPS").assertExists()
        composeRule.onNodeWithText("43% → 53%").assertExists()

        // 返回充电列表
        composeRule.onNodeWithContentDescription("返回").performClick()
        waitForText("充电分析")
        composeRule.onNodeWithText("22 次充电会话 · 21 次完整").assertIsDisplayed()
    }

    @Test
    fun trendDefaultsToLatestSevenDaysAndOnlyOffersShortcutsInDialog() {
        clickTab("tab_TREND")
        waitForTag("trend_range_picker")
        composeRule.onNodeWithText("2026-12-18  →  2026-12-24").assertExists()
        composeRule.onNodeWithTag("trend_granularity").assertTextEquals("按天")
        // 最近四天只有 12-22 是有效满电，其余三天不补零。
        composeRule.onNodeWithTag("trend_points").assertTextEquals("4 个数据点")
        for ((days, grain) in listOf(30 to "按天", 90 to "按周", 365 to "按月", 7 to "按天")) {
            val tag = "trend_range_$days"
            composeRule.onNodeWithTag(tag).assertDoesNotExist()
            composeRule.onNodeWithTag("trend_range_picker").performScrollTo().performClick()
            composeRule.onNodeWithTag(tag).performScrollTo().performClick()
            composeRule.onNodeWithText("应用范围").performScrollTo().performClick()
            composeRule.onNodeWithTag(tag).assertDoesNotExist()
            composeRule.onNodeWithTag("trend_granularity").assertTextEquals(grain)
            composeRule.onNodeWithText("共 $days 天 · 含首尾").assertExists()
        }
    }

    @Test
    fun trendSupportsReverseCrossMonthSelectionCancelAndEmptyMetric() {
        clickTab("tab_TREND")
        waitForTag("trend_range_picker")
        fun open() = composeRule.onNodeWithTag("trend_range_picker").performScrollTo().performClick()
        fun select(date: String) = composeRule.onNodeWithContentDescription(date).performScrollTo().performClick()
        fun action(label: String) = composeRule.onNodeWithText(label).performScrollTo().performClick()
        open()
        action("重新选择")
        select("2026-12-02")
        composeRule.onNodeWithText("应用范围").assertIsNotEnabled()
        if (composeRule.onAllNodesWithContentDescription("2026-11-30").fetchSemanticsNodes().isEmpty()) {
            select("上个月")
        }
        select("2026-11-30")
        action("应用范围")
        composeRule.onNodeWithText("2026-11-30  →  2026-12-02").assertExists()
        composeRule.onNodeWithTag("trend_points").assertTextEquals("3 个数据点")
        open()
        action("重新选择")
        action("取消")
        composeRule.onNodeWithText("2026-11-30  →  2026-12-02").assertExists()
        open()
        if (composeRule.onAllNodesWithContentDescription("2026-12-23").fetchSemanticsNodes().isEmpty()) {
            select("下个月")
        }
        select("2026-12-23")
        select("2026-12-24")
        action("应用范围")
        composeRule.onNodeWithText("所选区间暂无满电容量数据").assertExists()
    }

    @Test
    fun overviewTrustAndExpandableThresholds() {
        composeRule.onNodeWithText("初步估算", substring = true).assertExists()
        composeRule.onNodeWithText("超高循环").assertExists()
        composeRule.onNodeWithText("可信度较低").assertExists()
        clickTab("tab_SETTINGS")
        for (kind in com.batteryscout.app.data.ThresholdRules.Kind.entries) {
            val row = composeRule.onNodeWithTag("threshold_${kind.name}")
            val details = composeRule.onNodeWithTag("threshold_details_${kind.name}")
            details.assertDoesNotExist()
            row.performScrollTo().performClick()
            details.assertExists()
            row.performScrollTo().performClick()
            details.assertDoesNotExist()
        }
    }

    @Test
    fun invalidCapacityKeepsFocusAndDoneClosesKeyboardForValidValue() {
        clickTab("tab_SETTINGS")
        val field = composeRule.onNodeWithTag("design_capacity_input").performScrollTo().performClick()
        field.performTextReplacement("42")
        composeRule.onNodeWithTag("save_design").performClick()
        field.assertIsFocused()
        field.performTextReplacement("3200")
        field.performImeAction()
        waitForText("设计容量已更新为 3200 mAh")
        field.assertIsNotFocused()
    }

    @Test
    fun settingDesignCapacityTo3600UpdatesOverviewHealthTo806() {
        try {
            clickTab("tab_SETTINGS")
            waitForText("电池参数与日志数据")

            // 初始预览 90.6%（健康）
            composeRule.onNodeWithTag("settings_health_preview").assertTextEquals("90.6%")

            // 改为 3600 并保存
            composeRule.onNodeWithTag("design_capacity_input")
                .performScrollTo()
                .performClick()
                .performTextReplacement("3600")
            composeRule.onNodeWithTag("save_design").performClick()

            waitForText("设计容量已更新为 3600 mAh")
            composeRule.onNodeWithTag("design_capacity_input").assertIsNotFocused()
            // 设置页预览更新为 80.6%（尚可）
            waitForTagTextExact("settings_health_preview", "80.6%")
            composeRule.onNodeWithTag("settings_health_preview").assertTextEquals("80.6%")
            composeRule.onNodeWithText("（尚可）").assertExists()

            // 回概览页：健康度变为 80.6%，设计容量文案联动
            clickTab("tab_OVERVIEW")
            waitForTagTextExact("health_pct", "80.6")
            composeRule.onNodeWithTag("health_pct").assertIsDisplayed().assertTextEquals("80.6")
            composeRule.onNodeWithTag("hero_fcc").assertTextEquals("2900")
            composeRule.onNodeWithText("设计容量 3600 mAh", substring = true).assertIsDisplayed()
            // 健康度评级同步变为「尚可」（Hero chip 与 FCC KPI 徽章各一处）
            assertTrue(
                "expected 尚可 rating on overview",
                composeRule.onAllNodesWithText("尚可").fetchSemanticsNodes().isNotEmpty(),
            )
        } finally {
            // 测试结束改回 3200，避免影响其他用例
            restoreDesignCapacity3200()
        }
    }

    private fun restoreDesignCapacity3200() {
        clickTab("tab_SETTINGS")
        waitForText("电池参数与日志数据")
        composeRule.onNodeWithTag("design_capacity_input")
            .performScrollTo()
            .performTextReplacement("3200")
        composeRule.onNodeWithTag("save_design").performClick()
        waitForTagTextExact("settings_health_preview", "90.6%")
        composeRule.onNodeWithTag("settings_health_preview").assertTextEquals("90.6%")

        clickTab("tab_OVERVIEW")
        waitForTagTextExact("health_pct", "90.6")
        composeRule.onNodeWithTag("health_pct").assertTextEquals("90.6")
        composeRule.onNodeWithText("设计容量 3200 mAh", substring = true).assertIsDisplayed()
    }
}
