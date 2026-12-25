package com.batteryscout.app

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.content.pm.PackageInfoCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UpdateCheckUiTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun openSettings() {
        composeRule.waitUntil(30_000) {
            composeRule.onAllNodesWithText("从电池日志开始").fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithText("电池概览").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("tab_SETTINGS").performClick()
    }

    @Test
    fun showsInstalledVersionAndManualCheck() {
        val app = composeRule.activity.application
        val info = app.packageManager.getPackageInfo(app.packageName, 0)
        assertEquals("电池监控", app.packageManager.getApplicationLabel(app.applicationInfo).toString())
        composeRule.onNodeWithTag("version_text").performScrollTo()
            .assertTextEquals("${info.versionName} (build ${PackageInfoCompat.getLongVersionCode(info)})")
        composeRule.onNodeWithTag("check_update").assertHasClickAction().assertTextEquals("检查更新")
        composeRule.onNodeWithTag("update_tab_dot").assertDoesNotExist()
        composeRule.onNodeWithTag("tab_OVERVIEW").performClick()
        val overview = if (composeRule.onAllNodesWithText("电池概览").fetchSemanticsNodes().isEmpty()) "Battery Scout" else "电池概览"
        composeRule.onNodeWithText(overview).assertIsDisplayed()
        composeRule.onNodeWithTag("update_banner").assertDoesNotExist()
    }

    @Test
    fun directorySheetCanBeCancelledWithoutChangingSource() {
        composeRule.onNodeWithText("选择日志目录").performScrollTo().performClick()
        composeRule.onNodeWithText("选择文件夹").assertIsDisplayed().assertHasClickAction()
        composeRule.onNodeWithText("取消").performClick()
        composeRule.onNodeWithText("选择文件夹").assertDoesNotExist()
        composeRule.onNodeWithText("选择日志目录").performScrollTo().assertIsDisplayed()
    }
}
