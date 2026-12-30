# 知阁 Android 客户端 R8 / ProGuard 混淆保护规则
-keepattributes *Annotation*
-keepattributes SourceFile,LineNumberTable

# 保留主 Activity 与 WebView 回调相关类，防止过度裁剪
-keep class com.zhige.app.MainActivity { *; }
