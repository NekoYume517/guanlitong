plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.sdmu.zkz"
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
    implementation(project(":plugin-api"))
    // 运行时由宿主提供，插件不打包 Compose / Activity。
    compileOnly(platform("androidx.compose:compose-bom:2026.11.01"))
    compileOnly("androidx.compose.runtime:runtime")
    compileOnly("androidx.compose.ui:ui")
    compileOnly("androidx.compose.material3:material3")
    compileOnly("androidx.compose.material:material-icons-extended:1.7.8")
    compileOnly("androidx.activity:activity-compose:1.12.3")

    testImplementation("junit:junit:4.13.2")
    // Compose 编译器插件要求单测 classpath 上也能看到 runtime。
    testImplementation(platform("androidx.compose:compose-bom:2026.11.01"))
    testImplementation("androidx.compose.runtime:runtime")
}
