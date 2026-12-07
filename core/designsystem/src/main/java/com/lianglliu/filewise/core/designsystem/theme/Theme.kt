package com.lianglliu.filewise.core.designsystem.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = PrismIndigo80,
    secondary = PrismSlate80,
    tertiary = PrismCyan80
)

private val LightColorScheme = lightColorScheme(
    primary = PrismIndigo40,
    secondary = PrismSlate40,
    tertiary = PrismCyan40
)

/**
 * Android 12+（S, API 31）默认启用 Material You 动态取色；
 * 低版本回落品牌静态色板。传 dynamicColor = false 可强制静态色。
 */
@Composable
fun FileWiseTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    CompositionLocalProvider(
        LocalFwSyntaxColors provides if (darkTheme) DarkSyntaxColors else LightSyntaxColors
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
