package com.zhige.app

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.zhige.app.core.security.StoredSession
import com.zhige.app.core.security.TokenRefreshCoordinator
import com.zhige.app.data.local.UserPreferences
import com.zhige.app.data.local.UserPreferencesStore
import com.zhige.app.data.repository.AuthRepository
import com.zhige.app.feature.ai.AiScreen
import com.zhige.app.feature.ai.AiViewModel
import com.zhige.app.feature.auth.InitialCredentialsScreen
import com.zhige.app.feature.auth.LoginScreen
import com.zhige.app.feature.home.HomeScreen
import com.zhige.app.feature.me.MeScreen
import com.zhige.app.feature.reader.ReaderScreen
import com.zhige.app.feature.search.SearchScreen
import com.zhige.app.feature.tree.TreeScreen
import com.zhige.app.ui.components.ZhiGeLoadingState
import com.zhige.app.ui.theme.ZhiGeTheme
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

/**
 * 底部 4 Tab 顶层导航目的地枚举。
 *
 * @property route 导航路由路径
 * @property label 底部栏中文名称
 * @property icon  矢量图标
 */
private enum class BottomTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
) {
    HOME("home", "首页", Icons.Rounded.Home),
    TREE("tree", "目录", Icons.Rounded.AccountTree),
    AI("ai", "AI", Icons.Rounded.AutoAwesome),
    ME("me", "我的", Icons.Rounded.Person),
}

private const val ROUTE_SEARCH = "search"
private const val ROUTE_READER_PATTERN = "reader?slug={slug}&heading={heading}"

/**
 * 构造安全的文章阅读页导航路由（使用查询参数传递并编码 Slug 与标题锚点，避免空值或特殊字符触发路由匹配异常）。
 *
 * @param slug      文档短路径
 * @param headingId 可选初始定位标题锚点
 * @return Compose Navigation 路由字符串
 */
private fun buildReaderRoute(slug: String, headingId: String? = null): String {
    val encodedSlug = Uri.encode(slug.trim())
    val encodedHeading = Uri.encode(headingId.orEmpty().trim())
    return "reader?slug=$encodedSlug&heading=$encodedHeading"
}

/**
 * 知阁根界面组件：统一调度未登录守卫、首次登录强制改密页、4 Tab 门户外壳、沉浸式阅读页与全局提示条。
 *
 * @param preferences 当前用户主题与字号偏好
 */
@Composable
fun ZhiGeAppRoot(
    preferences: UserPreferences,
) {
    val authRepository: AuthRepository = koinInject()
    val preferencesStore: UserPreferencesStore = koinInject()
    val refreshCoordinator: TokenRefreshCoordinator = koinInject()

    var authLoaded by remember { mutableStateOf(false) }
    var currentSession by remember { mutableStateOf<StoredSession?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        authRepository.sessionFlow.collect { session ->
            currentSession = session
            authLoaded = true
        }
    }

    LaunchedEffect(Unit) {
        refreshCoordinator.sessionExpiredEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    if (!authLoaded) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ZhiGeTheme.colors.bgPage),
        ) {
            ZhiGeLoadingState(label = "正在初始化知阁…")
        }
        return
    }

    val session = currentSession
    when {
        session == null -> {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                containerColor = ZhiGeTheme.colors.bgPage,
            ) { inner ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(inner)
                        .consumeWindowInsets(inner),
                ) {
                    LoginScreen()
                }
            }
        }
        session.user?.mustChangeCredentials == true -> {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                containerColor = ZhiGeTheme.colors.bgPage,
            ) { inner ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(inner)
                        .consumeWindowInsets(inner),
                ) {
                    InitialCredentialsScreen()
                }
            }
        }
        else -> {
            AuthenticatedPortalShell(
                preferences = preferences,
                snackbarHostState = snackbarHostState,
                onChangeFontScale = { scale ->
                    scope.launch { preferencesStore.setReaderFontScale(scale) }
                },
                onShowMessage = { msg ->
                    scope.launch { snackbarHostState.showSnackbar(msg) }
                },
            )
        }
    }
}

/**
 * 已登录门户主壳：承载 4 Tab 底部导航栏、沉浸式全屏阅读页（隐藏底栏）与全文搜索页。
 */
