package com.zhige.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * 知阁全站自定义语义调色板，严格对齐 Web 端 `tokens.css` 的纸感亮色与深邃暗黑双主题。
 *
 * @property isDark 是否为暗黑模式
 * @property bgPage 页面底层背景色
 * @property bgCanvas 主内容画布背景色
 * @property bgSubtle 轻量卡片或次级区域背景色
 * @property bgElevated 浮层、弹窗与底部导航背景色
 * @property bgMuted 静音标签或输入框底色
 * @property textPrimary 主标题与正文主色
 * @property textSecondary 次级正文与说明文字色
 * @property textMuted 辅助元数据与时间戳文字色
 * @property textFaint 占位符与弱提示文字色
 * @property onAccent 主品牌色上的反白/深色前景
 * @property accent 品牌主色（Teal）
 * @property accentHover 品牌悬停/强调色
 * @property accentPressed 品牌按压色
 * @property accentSoft 品牌极浅柔和底色
 * @property ok 成功语义色
 * @property warn 警告语义色
 * @property err 错误语义色
 * @property borderSubtle 极细分割线颜色
 * @property borderDefault 常规边框颜色
 * @property borderStrong 强边框与聚焦态外框颜色
 * @property codeBg 代码块内容区底色
 * @property codeHeader 代码块顶栏底色
 * @property codeText 代码块默认文字色
 * @property inlineCodeText 行内代码文字色
 * @property inlineCodeBg 行内代码底色
 * @property calloutTip 提示类 Callout 主色
 * @property calloutInfo 说明类 Callout 主色
 * @property calloutNote 笔记类 Callout 主色
 * @property calloutWarning 注意类 Callout 主色
 * @property calloutDanger 警告类 Callout 主色
 * @property palette 8 色确定性专题/标签调色板
 */
@Immutable
data class ZhiGeColors(
    val isDark: Boolean,
    val bgPage: Color,
    val bgCanvas: Color,
    val bgSubtle: Color,
    val bgElevated: Color,
    val bgMuted: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val textFaint: Color,
    val onAccent: Color,
    val accent: Color,
    val accentHover: Color,
    val accentPressed: Color,
    val accentSoft: Color,
    val ok: Color,
    val warn: Color,
    val err: Color,
    val borderSubtle: Color,
    val borderDefault: Color,
    val borderStrong: Color,
    val codeBg: Color,
    val codeHeader: Color,
    val codeText: Color,
    val inlineCodeText: Color,
    val inlineCodeBg: Color,
    val calloutTip: Color,
    val calloutInfo: Color,
    val calloutNote: Color,
    val calloutWarning: Color,
    val calloutDanger: Color,
    val palette: List<Color>,
)

/**
 * 亮色纸感调色板常量定义。
 */
val ZhiGeLightColors = ZhiGeColors(
    isDark = false,
    bgPage = Color(0xFFF5F7FA),
    bgCanvas = Color(0xFFFFFFFF),
    bgSubtle = Color(0xFFF8FAFC),
    bgElevated = Color(0xFFFFFFFF),
    bgMuted = Color(0xFFEEF2F6),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF475569),
    textMuted = Color(0xFF64748B),
    textFaint = Color(0xFF94A3B8),
    onAccent = Color(0xFFFFFFFF),
    accent = Color(0xFF0D9488),
    accentHover = Color(0xFF0F766E),
    accentPressed = Color(0xFF115E59),
    accentSoft = Color(0x140D9488),
    ok = Color(0xFF059669),
    warn = Color(0xFFD97706),
    err = Color(0xFFDC2626),
    borderSubtle = Color(0x0F0F172A),
    borderDefault = Color(0x170F172A),
    borderStrong = Color(0x290F172A),
    codeBg = Color(0xFFF8FAFC),
    codeHeader = Color(0xFFF1F5F9),
    codeText = Color(0xFF1E293B),
    inlineCodeText = Color(0xFF0F766E),
    inlineCodeBg = Color(0x140D9488),
    calloutTip = Color(0xFF0D9488),
    calloutInfo = Color(0xFF2563EB),
    calloutNote = Color(0xFF7C3AED),
    calloutWarning = Color(0xFFD97706),
    calloutDanger = Color(0xFFE11D48),
    palette = listOf(
        Color(0xFF0D9488), // Teal
        Color(0xFF2563EB), // Cobalt
        Color(0xFF7C3AED), // Violet
        Color(0xFFD97706), // Amber
        Color(0xFFEA580C), // Coral
        Color(0xFFE11D48), // Rose
        Color(0xFF0891B2), // Cyan
        Color(0xFF4F46E5), // Indigo
    ),
)

/**
 * 深邃暗黑调色板常量定义。
 */
