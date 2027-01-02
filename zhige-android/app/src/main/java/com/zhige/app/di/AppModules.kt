package com.zhige.app.di

import android.content.Context
import androidx.room.Room
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.zhige.app.BuildConfig
import com.zhige.app.core.network.AiSseClient
import com.zhige.app.core.network.AntiCrawlSigner
import com.zhige.app.core.network.NetworkFactory
import com.zhige.app.core.network.RefreshRequest
import com.zhige.app.core.network.ZhiGeApiService
import com.zhige.app.core.network.requireData
import com.zhige.app.core.security.SecureTokenStore
import com.zhige.app.core.security.TokenRefreshCoordinator
import com.zhige.app.core.security.TokenStorage
import com.zhige.app.data.local.UserPreferencesStore
import com.zhige.app.data.local.ZhiGeDatabase
import com.zhige.app.data.repository.AiRepository
import com.zhige.app.data.repository.AuthRepository
import com.zhige.app.data.repository.PortalRepository
import com.zhige.app.feature.ai.AiViewModel
import com.zhige.app.feature.auth.InitialCredentialsViewModel
import com.zhige.app.feature.auth.LoginViewModel
import com.zhige.app.feature.home.HomeViewModel
import com.zhige.app.feature.me.MeViewModel
import com.zhige.app.feature.reader.ReaderViewModel
import com.zhige.app.feature.search.SearchViewModel
import com.zhige.app.feature.tree.TreeViewModel
import okio.Path.Companion.toOkioPath
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.core.qualifier.named
import org.koin.dsl.module

/**
 * 知阁全站 Koin 依赖注入模块，集中装配安全存储、网络签名客户端、Room 离线数据库、业务仓库与 ViewModel。
 */
val zhigeAppModule = module {
    // 1. 序列化与签名基础组件
    single { NetworkFactory.appJson }
    single {
        val ctx = androidContext()
        val dm = ctx.resources.displayMetrics
        AntiCrawlSigner(
            secret = BuildConfig.ZHIGE_SIGN_SECRET.ifBlank { AntiCrawlSigner.DEFAULT_SIGN_SECRET },
            fingerprint = AntiCrawlSigner.buildDefaultFingerprint(dm.widthPixels, dm.heightPixels),
        )
    }
    single(named("userAgent")) { NetworkFactory.currentUserAgent() }

    // 2. 加密令牌存储与偏好设置
    single<TokenStorage> { SecureTokenStore(androidContext(), get()) }
    single { UserPreferencesStore(androidContext(), get()) }

    // 3. 刷新专用 API 与 401 单飞刷新协调器
    single(named("refreshApi")) {
        val refreshClient = NetworkFactory.createRefreshOkHttpClient(
            signer = get(),
            userAgent = get(named("userAgent")),
        )
        NetworkFactory.createApiService(BuildConfig.ZHIGE_SITE_URL, refreshClient)
    }
    single {
        val refreshApi: ZhiGeApiService = get(named("refreshApi"))
        TokenRefreshCoordinator(
            tokenStorage = get(),
            refreshAction = { refreshToken ->
                refreshApi.refresh(RefreshRequest(refreshToken = refreshToken)).requireData()
            },
        )
    }

    // 4. 主业务 API、SSE 流式客户端与 Coil 3 图片加载器
    single {
        val apiClient = NetworkFactory.createApiOkHttpClient(
            signer = get(),
            userAgent = get(named("userAgent")),
            tokenStorage = get(),
            refreshCoordinator = get(),
            enableHttpLogging = BuildConfig.DEBUG,
        )
        NetworkFactory.createApiService(BuildConfig.ZHIGE_SITE_URL, apiClient)
    }
    single {
        val sseClient = NetworkFactory.createSseOkHttpClient(
            signer = get(),
            userAgent = get(named("userAgent")),
        )
        AiSseClient(
            baseUrl = BuildConfig.ZHIGE_SITE_URL,
            sseClient = sseClient,
            tokenStorage = get(),
            refreshCoordinator = get(),
            json = get(),
        )
    }
    single {
        buildZhiGeImageLoader(
            context = androidContext(),
            userAgent = get(named("userAgent")),
        )
    }

    // 5. Room 离线数据库与各 DAO
    single {
        Room.databaseBuilder(
            androidContext(),
            ZhiGeDatabase::class.java,
            ZhiGeDatabase.DB_NAME,
        )
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
    }
    single { get<ZhiGeDatabase>().snapshotCacheDao() }
    single { get<ZhiGeDatabase>().noteCacheDao() }
    single { get<ZhiGeDatabase>().localReadProgressDao() }
    single { get<ZhiGeDatabase>().aiCacheDao() }

    // 6. 业务仓库层
    single { AuthRepository(apiService = get(), tokenStorage = get()) }
    single {
        PortalRepository(
            apiService = get(),
            snapshotCacheDao = get(),
            noteCacheDao = get(),
            localProgressDao = get(),
            aiCacheDao = get(),
            appContext = androidContext(),
            json = get(),
        )
    }
    single {
        AiRepository(
            apiService = get(),
            sseClient = get(),
            aiCacheDao = get(),
            snapshotCacheDao = get(),
            json = get(),
        )
    }

    // 7. 七大功能界面 ViewModel
    viewModel { LoginViewModel(authRepository = get()) }
    viewModel { InitialCredentialsViewModel(authRepository = get()) }
    viewModel { HomeViewModel(portalRepository = get()) }
    viewModel { TreeViewModel(portalRepository = get()) }
    viewModel { ReaderViewModel(portalRepository = get()) }
    viewModel { SearchViewModel(portalRepository = get(), preferencesStore = get()) }
    viewModel { AiViewModel(aiRepository = get()) }
    viewModel {
        MeViewModel(
            authRepository = get(),
            portalRepository = get(),
            preferencesStore = get(),
        )
    }
}

/**
 * 构建全局 Coil 3 图片加载器：强制注入合规自定义 `User-Agent` 并启用磁盘离线图片缓存。
 *
 * @param context   应用级上下文
 * @param userAgent 合规 User-Agent 字符串
 * @return 配置完成的 [ImageLoader]
 */
private fun buildZhiGeImageLoader(context: Context, userAgent: String): ImageLoader {
    val imageOkHttp = NetworkFactory.createImageOkHttpClient(userAgent)
    return ImageLoader.Builder(context)
        .components {
            add(OkHttpNetworkFetcherFactory(callFactory = { imageOkHttp }))
        }
        .memoryCache {
            MemoryCache.Builder()
                .maxSizePercent(context, 0.25)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(context.cacheDir.resolve("image_cache").toOkioPath())
                .maxSizeBytes(120L * 1024L * 1024L)
                .build()
        }
        .build()
}