@Composable
private fun AuthenticatedPortalShell(
    preferences: UserPreferences,
    snackbarHostState: SnackbarHostState,
    onChangeFontScale: (com.zhige.app.ui.theme.ReaderFontScale) -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val navController = rememberNavController()
    val colors = ZhiGeTheme.colors
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = currentRoute in BottomTab.entries.map { it.route }

    // 在门户顶层共享 AI ViewModel，使沉浸式阅读页点击「问本文」后可平滑带着文档上下文切至 AI Tab
    val sharedAiViewModel: AiViewModel = koinViewModel()

    fun navigateToNote(slug: String, headingId: String? = null) {
        val cleanSlug = slug.trim()
        if (cleanSlug.isEmpty()) {
            onShowMessage("该文章链接无效，无法打开")
            return
        }
        runCatching {
            navController.navigate(buildReaderRoute(cleanSlug, headingId))
        }.onFailure { err ->
            com.zhige.app.core.log.ZhiGeLog.e("知阁导航", "跳转阅读页失败：${err.message}", err)
            onShowMessage("打开文章失败，请重试")
        }
    }

    fun navigateToTab(tab: BottomTab) {
        navController.navigate(tab.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    // 外层 Scaffold 仅负责底栏占位（关闭默认系统栏 Insets），避免与阅读页 TopAppBar / 抽屉产生双重状态栏空白
    Scaffold(
        containerColor = colors.bgPage,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    containerColor = colors.bgElevated,
                    tonalElevation = 0.dp,
                ) {
                    BottomTab.entries.forEach { tab ->
                        val selected = currentRoute == tab.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateToTab(tab) },
                            icon = {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.label,
                                )
                            },
                            label = {
                                Text(
                                    text = tab.label,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = colors.accent,
                                selectedTextColor = colors.accent,
                                unselectedIconColor = colors.textMuted,
                                unselectedTextColor = colors.textMuted,
                                indicatorColor = colors.accentSoft,
                            ),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = BottomTab.HOME.route,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            composable(BottomTab.HOME.route) {
                HomeScreen(
                    onOpenSearch = { navController.navigate(ROUTE_SEARCH) },
                    onOpenNote = { slug, heading -> navigateToNote(slug, heading) },
                )
            }

            composable(BottomTab.TREE.route) {
                TreeScreen(
                    onOpenNote = { slug -> navigateToNote(slug, null) },
                )
            }

            composable(BottomTab.AI.route) {
                AiScreen(
                    viewModel = sharedAiViewModel,
                    fontScale = preferences.readerFontScale,
                    onOpenNote = { slug, heading -> navigateToNote(slug, heading) },
                )
            }

            composable(BottomTab.ME.route) {
                MeScreen(onShowMessage = onShowMessage)
            }

            composable(ROUTE_SEARCH) {
                SearchScreen(
                    onBack = { navController.popBackStack() },
                    onOpenNote = { slug -> navigateToNote(slug, null) },
                )
            }

            composable(
                route = ROUTE_READER_PATTERN,
                arguments = listOf(
                    navArgument("slug") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("heading") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                ),
            ) { entry ->
                val rawSlug = entry.arguments?.getString("slug").orEmpty()
                val rawHeading = entry.arguments?.getString("heading").orEmpty()
                val decodedSlug = runCatching { Uri.decode(rawSlug) }.getOrDefault(rawSlug)
                val decodedHeading = runCatching { Uri.decode(rawHeading) }
                    .getOrDefault(rawHeading)
                    .takeIf { it.isNotBlank() }

                ReaderScreen(
                    slug = decodedSlug,
                    initialHeadingId = decodedHeading,
                    fontScale = preferences.readerFontScale,
                    onChangeFontScale = onChangeFontScale,
                    onBack = { navController.popBackStack() },
                    onOpenNote = { targetSlug, targetHeading ->
                        navigateToNote(targetSlug, targetHeading)
                    },
                    onAskAiForDoc = { docId, docSlug, docTitle ->
                        sharedAiViewModel.bindDocumentScope(docId, docSlug, docTitle)
                        navigateToTab(BottomTab.AI)
                    },
                )
            }
        }
    }
}
