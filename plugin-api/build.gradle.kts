plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.sdmu.guanlitong.plugin"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    // 与宿主共享同一份 Compose 运行时；插件工程 compileOnly，不打包。
    compileOnly(platform("androidx.compose:compose-bom:2026.11.01"))
    compileOnly("androidx.compose.runtime:runtime")
}
