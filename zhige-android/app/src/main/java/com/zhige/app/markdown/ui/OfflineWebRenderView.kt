package com.zhige.app.markdown.ui

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.TextView
import com.zhige.app.core.log.ZhiGeLog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zhige.app.core.network.NetworkFactory
import com.zhige.app.ui.theme.ZhiGeTheme
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import org.json.JSONObject

/**
 * 传递给本地离线 `render_host.html` 的渲染负载。
 *
 * @property type        渲染类型：`mermaid` 或 `katex`
 * @property source      Mermaid 图表源码或 LaTeX 公式源码
 * @property dark        当前是否为暗黑主题
 * @property displayMode KaTeX 是否以居中展示模式渲染
 * @property zoomable    是否处于全屏缩放预览态
 */
@Serializable
private data class OfflineRenderPayload(
    val type: String,
    val source: String,
    val dark: Boolean,
    val displayMode: Boolean = true,
    val zoomable: Boolean = false,
)

/**
 * WebView JS 回调桥接器，用于接收 `render_host.html` 加载完成与内容实际像素高度。
 *
 * @property onHostReady      页面就绪回调
 * @property onHeightMeasured 内容高度（CSS px）回传回调
 */
class OfflineFormulaMermaidBridge(
    private val onHostReady: () -> Unit,
    private val onHeightMeasured: (Int) -> Unit,
) {
    /**
     * 供前端脚本通知页面已就绪。
     */
    @JavascriptInterface
    fun onReady() {
        onHostReady()
    }

    /**
     * 供前端脚本回传实际渲染后的 CSS 像素高度。
     *
     * @param heightPx 高度（CSS px）
     */
    @JavascriptInterface
    fun onHeightMeasured(heightPx: Int) {
        onHeightMeasured.invoke(heightPx)
    }
}

/**
 * 离线 Mermaid 图表渲染卡片：100% 使用打包进 `assets/markdown/mermaid.min.js` 的本地资产渲染，
 * 零网络 CDN 依赖，点击可拉起全屏双指缩放查看弹窗。
 *
 * @param source Mermaid 图表源码
 * @param isDark 当前是否为暗黑主题
 */
@Composable
fun OfflineMermaidBlockView(
    source: String,
    isDark: Boolean,
) {
    val colors = ZhiGeTheme.colors
    var showFullscreen by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.bgSubtle)
            .border(1.dp, colors.borderDefault, RoundedCornerShape(12.dp))
            .clickable { showFullscreen = true }
            .padding(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "MERMAID 图表",
                fontSize = 11.sp,
                color = colors.textMuted,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ZoomIn,
                    contentDescription = "点击全屏缩放查看",
                    tint = colors.accent,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = "全屏缩放",
                    fontSize = 11.sp,
                    color = colors.accent,
                )
            }
        }
        OfflineAssetWebView(
            type = "mermaid",
            source = source,
            isDark = isDark,
            displayMode = true,
            zoomable = false,
            minHeightDp = 120,
            maxHeightDp = 520,
        )
    }

    if (showFullscreen) {
        FullscreenMermaidDialog(
            source = source,
            isDark = isDark,
            onDismiss = { showFullscreen = false },
        )
    }
}

/**
 * 离线 KaTeX 独立公式块渲染视图（使用本地 `assets/markdown/katex.min.js` 与离线字体）。
 *
 * @param latex  LaTeX 数学公式源码
 * @param isDark 当前是否为暗黑主题
 */
@Composable
fun OfflineMathBlockView(
    latex: String,
    isDark: Boolean,
) {
    val colors = ZhiGeTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.bgSubtle)
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        OfflineAssetWebView(
            type = "katex",
            source = latex,
            isDark = isDark,
            displayMode = true,
            zoomable = false,
            minHeightDp = 48,
            maxHeightDp = 280,
        )
    }
}

