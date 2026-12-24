package com.batteryscout.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings

internal object SyncNotifications {
    const val CHANNEL = "log_sync"

    fun createChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, "日志同步", NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    fun enabled(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        val channel = manager.getNotificationChannel(CHANNEL) ?: return false
        return manager.areNotificationsEnabled() && channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun post(context: Context, message: String, id: Int = 1): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        createChannel(context)
        if (!enabled(context)) return false
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("Battery Scout")
            .setContentText(message)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        return try {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return false
            manager.notify(id, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }
}

internal fun Context.openSystemPage(page: Intent?, onToast: (String) -> Unit) {
    val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
    for (intent in listOfNotNull(page, details, Intent(Settings.ACTION_SETTINGS))) {
        try {
            startActivity(intent)
            if (intent !== page) onToast("请在系统设置中手动查找电池监控 的对应权限")
            return
        } catch (_: ActivityNotFoundException) {
            continue
        } catch (_: SecurityException) {
            continue
        }
    }
    onToast("无法打开系统设置，请手动前往")
}

internal fun autoStartPage(): Intent? = when (Build.MANUFACTURER.lowercase()) {
    "meizu" -> Intent().setClassName("com.meizu.safe", "com.meizu.safe.permission.SmartBGActivity")
    "xiaomi", "redmi", "poco" -> Intent().setClassName(
        "com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity",
    )
    "huawei", "honor" -> Intent().setClassName(
        "com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
    )
    "vivo", "iqoo" -> Intent().setClassName(
        "com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
    )
    "oppo", "realme", "oneplus" -> Intent().setClassName(
        "com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity",
    )
    else -> null
}
