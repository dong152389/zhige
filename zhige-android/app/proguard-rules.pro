# 知阁 Android 客户端 R8 混淆规则

# 保留 Kotlinx Serialization 序列化器与数据模型
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.zhige.app.**$$serializer { *; }
-keepclassmembers class com.zhige.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.zhige.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# 保留 Retrofit 接口与签名泛型信息
-keepattributes Signature, Exceptions
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation

# 保留 WebView JS 桥接接口（供离线 Mermaid/KaTeX 高度回传与交互）
-keep class com.zhige.app.markdown.ui.OfflineFormulaMermaidBridge { *; }
-keepclassmembers class com.zhige.app.markdown.ui.OfflineFormulaMermaidBridge {
    @android.webkit.JavascriptInterface <methods>;
}

# 保留 Coil 3 ServiceLoader 与图片解码/网络组件，防止 R8 裁剪导致图文页面闪退
-keep class coil3.util.DecoderServiceLoaderTarget { *; }
-keep class coil3.util.FetcherServiceLoaderTarget { *; }
-keep class coil3.util.ServiceLoaderComponentRegistry { *; }
-keep class * implements coil3.util.DecoderServiceLoaderTarget { *; }
-keep class * implements coil3.util.FetcherServiceLoaderTarget { *; }

# 保留 OkHttp 与 Retrofit 核心反射类型
-keep class okhttp3.** { *; }
-keep interface okhttp3.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**

# 保留 Room 生成类与实体
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
