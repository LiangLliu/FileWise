package com.lianglliu.filewise

import android.graphics.Color
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge

/**
 * 系统栏（状态栏 / 导航栏）样式跟随应用内主题（图片查看器场景可强制深色以保证白字清晰）。
 * 在 Android 8-9 上浅色导航栏传入半透明深色遮罩，避免白色图标在浅色底上不可读。
 */
internal fun ComponentActivity.applyThemedSystemBars(darkTheme: Boolean) {
    val statusStyle = if (darkTheme) {
        SystemBarStyle.dark(Color.TRANSPARENT)
    } else {
        SystemBarStyle.light(Color.TRANSPARENT, Color.argb(0x80, 0x1B, 0x1B, 0x1B))
    }
    val navStyle = if (darkTheme) {
        SystemBarStyle.dark(Color.TRANSPARENT)
    } else {
        val darkScrim = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Color.TRANSPARENT
        } else {
            Color.argb(0x80, 0x1B, 0x1B, 0x1B)
        }
        SystemBarStyle.light(Color.TRANSPARENT, darkScrim)
    }
    enableEdgeToEdge(statusBarStyle = statusStyle, navigationBarStyle = navStyle)
}