/**
 * 全屏双指缩放查看 Mermaid 图表弹窗。
 *
 * @param source    Mermaid 图表源码
 * @param isDark    当前是否为暗黑主题
 * @param onDismiss 关闭弹窗回调
 */
@Composable
private fun FullscreenMermaidDialog(
    source: String,
    isDark: Boolean,
    onDismiss: () -> Unit,
) {
    val colors = ZhiGeTheme.colors
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.bgCanvas),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.bgElevated)
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Mermaid 图表（支持双指缩放与拖动）",
                    fontSize = 14.sp,
                    color = colors.textPrimary,
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭全屏预览",
                        tint = colors.textPrimary,
                    )
                }
            }
            Box(modifier = Modifier.fillMaxSize()) {
                OfflineAssetWebView(
                    type = "mermaid",
                    source = source,
                    isDark = isDark,
                    displayMode = true,
                    zoomable = true,
                    fillParent = true,
                )
            }
        }
    }
}

/**
 * 底层离线资产 WebView 封装：禁止访问任何外网 URL，仅加载本地 `file:///android_asset/markdown/render_host.html`。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun OfflineAssetWebView(
    type: String,
    source: String,
    isDark: Boolean,
    displayMode: Boolean,
    zoomable: Boolean,
    minHeightDp: Int = 60,
    maxHeightDp: Int = 480,
    fillParent: Boolean = false,
) {
    var measuredHeightDp by remember(type, source) { mutableIntStateOf(minHeightDp) }
    var hostReady by remember { mutableStateOf(false) }
    val payloadJson = remember(type, source, isDark, displayMode, zoomable) {
        NetworkFactory.appJson.encodeToString(
            OfflineRenderPayload(
                type = type,
                source = source,
                dark = isDark,
                displayMode = displayMode,
                zoomable = zoomable,
            ),
        )
    }

    val modifier = if (fillParent) {
        Modifier.fillMaxSize()
    } else {
        Modifier
            .fillMaxWidth()
            .height(measuredHeightDp.coerceIn(minHeightDp, maxHeightDp).dp)
    }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            val container = FrameLayout(context)
            try {
                val webView = WebView(context).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    setBackgroundColor(AndroidColor.TRANSPARENT)
                    isVerticalScrollBarEnabled = zoomable
                    isHorizontalScrollBarEnabled = true
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = false
                        allowFileAccess = true
                        allowContentAccess = false
                        blockNetworkLoads = true
                        cacheMode = WebSettings.LOAD_NO_CACHE
                        builtInZoomControls = zoomable
                        displayZoomControls = false
                        setSupportZoom(zoomable)
                        useWideViewPort = zoomable
                        loadWithOverviewMode = zoomable
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): Boolean = true
                    }
                    addJavascriptInterface(
                        OfflineFormulaMermaidBridge(
                            onHostReady = {
                                post {
                                    hostReady = true
                                    evaluateJavascript("window.renderBlock(${JSONObject.quote(payloadJson)})", null)
                                }
                            },
                            onHeightMeasured = { h ->
                                post {
                                    measuredHeightDp = (h + 12).coerceIn(minHeightDp, maxHeightDp)
                                }
                            },
                        ),
                        "ZhiGeBridge",
                    )
                    loadUrl("file:///android_asset/markdown/render_host.html")
                }
                container.tag = webView
                container.addView(webView)
            } catch (ex: Throwable) {
                ZhiGeLog.e("知阁离线渲染", "初始化离线 WebView 失败，已降级为源码显示：${ex.message}", ex)
                container.addView(
                    TextView(context).apply {
                        text = source
                        setTextColor(if (isDark) AndroidColor.LTGRAY else AndroidColor.DKGRAY)
                        setPadding(16, 12, 16, 12)
                    },
                )
            }
            container
        },
        update = { container ->
            val webView = container.tag as? WebView
            if (hostReady && webView != null) {
                webView.evaluateJavascript("window.renderBlock(${JSONObject.quote(payloadJson)})", null)
            }
        },
    )
}
