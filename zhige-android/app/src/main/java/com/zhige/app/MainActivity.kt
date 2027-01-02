package com.zhige.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.zhige.app.data.local.UserPreferences
import com.zhige.app.data.local.UserPreferencesStore
import com.zhige.app.ui.theme.ThemeMode
import com.zhige.app.ui.theme.ZhiGeAppTheme
import org.koin.android.ext.android.inject

/**
 * 知阁原生 Android 单 Activity 入口，承载 AndroidX SplashScreen、Edge-to-Edge 亮暗系统栏联动与 Compose 根视图树。
 */
class MainActivity : ComponentActivity() {

    private val preferencesStore: UserPreferencesStore by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        // 在 setContent 前先启用 Edge-to-Edge，避免首帧出现系统栏跳动或顶部留白
        enableEdgeToEdge()

        setContent {
            val preferences by preferencesStore.preferencesFlow.collectAsState(initial = UserPreferences())
            val systemDark = isSystemInDarkTheme()
            val isDark = when (preferences.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            // 根据当前知阁主题同步状态栏与导航栏亮暗前景图标
            LaunchedEffect(isDark) {
                enableEdgeToEdge(
                    statusBarStyle = if (isDark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (isDark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                )
            }

            ZhiGeAppTheme(themeMode = preferences.themeMode) {
                ZhiGeAppRoot(preferences = preferences)
            }
        }
    }
}
