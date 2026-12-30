package com.zhige.app

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout

/**
 * 知阁 Android 客户端主界面 Activity。
 *
 * 通过轻量原生 WebView 直接承载远端部署的知阁 Web 站点，保持同源访问，
 * 并提供状态栏/输入法安全区适配、下拉刷新、物理返回键导航、站外链接系统浏览器跳转
 * 以及图片与 Markdown 文件上传选择等原生移动端能力。
 */
class MainActivity : AppCompatActivity() {

    private lateinit var rootContainer: FrameLayout
    private lateinit var swipeRefreshLayout: SwipeRefreshLayout
    private lateinit var webView: WebView
    private lateinit var progressBar: ProgressBar
    private lateinit var errorLayout: LinearLayout
    private lateinit var errorMessageText: TextView
    private lateinit var retryButton: Button

    /** 打包时通过 GitHub Actions 注入的固定知阁站点地址 */
    private val siteUrl: String = BuildConfig.ZHIGE_SITE_URL.trim().trimEnd('/')

    /** 解析后的知阁站点 URI，用于判断同源站内导航与外链跳转 */
    private val siteUri: Uri? by lazy {
        if (siteUrl.isBlank()) null else Uri.parse(siteUrl)
    }

    /** 当前待回调的 WebView 文件选择结果处理器 */
    private var pendingFileCallback: ValueCallback<Array<Uri>>? = null

    /** 主页面是否发生加载错误，用于决定是否保留错误重试占位层 */
    private var hasMainFrameError: Boolean = false

    /** 最近一次点击返回键的时间戳（毫秒），用于双击退出防误触 */
    private var lastBackPressedAt: Long = 0L

