// 独立插件工程：用 buildscript classpath 引入 AGP，避免依赖插件 marker 的网络解析。
buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        classpath("com.android.tools.build:gradle:9.5.2")
    }
}

plugins {
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10"
}

apply(plugin = "com.android.library")

extensions.configure<com.android.build.api.dsl.LibraryExtension> {
    namespace = "com.sdmu.plugintest"
    compileSdk = 37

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
    // 运行时由宿主提供；.gyt 只打本模块自己的 classes.dex。
    "compileOnly"(files("../libs/plugin-api.jar"))
    "compileOnly"(platform("androidx.compose:compose-bom:2026.11.01"))
    "compileOnly"("androidx.compose.runtime:runtime")
    "compileOnly"("androidx.compose.ui:ui")
    "compileOnly"("androidx.compose.material3:material3")
    "compileOnly"("androidx.compose.material:material-icons-extended:1.7.8")
}
