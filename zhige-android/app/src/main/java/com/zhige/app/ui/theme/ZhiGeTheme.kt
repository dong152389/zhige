package com.zhige.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

/**
 * 主题显示模式枚举：跟随系统、亮色纸感或深邃暗黑。
 */
enum class ThemeMode(val storageKey: String, val label: String) {
    /** 跟随系统自动切换亮暗色。 */
    SYSTEM("system", "跟随系统"),

    /** 固定使用亮色纸感主题。 */
    LIGHT("light", "亮色纸感"),

    /** 固定使用深邃暗黑主题。 */
    DARK("dark", "深邃暗黑");

    companion object {
        /**
         * 根据持久化键值反序列化主题模式，非法值默认回退至 [SYSTEM]。
         *
         * @param raw 持久化字符串
         * @return 匹配的主题模式枚举
         */
        fun fromKey(raw: String?): ThemeMode =
            entries.firstOrNull { it.storageKey == raw } ?: SYSTEM
    }
}

/**
 * 正文阅读字号档位枚举（小 / 标准 / 大）。
 *
 * @property storageKey 持久化存储键名
 * @property label      界面展示标签
 * @property scale      相对标准正文的字号缩放倍率
 */
enum class ReaderFontScale(val storageKey: String, val label: String, val scale: Float) {
    /** 紧凑小字号（90%）。 */
    SMALL("small", "小", 0.90f),

    /** 标准阅读字号（100%）。 */
    MEDIUM("medium", "标准", 1.00f),

    /** 舒适大字号（114%）。 */
    LARGE("large", "大", 1.14f);

    companion object {
        /**
         * 根据持久化键值解析阅读字号档位，默认返回 [MEDIUM]。
         *
         * @param raw 持久化字符串
         * @return 匹配的阅读字号枚举
         */
        fun fromKey(raw: String?): ReaderFontScale =
            entries.firstOrNull { it.storageKey == raw } ?: MEDIUM
    }
}

/**
 * 局部组合提供器，用于在任意 Compose 树节点访问知阁完整语义颜色。
 */
val LocalZhiGeColors = staticCompositionLocalOf { ZhiGeLightColors }

/**
 * 知阁统一圆角规格（对齐 `tokens.css`：sm 6dp / md 8dp / lg 12dp / xl 16dp）。
 */
val ZhiGeShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

/**
 * 知阁主题访问入口，提供对自定义语义调色板的快捷读取。
 */
object ZhiGeTheme {
    /**
     * 当前生效的知阁语义调色板。
     */
    val colors: ZhiGeColors
        @Composable
        @ReadOnlyComposable
        get() = LocalZhiGeColors.current
}

/**
 * 知阁根主题容器：严格禁止 Material You 动态取色，全站统一由平台把控 Teal 纸感亮色与深邃暗黑美学。
 *
 * @param themeMode 当前主题模式
 * @param content   子界面组合内容
 */
@Composable
fun ZhiGeAppTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colors = if (isDark) ZhiGeDarkColors else ZhiGeLightColors

    val materialColorScheme = if (isDark) {
        darkColorScheme(
            primary = colors.accent,
            onPrimary = colors.onAccent,
            primaryContainer = colors.accentSoft,
            onPrimaryContainer = colors.accent,
            secondary = colors.calloutInfo,
            onSecondary = colors.onAccent,
            background = colors.bgPage,
            onBackground = colors.textPrimary,
            surface = colors.bgCanvas,
            onSurface = colors.textPrimary,
            surfaceVariant = colors.bgSubtle,
            onSurfaceVariant = colors.textSecondary,
            surfaceContainerLowest = colors.bgPage,
            surfaceContainerLow = colors.bgCanvas,
            surfaceContainer = colors.bgSubtle,
            surfaceContainerHigh = colors.bgElevated,
            surfaceContainerHighest = colors.bgMuted,
            outline = colors.borderDefault,
            outlineVariant = colors.borderSubtle,
            error = colors.err,
            onError = colors.onAccent,
        )
    } else {
        lightColorScheme(
            primary = colors.accent,
            onPrimary = colors.onAccent,
            primaryContainer = colors.accentSoft,
            onPrimaryContainer = colors.accentPressed,
            secondary = colors.calloutInfo,
            onSecondary = colors.onAccent,
            background = colors.bgPage,
            onBackground = colors.textPrimary,
            surface = colors.bgCanvas,
            onSurface = colors.textPrimary,
            surfaceVariant = colors.bgSubtle,
            onSurfaceVariant = colors.textSecondary,
            surfaceContainerLowest = colors.bgCanvas,
            surfaceContainerLow = colors.bgPage,
            surfaceContainer = colors.bgSubtle,
            surfaceContainerHigh = colors.bgElevated,
            surfaceContainerHighest = colors.bgMuted,
            outline = colors.borderDefault,
            outlineVariant = colors.borderSubtle,
            error = colors.err,
            onError = colors.onAccent,
        )
    }

    CompositionLocalProvider(LocalZhiGeColors provides colors) {
        MaterialTheme(
            colorScheme = materialColorScheme,
            typography = ZhiGeTypography,
            shapes = ZhiGeShapes,
            content = content,
        )
    }
}