    /** 系统文件选择器结果回调启动器，用于支持图片上传与 `.md` 文件导入 */
    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        handleFileChooserResult(result)
    }

    /**
     * 初始化主界面布局、系统安全区、WebView 配置、返回键处理并加载知阁站点。
     *
     * @param savedInstanceState 系统保存的实例状态（如存在）
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        bindViews()
        applyWindowInsets()
        syncSystemBarsAppearance()
        setupSwipeRefresh()
        setupWebView()
        setupBackNavigation()

        if (!isValidSiteUrl(siteUrl)) {
            Log.e(TAG, "构建未注入合法的知阁站点地址，无法启动加载")
            showErrorOverlay(getString(R.string.error_config_missing), allowRetry = false)
            return
        }

        if (savedInstanceState != null) {
            val restored = webView.restoreState(savedInstanceState)
            if (restored == null) {
                loadInitialSite()
            } else {
                Log.i(TAG, "已从实例状态恢复知阁页面浏览进度")
            }
        } else {
            loadInitialSite()
        }
    }

    /**
     * 在系统切换深浅主题或屏幕配置变更时同步状态栏与导航栏图标外观。
     *
     * @param newConfig 变更后的设备配置对象
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        syncSystemBarsAppearance()
    }

    /**
     * 在页面恢复前台时恢复 WebView 定时器与渲染调度。
     */
    override fun onResume() {
        super.onResume()
        webView.onResume()
    }

    /**
     * 在页面退入后台时暂停 WebView 并刷新 Cookie 持久化存储。
     */
    override fun onPause() {
        CookieManager.getInstance().flush()
        webView.onPause()
        super.onPause()
    }

    /**
     * 保存当前 WebView 浏览栈状态。
     *
     * @param outState 待写入的状态容器
     */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    /**
     * 销毁界面前释放文件回调与 WebView 实例，避免内存泄漏。
     */
    override fun onDestroy() {
        releasePendingFileCallback()
        val parent = webView.parent as? ViewGroup
        parent?.removeView(webView)
        webView.stopLoading()
        webView.webChromeClient = null
        webView.webViewClient = WebViewClient()
        webView.clearHistory()
        webView.removeAllViews()
        webView.destroy()
        super.onDestroy()
    }

    /**
     * 绑定布局中的所有原生视图控件并注册错误页重试按钮事件。
     */
    private fun bindViews() {
        rootContainer = findViewById(R.id.rootContainer)
        swipeRefreshLayout = findViewById(R.id.swipeRefreshLayout)
        webView = findViewById(R.id.webView)
        progressBar = findViewById(R.id.progressBar)
        errorLayout = findViewById(R.id.errorLayout)
        errorMessageText = findViewById(R.id.errorMessageText)
        retryButton = findViewById(R.id.retryButton)

        retryButton.setOnClickListener {
            Log.i(TAG, "用户点击重新加载知阁页面")
            hideErrorOverlay()
            if (webView.url.isNullOrBlank()) {
                loadInitialSite()
            } else {
                webView.reload()
            }
        }
    }

    /**
     * 为根容器应用状态栏、底部手势导航栏及软键盘的内边距，防止系统栏或输入法遮挡页面内容。
     */
    private fun applyWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(rootContainer) { view, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime(),
            )
            view.setPadding(insets.left, insets.top, insets.right, insets.bottom)
            windowInsets
        }
    }

    /**
     * 根据当前系统夜间模式动态同步状态栏与导航栏文字/图标的深浅色调。
     */
    private fun syncSystemBarsAppearance() {
        val isNightMode = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = !isNightMode
        controller.isAppearanceLightNavigationBars = !isNightMode
    }

    /**
     * 配置下拉刷新容器样式，并限制仅在 WebView 滚动至顶部时才允许触发下拉刷新。
     */
    private fun setupSwipeRefresh() {
        val brandColor = ContextCompat.getColor(this, R.color.zhige_brand)
        val surfaceColor = ContextCompat.getColor(this, R.color.zhige_surface)
        swipeRefreshLayout.setColorSchemeColors(brandColor)
        swipeRefreshLayout.setProgressBackgroundColorSchemeColor(surfaceColor)
        swipeRefreshLayout.setOnChildScrollUpCallback { _, _ ->
            webView.scrollY > 0
        }
        swipeRefreshLayout.setOnRefreshListener {
            Log.d(TAG, "触发下拉刷新当前页面")
            hideErrorOverlay()
            if (webView.url.isNullOrBlank()) {
                loadInitialSite()
            } else {
                webView.reload()
            }
        }
    }

    /**
     * 配置 WebView 运行参数、Cookie 持久化策略、页面导航拦截器以及文件上传选择器。
     */
    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            allowFileAccess = false
            allowContentAccess = true
            javaScriptCanOpenWindowsAutomatically = false
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        }

        webView.webViewClient = createWebViewClient()
        webView.webChromeClient = createWebChromeClient()
    }

    /**
     * 构建知阁专用 WebViewClient，负责站内/站外链接分流、加载态切换与主帧错误处理。
     *
     * @return 配置完成的 {@link WebViewClient} 实例
     */
    private fun createWebViewClient(): WebViewClient {
        return object : WebViewClient() {

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest,
            ): Boolean {
                val targetUri = request.url ?: return false
                if (isInternalSiteUri(targetUri)) {
                    return false
                }
                openExternalUri(targetUri)
                return true
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                hasMainFrameError = false
                progressBar.progress = 10
                progressBar.visibility = View.VISIBLE
            }

            override fun onPageFinished(view: WebView, url: String?) {
                super.onPageFinished(view, url)
                swipeRefreshLayout.isRefreshing = false
                progressBar.visibility = View.GONE
                if (!hasMainFrameError) {
                    hideErrorOverlay()
                }
                CookieManager.getInstance().flush()
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError,
            ) {
                super.onReceivedError(view, request, error)
                if (!request.isForMainFrame) {
                    return
                }
                hasMainFrameError = true
                swipeRefreshLayout.isRefreshing = false
                progressBar.visibility = View.GONE
                val detail = error.description?.toString()?.takeIf { it.isNotBlank() }
                Log.w(TAG, "主页面加载失败，错误码=${error.errorCode}，原因=${detail ?: "未知网络错误"}")
                val message = if (detail != null) {
                    "${getString(R.string.error_default_message)}\n（$detail）"
                } else {
                    getString(R.string.error_default_message)
                }
                showErrorOverlay(message, allowRetry = true)
            }
        }
    }

    /**
     * 构建知阁专用 WebChromeClient，负责顶部进度条更新与系统文件选择器拉起。
     *
     * @return 配置完成的 {@link WebChromeClient} 实例
     */
    private fun createWebChromeClient(): WebChromeClient {
        return object : WebChromeClient() {

            override fun onProgressChanged(view: WebView, newProgress: Int) {
                super.onProgressChanged(view, newProgress)
                if (newProgress >= 100) {
                    progressBar.progress = 100
                    progressBar.visibility = View.GONE
                } else {
                    if (progressBar.visibility != View.VISIBLE) {
                        progressBar.visibility = View.VISIBLE
                    }
                    progressBar.progress = newProgress.coerceAtLeast(10)
                }
            }

            override fun onShowFileChooser(
                webView: WebView,
                filePathCallback: ValueCallback<Array<Uri>>,
                fileChooserParams: FileChooserParams,
            ): Boolean {
                releasePendingFileCallback()
                pendingFileCallback = filePathCallback
                return launchSystemFileChooser(fileChooserParams)
            }
        }
    }

    /**
     * 注册现代返回键分发逻辑：支持网页历史后退，位于首页时 2 秒内连按两次退出应用。
     */
    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (webView.canGoBack()) {
                        hideErrorOverlay()
                        webView.goBack()
                        return
                    }
                    val now = System.currentTimeMillis()
                    if (now - lastBackPressedAt <= BACK_EXIT_INTERVAL_MS) {
                        finish()
                    } else {
                        lastBackPressedAt = now
                        Toast.makeText(
                            this@MainActivity,
                            R.string.toast_press_back_again,
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            },
        )
    }

    /**
     * 加载打包时注入的知阁站点首页。
     */
    private fun loadInitialSite() {
        Log.i(TAG, "开始加载知阁站点首页")
        hideErrorOverlay()
        webView.loadUrl(siteUrl)
    }

    /**
     * 校验配置的站点地址是否为合法的 HTTP/HTTPS 地址。
     *
     * @param url 待校验的站点地址字符串
     * @return 当地址以 http:// 或 https:// 开头且包含有效主机名时返回 true
     */
    private fun isValidSiteUrl(url: String): Boolean {
        if (url.isBlank()) return false
        val parsed = Uri.parse(url)
        val scheme = parsed.scheme?.lowercase()
        return (scheme == "http" || scheme == "https") && !parsed.host.isNullOrBlank()
    }

    /**
     * 判断目标 URI 是否属于当前知阁站点同源地址。
     *
     * @param targetUri 待判断的目标链接 URI
     * @return 属于同源站内链接时返回 true，站外链接或特殊协议返回 false
     */
    private fun isInternalSiteUri(targetUri: Uri): Boolean {
        val base = siteUri ?: return false
        val targetScheme = targetUri.scheme?.lowercase() ?: return false
        if (targetScheme != "http" && targetScheme != "https") {
            return false
        }
        val baseHost = base.host ?: return false
        val targetHost = targetUri.host ?: return false
        if (!baseHost.equals(targetHost, ignoreCase = true)) {
            return false
        }
        return normalizePort(base) == normalizePort(targetUri)
    }

    /**
     * 规范化 HTTP/HTTPS URI 端口号，未显式声明端口时按协议默认端口补全。
     *
     * @param uri 待解析的 URI
     * @return 规范化后的端口号
     */
    private fun normalizePort(uri: Uri): Int {
        if (uri.port != -1) return uri.port
        return if (uri.scheme.equals("https", ignoreCase = true)) 443 else 80
    }

    /**
     * 使用系统默认浏览器或对应应用打开站外链接与外部协议（如 mailto、tel）。
     *
     * @param uri 目标外部链接
     */
    private fun openExternalUri(uri: Uri) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
            Log.i(TAG, "已使用外部应用打开站外链接")
        } catch (ex: ActivityNotFoundException) {
            Log.w(TAG, "未找到可处理站外链接的系统应用", ex)
            Toast.makeText(this, R.string.toast_open_external_failed, Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * 根据前端 `<input type="file">` 参数拉起系统文件选择器，兼容图片与 `.md` 文档选择。
     *
     * @param params WebView 传入的文件选择参数
     * @return 成功拉起系统选择器时返回 true，失败时释放回调并返回 false
     */
    private fun launchSystemFileChooser(params: WebChromeClient.FileChooserParams): Boolean {
        val acceptTypes = params.acceptTypes
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()

        val allStandardMimeTypes = acceptTypes.isNotEmpty() && acceptTypes.all { it.contains("/") }
        val primaryMime = when {
            allStandardMimeTypes && acceptTypes.size == 1 -> acceptTypes.first()
            else -> "*/*"
        }

        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = primaryMime
            if (allStandardMimeTypes && acceptTypes.size > 1) {
                putExtra(Intent.EXTRA_MIME_TYPES, acceptTypes.toTypedArray())
            }
            if (params.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
        }

        return try {
            fileChooserLauncher.launch(Intent.createChooser(intent, null))
            true
        } catch (ex: ActivityNotFoundException) {
            Log.w(TAG, "拉起系统文件选择器失败", ex)
            releasePendingFileCallback()
            Toast.makeText(this, R.string.toast_file_chooser_failed, Toast.LENGTH_SHORT).show()
            false
        }
    }

    /**
     * 处理系统文件选择器返回的结果并回传给 WebView。
     *
     * @param result ActivityResultLauncher 返回的结果对象
     */
    private fun handleFileChooserResult(result: ActivityResult) {
        val callback = pendingFileCallback ?: return
        pendingFileCallback = null

        if (result.resultCode != RESULT_OK || result.data == null) {
            callback.onReceiveValue(null)
            return
        }

        val data = result.data
        val uris = mutableListOf<Uri>()
        val clipData = data?.clipData
        if (clipData != null && clipData.itemCount > 0) {
            for (index in 0 until clipData.itemCount) {
                clipData.getItemAt(index)?.uri?.let { uris.add(it) }
            }
        } else {
            data?.data?.let { uris.add(it) }
        }

        if (uris.isEmpty()) {
            val parsed = WebChromeClient.FileChooserParams.parseResult(result.resultCode, data)
            callback.onReceiveValue(parsed)
        } else {
            callback.onReceiveValue(uris.toTypedArray())
        }
    }

    /**
     * 安全释放尚未完成回调的 WebView 文件选择器句柄，防止再次触发文件上传时卡死。
     */
    private fun releasePendingFileCallback() {
        pendingFileCallback?.onReceiveValue(null)
        pendingFileCallback = null
    }

    /**
     * 展示断网或配置异常时的原生占位错误层。
     *
     * @param message    展示给用户的中文错误说明
     * @param allowRetry 是否显示「重新加载」按钮
     */
    private fun showErrorOverlay(message: String, allowRetry: Boolean) {
        errorMessageText.text = message
        retryButton.visibility = if (allowRetry) View.VISIBLE else View.GONE
        errorLayout.visibility = View.VISIBLE
    }

    /**
     * 隐藏原生错误占位层。
     */
    private fun hideErrorOverlay() {
        if (errorLayout.visibility != View.GONE) {
            errorLayout.visibility = View.GONE
        }
    }

    companion object {
        private const val TAG = "ZhigeMainActivity"
        private const val BACK_EXIT_INTERVAL_MS = 2000L
    }
}
