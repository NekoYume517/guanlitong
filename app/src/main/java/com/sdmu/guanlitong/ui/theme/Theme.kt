package com.sdmu.guanlitong.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * 全局 M3E 主题：
 * - 亮色使用 M3E 自带的 expressive 色板；暗色沿用基线暗色板；
 *   Android 12+ 且开启动态取色时改用系统壁纸取色；
 * - 动效使用 expressive 弹簧，单一来源见 [AppMotionScheme]，主题与 Motion.kt 共用；
 * - 形状用 M3E 的 8 档尺度，卡片、弹窗、胶囊各归各档。
 */
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    largeIncreased = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
    extraLargeIncreased = RoundedCornerShape(32.dp),
    extraExtraLarge = RoundedCornerShape(40.dp),
)

/** 全应用唯一的 expressive 动效来源；主题与 Motion.kt 的转场函数共用同一份弹簧参数。 */
internal val AppMotionScheme: MotionScheme = MotionScheme.expressive()

@Composable
fun GuanLiTongTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        // Android 12+ 且开启动态取色：使用系统壁纸取色（Material You）。
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> darkColorScheme()
        else -> expressiveLightColorScheme()
    }
    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = AppMotionScheme,
        shapes = AppShapes,
        content = content,
    )
}
