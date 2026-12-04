package com.xingheyuzhuan.shiguangschedule.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.materialkolor.PaletteStyle
import com.materialkolor.rememberDynamicColorScheme
import com.xingheyuzhuan.shiguangschedule.data.model.AppSettingsModel
import com.xingheyuzhuan.shiguangschedule.data.model.AppThemeMode

/**
 * 定义一个用于全局同步深色模式状态的 Local 变量
 */
val LocalIsDarkTheme = staticCompositionLocalOf { false }

/**
 * 外部调用的快捷主题函数
 * 自动根据 AppSettingsModel 处理所有主题逻辑
 */
@Composable
fun ShiguangScheduleTheme(
    settings: AppSettingsModel,
    content: @Composable () -> Unit
) {
    val darkTheme = when (settings.themeMode) {
        AppThemeMode.FOLLOW_SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }

    CompositionLocalProvider(LocalIsDarkTheme provides darkTheme) {
        ShiguangScheduleTheme(
            darkTheme = darkTheme,
            dynamicColor = settings.useDynamicColor,
            customLightPrimary = Color(settings.customLightPrimary),
            customDarkPrimary = Color(settings.customDarkPrimary),
            themeMode = settings.themeMode,
            content = content
        )
    }
}

/**
 * 核心主题实现函数（跨平台通用）
 */
@Composable
fun ShiguangScheduleTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    customLightPrimary: Color = DefaultThemeColor,
    customDarkPrimary: Color = DefaultThemeColor,
    themeMode: AppThemeMode = AppThemeMode.FOLLOW_SYSTEM,
    content: @Composable () -> Unit
) {
    val rawColorScheme = rememberColorScheme(
        darkTheme = darkTheme,
        dynamicColor = dynamicColor,
        customLightPrimary = customLightPrimary,
        customDarkPrimary = customDarkPrimary
    )

    // 浅色模式使用「晨光纸感」中性层阶；深色模式自动切换到专属「午夜靛蓝」暗夜层阶，
    // 让浅色清透、深色深邃不发闷，同时保留动态取色或用户自定义主色。
    val colorScheme = if (!darkTheme) {
        val isDefaultBrand = !dynamicColor && customLightPrimary == DefaultThemeColor
        rawColorScheme.copy(
            primary = if (isDefaultBrand) DefaultThemeColor else rawColorScheme.primary,
            onPrimary = if (isDefaultBrand) Color.White else rawColorScheme.onPrimary,
            primaryContainer = if (isDefaultBrand) LightAccentSoft else rawColorScheme.primaryContainer,
            onPrimaryContainer = if (isDefaultBrand) LightAccentInk else rawColorScheme.onPrimaryContainer,
            secondaryContainer = if (isDefaultBrand) LightAccentSoft else rawColorScheme.secondaryContainer,
            onSecondaryContainer = if (isDefaultBrand) LightAccentInk else rawColorScheme.onSecondaryContainer,
            background = LightCanvasBackground,
            onBackground = LightInkPrimary,
            surface = LightCanvasBackground,
            onSurface = LightInkPrimary,
            surfaceVariant = LightSurfaceSubtle,
            onSurfaceVariant = LightInkSecondary,
            surfaceContainerLowest = LightCardSurface,
            surfaceContainerLow = LightCardSurface,
            surfaceContainer = LightSurfaceSubtle,
            surfaceContainerHigh = LightSurfaceElevated,
            surfaceContainerHighest = LightSurfaceHighest,
            outline = LightOutlineMuted,
            outlineVariant = LightHairlineBorder
        )
    } else {
        val isDefaultBrand = !dynamicColor && customDarkPrimary == DefaultThemeColor
        rawColorScheme.copy(
            primary = if (isDefaultBrand) DarkAccentPrimary else rawColorScheme.primary,
            onPrimary = if (isDefaultBrand) DarkOnAccentPrimary else rawColorScheme.onPrimary,
            primaryContainer = if (isDefaultBrand) DarkAccentSoft else rawColorScheme.primaryContainer,
            onPrimaryContainer = if (isDefaultBrand) DarkAccentInk else rawColorScheme.onPrimaryContainer,
            secondaryContainer = if (isDefaultBrand) DarkAccentSoft else rawColorScheme.secondaryContainer,
            onSecondaryContainer = if (isDefaultBrand) DarkAccentInk else rawColorScheme.onSecondaryContainer,
            background = DarkCanvasBackground,
            onBackground = DarkInkPrimary,
            surface = DarkCanvasBackground,
            onSurface = DarkInkPrimary,
            surfaceVariant = DarkSurfaceSubtle,
            onSurfaceVariant = DarkInkSecondary,
            surfaceContainerLowest = DarkCardSurface,
            surfaceContainerLow = DarkCardSurface,
            surfaceContainer = DarkSurfaceSubtle,
            surfaceContainerHigh = DarkSurfaceElevated,
            surfaceContainerHighest = DarkSurfaceHighest,
            outline = DarkOutlineMuted,
            outlineVariant = DarkHairlineBorder
        )
    }

    // 应用平台特定的窗口与系统栏外观控制
    SetupPlatformThemeEffects(
        colorScheme = colorScheme,
        darkTheme = darkTheme,
        themeMode = themeMode
    )

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}

/**
 * 共享的 MaterialKolor 动态配色方案生成函数
 */
@Composable
fun rememberMaterialKolorScheme(
    darkTheme: Boolean,
    seedColor: Color,
    style: PaletteStyle = PaletteStyle.TonalSpot
): ColorScheme {
    return rememberDynamicColorScheme(
        seedColor = seedColor,
        isDark = darkTheme,
        style = style
    )
}

/**
 * 平台特定的配色生成声明
 */
@Composable
expect fun rememberColorScheme(
    darkTheme: Boolean,
    dynamicColor: Boolean,
    customLightPrimary: Color,
    customDarkPrimary: Color
): ColorScheme

/**
 * 平台特定的窗口与系统栏外观控制声明
 */
@Composable
expect fun SetupPlatformThemeEffects(
    colorScheme: ColorScheme,
    darkTheme: Boolean,
    themeMode: AppThemeMode
)

/**
 * 平台特定的能力：当前系统/平台是否支持 Dynamic Color (动态取色)
 */
expect val supportsDynamicColor: Boolean