# ---- 动态插件兼容 ----
# 插件以独立 dex 由 DexClassLoader 在运行时加载，R8 看不到其中的符号引用。
# 插件契约包（PluginModule / PluginManifest / …）以及插件编译时依赖的 Compose、
# Kotlin、协程运行时必须保持原名，否则旧插件包会在加载时抛 NoSuchMethodError /
# NoClassDefFoundError。新增共享运行时依赖时，这里要同步补 keep。
-keep class com.sdmu.guanlitong.plugin.** { *; }
# 插件图标的 icon 键按类名反射取 Material 图标（PluginIcons），所以整套
# material-icons-core / material-icons-extended 的类与 getter 都必须保留原名。
-keep class androidx.compose.material.icons.** { *; }
-keep class androidx.compose.** { *; }
-keep class androidx.activity.** { *; }
-keep class kotlin.** { *; }
-keep class kotlinx.coroutines.** { *; }
-dontwarn kotlin.**

# 保留注解与内部类信息，反射/序列化用得到。
-keepattributes Annotation,Signature,InnerClasses,EnclosingMethod

# ONNX Runtime：Java 类与方法名由 native 侧按名称绑定，混淆后模型调不起来。
-keep class ai.onnxruntime.** { *; }

# 保留 WebView JS 接口（如有）
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# PU: JNI 静态注册的 X-Sign 桥，禁止混淆/移除（改名即 UnsatisfiedLinkError）
-keep class com.pu.encrypt.StringEncryptor { *; }
