import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// 发布签名：密钥放在项目的 keystore/ 目录，密码写在 keystore.properties；
// 两者都在 .gitignore 里，不会随源码公开。没有这个文件时回退到调试签名。
val releaseKeystore = Properties().apply {
    rootProject.file("keystore.properties")
        .takeIf { it.exists() }
        ?.inputStream()
        ?.use { load(it) }
}

val hasReleaseKeystore = releaseKeystore.getProperty("storeFile")
    ?.let { rootProject.file(it).exists() } == true

// 匿名课程评价服务地址：只从 local.properties 读，不把部署地址写进仓库。
// 未配置（空串）时客户端显示「评价服务未配置」，不会崩。
val localProperties = Properties().apply {
    rootProject.file("local.properties")
        .takeIf { it.exists() }
        ?.inputStream()
        ?.use { load(it) }
}
val ratingApiBase = localProperties.getProperty("rating.api.base", "").trim()
val ratingApiBaseLiteral = ratingApiBase
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")

android {
    namespace = "com.sdmu.guanlitong"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "com.sdmu.guanlitong"
        minSdk = 26
        targetSdk = 36
        versionCode = 33
        versionName = "1.7.1"
        buildConfigField("String", "RATING_API_BASE", "\"$ratingApiBaseLiteral\"")
        // 只保留中英两种语言资源，避免依赖库带进来的其他语言打包进 APK。
        resourceConfigurations += listOf("zh", "en")
    }

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = rootProject.file(releaseKeystore.getProperty("storeFile"))
                storePassword = releaseKeystore.getProperty("storePassword")
                keyAlias = releaseKeystore.getProperty("keyAlias")
                keyPassword = releaseKeystore.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        // 调试与发布共用同一张证书，方便覆盖安装与应用内更新；没有本地密钥时退回默认调试签名。
        debug {
            signingConfig = if (hasReleaseKeystore) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
        release {
            // 发布包只带 arm64-v8a 原生库：x86/x86_64 的 onnxruntime 加起来约 43MB，
            // armeabi-v7a 的又占 5.7MB，minSdk 26 的 32 位设备几乎绝迹。
            // 模拟器有 ARM 转译可以照常跑；debug 包不限制，MuMu 这类 x86 模拟器可直装。
            ndk { abiFilters += "arm64-v8a" }
            // R8 收缩 + 混淆：插件 dex 由 DexClassLoader 在运行时加载，R8 看不到其中的
            // 符号引用，契约包与宿主共享运行时必须在 proguard-rules.pro 里保持原名。
            isMinifyEnabled = true
            isShrinkResources = true
            // 有本地密钥就用它；没有时（比如别人 clone 后直接构建）退回调试签名，
            // 两种方式证书相同，应用内更新都能覆盖安装。
            signingConfig = if (hasReleaseKeystore) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        // ONNX Runtime 的 .so 很大，压缩进 APK 后再安装解压，避免 release 包再涨 30MB。
        jniLibs {
            useLegacyPackaging = true
        }
    }

    testOptions {
        // JVM 单测里没有真正的 android.util.Log，默认会抛 "not mocked"。
        // 让这些桩方法返回默认值，重试/诊断日志就不会把异常覆盖成 RuntimeException。
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    // 插件契约常驻；示例插件保留在仓库供开发，但不再打进任何构建。
    implementation(project(":plugin-api"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)

    // 收件箱/提醒的 30 分钟周期任务（Doze 下由系统延后执行）。
    implementation(libs.androidx.work.runtime.ktx)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.animation)
    // 全 App 单一 NavHost / 官方返回栈与默认页面转场。
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.reorderable)

    // 学习通作业页解析（doWork HTML）与题目配图加载。
    implementation(libs.jsoup)
    implementation(libs.coil.compose)

    // 插件图标：运行时把 .gyt 里的 .svg 渲染成位图，和 png/ico 共用同一条加载链。
    implementation(libs.androidsvg)
    // Glance 的各个模块必须严格同版本，避免被 BOM / 传递依赖抬高。
    implementation(libs.glance.appwidget) {
        version { strictly(libs.versions.glance.get()) }
    }
    implementation(libs.glance) {
        version { strictly(libs.versions.glance.get()) }
    }
    implementation(libs.glance.material3) {
        version { strictly(libs.versions.glance.get()) }
    }

    // 教务系统验证码识别：本地自编译的 ONNX Runtime 最小构建（只含 CRNN 需要的算子，
    // arm64 单架构，1.3MB），模型也换成了 ORT 格式；官方包四个 ABI 加起来 20MB+。
    // 重新构建方法见 docs/ort-minimal-build.md。
    implementation(files("libs/onnxruntime-android-minimal.aar"))

    // 一卡通付款码的二维码生成，完全离线。
    implementation(libs.zxing.core)

    // 快递助手：五平台官方协议直连（淘宝 MTOP、拼多多、京东、顺丰、如意邻里）。
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    // 顺丰极验滑块页需要 https://appassets.androidplatform.net 资产映射。
    implementation(libs.androidx.webkit)

    // 口袋校园「扫一扫」的内嵌取景器，完全离线。
    implementation(libs.zxing.android.embedded)

    // PU 数据层单元测试：JVM 上没有可用的 org.json / JUnit，显式引入。
    testImplementation(libs.junit)
    testImplementation(libs.json)
}