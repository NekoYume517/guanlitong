package com.sdmu.guanlitong.ui.features

import android.content.Context
import android.graphics.Bitmap
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.sdmu.guanlitong.MainActivity
import com.sdmu.guanlitong.R
import com.sdmu.guanlitong.data.ServiceFeature
import com.sdmu.guanlitong.ui.FeatureDeepLink

/**
 * 把功能入口固定到桌面。
 *
 * 快捷方式只带功能 id 启动 [MainActivity]；[FeatureDeepLink] 会把它交给 AppRoot，
 * 再按功能目录里的跳转规则直接进入对应页面。
 */
object FeatureShortcut {

    /** 固定快捷方式由系统桌面弹确认框，没有运行时权限可申请；桌面不支持时返回 false。 */
    fun isSupported(context: Context): Boolean =
        ShortcutManagerCompat.isRequestPinShortcutSupported(context)

    fun request(context: Context, feature: ServiceFeature, icon: Bitmap? = null): Boolean {
        if (!isSupported(context)) return false
        val shortcut = ShortcutInfoCompat.Builder(context, "feature_${feature.id}")
            .setShortLabel(feature.title.take(12))
            .setLongLabel(feature.title)
            .setIcon(
                icon?.let { IconCompat.createWithBitmap(it) }
                    ?: IconCompat.createWithResource(context, R.drawable.ic_launcher_foreground),
            )
            .setIntent(
                Intent(context, MainActivity::class.java)
                    .setAction(Intent.ACTION_VIEW)
                    // 已经有根页/全屏页在栈上时，先把任务清回根页再交付功能 id，
                    // 否则快捷方式只是把旧页面带到前台，不会立刻跳到功能入口。
                    .addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP,
                    )
                    .putExtra(FeatureDeepLink.EXTRA_FEATURE_ID, feature.id),
            )
            .build()
        return runCatching {
            ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
        }.getOrDefault(false)
    }
}