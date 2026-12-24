package com.batteryscout.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.batteryscout.app.data.update.UpdateChange
import com.batteryscout.app.data.update.UpdateInfo
import com.batteryscout.app.ui.screens.UpdateSheetHost
import com.batteryscout.app.ui.theme.BatteryScoutTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UpdateSheetUiTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val info = UpdateInfo(
        versionName = "2.0.0",
        releaseUrl = "https://example.com/releases/v2.0.0",
        apkSizeMb = 8.0,
        publishedAt = "2026-12-24",
        changelog = List(20) { UpdateChange(tag = "改进", text = "更新内容 $it") },
        apkUrl = "https://example.com/app.apk",
        apkBytes = 8_388_608L,
        sha256 = "a".repeat(64),
    )
    private var visible by mutableStateOf(true)
    private var progress by mutableStateOf<Float?>(null)
    private var verifying by mutableStateOf(false)
    private var error by mutableStateOf<String?>(null)
    private var downloads = 0
    private var cancellations = 0
    private var installs = 0

    private fun showSheet() {
        compose.setContent {
            BatteryScoutTheme {
                Box(Modifier.size(width = 300.dp, height = 320.dp)) {
                    UpdateSheetHost(
                        visible = visible,
                        info = info,
                        currentVersion = "1.0.0",
                        downloadProgress = progress,
                        onDismiss = { visible = false },
                        onStartDownload = {
                            downloads++
                            error = null
                            progress = 0f
                        },
                        onInstall = { installs++ },
                        onCancelDownload = {
                            cancellations++
                            progress = null
                        },
                        error = error,
                        verifying = verifying,
                    )
                }
            }
        }
    }

    @Test
    fun smallScreen_downloadAndInstallRequireSeparateClicks() {
        showSheet()
        compose.onNodeWithText("下载更新").assertIsDisplayed()
        compose.onNodeWithText("改进 更新内容 19").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, downloads) }
        compose.onNodeWithText("下载更新").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, downloads)
            progress = 0.42f
        }
        compose.onNodeWithText("正在下载更新包 · 42%").assertIsDisplayed()
        compose.onNodeWithTag("update_download_bar").assertIsDisplayed()
        compose.onNodeWithText("开始安装").assertDoesNotExist()
        compose.runOnIdle {
            progress = 1f
            verifying = true
        }
        compose.onNodeWithText("校验中").assertIsDisplayed()
        compose.onNodeWithText("开始安装").assertDoesNotExist()
        compose.onNodeWithText("下载更新").assertDoesNotExist()
        compose.runOnIdle { verifying = false }
        compose.onNodeWithText("开始安装").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, installs) }
        compose.onNodeWithText("开始安装").performClick()
        compose.runOnIdle { assertEquals(1, installs) }
    }

    @Test
    fun closeAndBackPreserveProgressUntilExplicitCancellation() {
        showSheet()
        compose.onNodeWithText("下载更新").performClick()
        compose.onNodeWithText("关闭").performClick()
        compose.onNodeWithTag("update_sheet").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(0, cancellations)
            progress = 0.5f
            visible = true
        }
        compose.onNodeWithText("正在下载更新包 · 50%").assertIsDisplayed()
        pressBack()
        compose.onNodeWithTag("update_sheet").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(0, cancellations)
            visible = true
        }
        compose.onNodeWithText("正在下载更新包 · 50%").assertIsDisplayed()
        compose.onNodeWithText("取消下载").performClick()
        compose.onNodeWithText("下载更新").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, cancellations) }
    }

    @Test
    fun failedVerificationBlocksInstallationAndAllowsRetry() {
        showSheet()
        compose.onNodeWithText("下载更新").performClick()
        compose.runOnIdle {
            progress = 1f
            error = "安装包校验失败"
        }
        compose.onNodeWithText("安装包校验失败").assertIsDisplayed()
        compose.onNodeWithText("开始安装").assertDoesNotExist()
        compose.onNodeWithText("重试").performClick()
        compose.onNodeWithTag("update_error").assertDoesNotExist()
        compose.onNodeWithText("正在下载更新包 · 0%").assertIsDisplayed()
        compose.runOnIdle { assertEquals(2, downloads) }
    }
}
