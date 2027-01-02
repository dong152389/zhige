package com.zhige.app

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.zhige.app.core.log.CrashLogStore
import com.zhige.app.core.log.ZhiGeLog
import com.zhige.app.di.zhigeAppModule
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

/**
 * 知阁原生 Android 客户端应用入口类：初始化崩溃日志记录、Koin 依赖注入容器与全局 Coil 3 图片加载工厂。
 */
class ZhiGeApplication : Application(), SingletonImageLoader.Factory {

    override fun onCreate() {
        super.onCreate()
        CrashLogStore.install(this)
        startKoin {
            androidContext(this@ZhiGeApplication)
            modules(zhigeAppModule)
        }
        ZhiGeLog.i(TAG, "知阁原生客户端初始化完成，目标站点：${BuildConfig.ZHIGE_SITE_URL}")
    }

    /**
     * 向 Coil 3 提供已配置合规 `User-Agent` 与磁盘缓存的全局 [ImageLoader]。
     *
     * @param context Coil 平台上下文
     * @return 知阁定制 [ImageLoader]
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader = get()

    companion object {
        private const val TAG = "知阁应用入口"
    }
}
