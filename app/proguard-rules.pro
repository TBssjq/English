# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
-renamesourcefileattribute SourceFile

# ========== Gson ==========
# 保留被 @SerializedName 标注的字段（Gson 反序列化需要）
-keepclassmembers,allowobfuscation class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
# 保留 Gson 数据类（用于 JSON 反序列化的 model）
-keep class com.ssjq.english.data.AppVersion { *; }
-keep class com.ssjq.english.data.NoticeData { *; }
# 保留 TypeAdapter 及相关接口的实现
-keep class * extends com.google.gson.TypeAdapter
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer
# 保留 TypeToken（泛型类型擦除处理）
-keep,allowobfuscation,allowshrinking class com.google.gson.reflect.TypeToken
-keep,allowobfuscation,allowshrinking class * extends com.google.gson.reflect.TypeToken

# ========== OkHttp ==========
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-keepnames class okhttp3.internal.publicsuffix.PublicSuffixDatabase
# 保留 OkHttp 平台检测相关类（HTTPS/TLS 需要）
-keep class okhttp3.internal.platform.** { *; }
-keep class okhttp3.internal.tls.** { *; }

# ========== Kotlin Coroutines ==========
# 协程已自带 consumer rules，通常无需手动添加
# 如遇反射相关问题可取消注释
#-keepclassmembers class kotlinx.coroutines.** { volatile <fields>; }

# ========== JNI 桥接（libqwenengine.so）==========
# JNI_OnLoad 中用 FindClass("com/ssjq/english/ai/NativeLlamaBridge") 找类并 RegisterNatives，
# 类名一旦被 R8 重命名，FindClass 返回 null，JNI_OnLoad 直接返回 JNI_ERR，
# System.loadLibrary 随即抛 UnsatisfiedLinkError，release 包就报
# 「本地推理库未能加载: JNI_ERR returned from JNI_OnLoad」。
-keep class com.ssjq.english.ai.NativeLlamaBridge { *; }
# 原生侧用 GetMethodID(..., "onBytes", "([B)V") 回调增量文本，方法名与签名必须原样保留
-keep class com.ssjq.english.ai.NativeTokenSink { *; }
# 兜底：带 native 方法的类不做改名，避免以后新增 JNI 入口再踩同样的坑
-keepclasseswithmembernames class * {
    native <methods>;
}
