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
-keepclassmembers class com.zhige.app.markdown.ui.OfflineFormulaMermaidBridge {
    @android.webkit.JavascriptInterface <methods>;
}

# 保留 Room 生成类与实体
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
