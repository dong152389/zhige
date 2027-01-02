package com.zhige.app.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.zhige.app.core.log.ZhiGeLog
import com.zhige.app.ui.theme.ZhiGeTheme

/**
 * 使用 Chrome Custom Tabs 打开外部链接，若设备无支持的浏览器则安全回退至系统浏览器 Intent。
 *
 * @param context    界面上下文
 * @param url        目标外链地址
 * @param toolbarArgb 顶栏品牌背景色 ARGB
 */
fun openExternalUrl(context: Context, url: String, toolbarArgb: Int) {
    val trimmed = url.trim()
    if (trimmed.isEmpty()) return
    try {
        val uri = Uri.parse(trimmed)
        val params = CustomTabColorSchemeParams.Builder()
            .setToolbarColor(toolbarArgb)
            .build()
        val customTabsIntent = CustomTabsIntent.Builder()
            .setDefaultColorSchemeParams(params)
            .setShowTitle(true)
            .build()
        customTabsIntent.launchUrl(context, uri)
    } catch (ex: Exception) {
        ZhiGeLog.w("知阁外链跳转", "Custom Tabs 启动失败，回退系统浏览器：${ex.message}")
        runCatching {
            val fallback = Intent(Intent.ACTION_VIEW, Uri.parse(trimmed)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        }
    }
}

/**
 * 全屏双指缩放与拖拽图片预览弹窗。
 *
 * @param imageUrl  完整图片 URL
 * @param alt       可选图片描述文字
 * @param onDismiss 关闭预览回调
 */
@Composable
fun FullscreenImagePreviewDialog(
    imageUrl: String,
    alt: String,
    onDismiss: () -> Unit,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF0080C14))
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val nextScale = (scale * zoom).coerceIn(1f, 4.5f)
                        scale = nextScale
                        offset = if (nextScale > 1f) offset + pan else Offset.Zero
                    }
                },
        ) {
            AsyncImage(
                model = imageUrl,
                contentDescription = alt.ifBlank { "全屏预览图片" },
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = alt.ifBlank { "双指缩放查看" },
                    color = Color.White.copy(alpha = 0.88f),
                    fontSize = 14.sp,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭预览",
                        tint = Color.White,
                    )
                }
            }
        }
    }
}

/**
 * 居中加载中占位视图。
 *
 * @param label 加载提示文案
 */
@Composable
fun ZhiGeLoadingState(
    label: String = "正在加载…",
    modifier: Modifier = Modifier,
) {
    val colors = ZhiGeTheme.colors
    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(
            color = colors.accent,
            strokeWidth = 2.5.dp,
            modifier = Modifier.size(30.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = label,
            fontSize = 13.5.sp,
            color = colors.textMuted,
        )
    }
}

/**
 * 统一空态或错误重试占位视图。
 *
 * @param title    主标题
 * @param subtitle 补充说明
 * @param onRetry  可选重试按钮回调
 */
@Composable
fun ZhiGeStatusPlaceholder(
    title: String,
    subtitle: String = "",
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = ZhiGeTheme.colors
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Rounded.CloudOff,
            contentDescription = null,
            tint = colors.textFaint,
            modifier = Modifier.size(44.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = title,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        if (subtitle.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                fontSize = 13.5.sp,
                color = colors.textMuted,
                textAlign = TextAlign.Center,
            )
        }
        if (onRetry != null) {
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onRetry,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.onAccent,
                ),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text(text = "重试")
            }
        }
    }
}

/**
 * 将字节大小格式化为易读的 B / KB / MB 文本。
 *
 * @param bytes 字节数
 * @return 格式化后的中文/标准容量字符串
 */
fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format("%.2f MB", mb)
}

/**
 * 将 ISO-8601 时间字符串精简为 `YYYY-MM-DD` 展示文本。
 *
 * @param rawIso 后端返回的时间字符串
 * @return 精简日期或空串
 */
fun formatShortDate(rawIso: String?): String {
    if (rawIso.isNullOrBlank()) return ""
    return rawIso.take(10)
}
