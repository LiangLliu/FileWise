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
    primary = PrismDarkPrimary,
    onPrimary = PrismDarkOnPrimary,
    primaryContainer = PrismDarkPrimaryContainer,
    onPrimaryContainer = PrismDarkOnPrimaryContainer,
    secondary = PrismDarkSecondary,
    onSecondary = PrismDarkOnSecondary,
    secondaryContainer = PrismDarkSecondaryContainer,
    onSecondaryContainer = PrismDarkOnSecondaryContainer,
    tertiary = PrismDarkTertiary,
    onTertiary = PrismDarkOnTertiary,
    tertiaryContainer = PrismDarkTertiaryContainer,
    onTertiaryContainer = PrismDarkOnTertiaryContainer,
    background = PrismDarkSurface,
    onBackground = PrismDarkOnSurface,
    surface = PrismDarkSurface,
    onSurface = PrismDarkOnSurface,
    surfaceVariant = PrismDarkSurfaceVariant,
    onSurfaceVariant = PrismDarkOnSurfaceVariant,
    surfaceContainerLowest = PrismDarkSurfaceContainerLowest,
    surfaceContainerLow = PrismDarkSurfaceContainerLow,
    surfaceContainer = PrismDarkSurfaceContainer,
    surfaceContainerHigh = PrismDarkSurfaceContainerHigh,
    surfaceContainerHighest = PrismDarkSurfaceContainerHighest,
    outline = PrismDarkOutline,
    outlineVariant = PrismDarkOutlineVariant,
    error = PrismDarkError,
    onError = PrismDarkOnError,
    errorContainer = PrismDarkErrorContainer,
    onErrorContainer = PrismDarkOnErrorContainer,
    inverseSurface = PrismDarkInverseSurface,
    inverseOnSurface = PrismDarkInverseOnSurface,
    inversePrimary = PrismDarkInversePrimary
)

private val LightColorScheme = lightColorScheme(
    primary = PrismLightPrimary,
    onPrimary = PrismLightOnPrimary,
    primaryContainer = PrismLightPrimaryContainer,
    onPrimaryContainer = PrismLightOnPrimaryContainer,
    secondary = PrismLightSecondary,
    onSecondary = PrismLightOnSecondary,
    secondaryContainer = PrismLightSecondaryContainer,
    onSecondaryContainer = PrismLightOnSecondaryContainer,
    tertiary = PrismLightTertiary,
    onTertiary = PrismLightOnTertiary,
    tertiaryContainer = PrismLightTertiaryContainer,
    onTertiaryContainer = PrismLightOnTertiaryContainer,
    background = PrismLightSurface,
    onBackground = PrismLightOnSurface,
    surface = PrismLightSurface,
    onSurface = PrismLightOnSurface,
    surfaceVariant = PrismLightSurfaceVariant,
    onSurfaceVariant = PrismLightOnSurfaceVariant,
    surfaceContainerLowest = PrismLightSurfaceContainerLowest,
    surfaceContainerLow = PrismLightSurfaceContainerLow,
    surfaceContainer = PrismLightSurfaceContainer,
    surfaceContainerHigh = PrismLightSurfaceContainerHigh,
    surfaceContainerHighest = PrismLightSurfaceContainerHighest,
    outline = PrismLightOutline,
    outlineVariant = PrismLightOutlineVariant,
    error = PrismLightError,
    onError = PrismLightOnError,
    errorContainer = PrismLightErrorContainer,
    onErrorContainer = PrismLightOnErrorContainer,
    inverseSurface = PrismLightInverseSurface,
    inverseOnSurface = PrismLightInverseOnSurface,
    inversePrimary = PrismLightInversePrimary
)

/**
 * FileWise Prism Workbench 主题：
 * Android 12+（API 31）支持 Material You 动态取色（可在设置中切换）；
 * 关闭动态取色或低版本使用完整的 Prism Workbench 静态色板。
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
        LocalFwSyntaxColors provides if (darkTheme) DarkSyntaxColors else LightSyntaxColors,
        LocalFwFileTypeColors provides if (darkTheme) DarkFileTypeColors else LightFileTypeColors
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