val ZhiGeDarkColors = ZhiGeColors(
    isDark = true,
    bgPage = Color(0xFF080C14),
    bgCanvas = Color(0xFF0B0F17),
    bgSubtle = Color(0xFF0E1420),
    bgElevated = Color(0xFF111827),
    bgMuted = Color(0xFF182234),
    textPrimary = Color(0xFFE2E8F0),
    textSecondary = Color(0xFF94A3B8),
    textMuted = Color(0xFF7C8AA5),
    textFaint = Color(0xFF55627A),
    onAccent = Color(0xFF042F2E),
    accent = Color(0xFF2DD4BF),
    accentHover = Color(0xFF5EEAD4),
    accentPressed = Color(0xFF14B8A6),
    accentSoft = Color(0x1A2DD4BF),
    ok = Color(0xFF34D399),
    warn = Color(0xFFFBBF24),
    err = Color(0xFFFB7185),
    borderSubtle = Color(0x11FFFFFF),
    borderDefault = Color(0x17FFFFFF),
    borderStrong = Color(0x29FFFFFF),
    codeBg = Color(0xFF0F1522),
    codeHeader = Color(0xFF141C2D),
    codeText = Color(0xFFDBE4F0),
    inlineCodeText = Color(0xFF5EEAD4),
    inlineCodeBg = Color(0x1E2DD4BF),
    calloutTip = Color(0xFF2DD4BF),
    calloutInfo = Color(0xFF60A5FA),
    calloutNote = Color(0xFFA78BFA),
    calloutWarning = Color(0xFFFBBF24),
    calloutDanger = Color(0xFFFB7185),
    palette = listOf(
        Color(0xFF2DD4BF), // Teal
        Color(0xFF60A5FA), // Cobalt
        Color(0xFFA78BFA), // Violet
        Color(0xFFFBBF24), // Amber
        Color(0xFFFB923C), // Coral
        Color(0xFFFB7185), // Rose
        Color(0xFF22D3EE), // Cyan
        Color(0xFF818CF8), // Indigo
    ),
)

/**
 * 根据给定键名从 8 色确定性调色板中计算稳定颜色，用于专题、分类与标签的视觉区分。
 *
 * @param key 分类名、标签名或专题标识
 * @return 与当前主题匹配的稳定语义色
 */
fun ZhiGeColors.deterministicHue(key: String): Color {
    if (palette.isEmpty()) return accent
    var hash = 0
    for (ch in key) {
        hash = (hash * 31 + ch.code) and 0x7FFFFFFF
    }
    return palette[hash % palette.size]
}

/**
 * 解析 Callout 命名色板或十六进制颜色值，与 Web 端 `renderer.ts` 保持完全一致。
 *
 * @param nameOrHex 颜色名称（如 `blue`、`green`、`grey`）或 `#RGB`/`#RRGGBB`
 * @param isDark    当前是否为暗黑主题
 * @return 解析后的 Compose 颜色；无法解析时返回 `null`
 */
fun resolveCalloutColor(nameOrHex: String, isDark: Boolean): Color? {
    val normalized = nameOrHex.trim().lowercase()
    if (normalized.startsWith("#")) {
        return parseHexColor(normalized)
    }
    return when (normalized) {
        "black" -> if (isDark) Color(0xFFCBD5E1) else Color(0xFF1F2937)
        "gray", "grey" -> if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
        "blue" -> if (isDark) Color(0xFF60A5FA) else Color(0xFF2563EB)
        "green" -> if (isDark) Color(0xFF34D399) else Color(0xFF059669)
        "orange" -> if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706)
        "red" -> if (isDark) Color(0xFFF87171) else Color(0xFFDC2626)
        "purple" -> if (isDark) Color(0xFFA78BFA) else Color(0xFF7C3AED)
        "cyan" -> if (isDark) Color(0xFF22D3EE) else Color(0xFF0891B2)
        "yellow" -> if (isDark) Color(0xFFFACC15) else Color(0xFFCA8A04)
        "pink" -> if (isDark) Color(0xFFF472B6) else Color(0xFFDB2777)
        else -> null
    }
}

/**
 * 将 `#RGB` 或 `#RRGGBB` 十六进制颜色字符串解析为 Compose [Color]。
 *
 * @param raw 十六进制颜色文本
 * @return 合法时返回对应颜色，否则返回 `null`
 */
fun parseHexColor(raw: String): Color? {
    val hex = raw.trim().removePrefix("#")
    val expanded = when (hex.length) {
        3 -> buildString {
            for (c in hex) {
                append(c)
                append(c)
            }
        }
        6 -> hex
        else -> return null
    }
    val rgb = expanded.toLongOrNull(16) ?: return null
    return Color((0xFF000000L or rgb).toInt())
}
