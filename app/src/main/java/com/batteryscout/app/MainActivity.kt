package com.batteryscout.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.batteryscout.app.ui.BatteryScoutApp
import com.batteryscout.app.ui.BatteryViewModel
import com.batteryscout.app.ui.theme.BatteryScoutTheme

/** 应用入口：Edge-to-Edge 深色 Compose 界面。 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SyncNotifications.createChannel(this)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            BatteryScoutTheme {
                val viewModel: BatteryViewModel = viewModel()
                BatteryScoutApp(viewModel = viewModel)
            }
        }
    }
}
