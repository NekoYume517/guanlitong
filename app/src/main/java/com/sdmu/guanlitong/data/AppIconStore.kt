package com.sdmu.guanlitong.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * 桌面图标切换：靠两个 activity-alias 的启停实现。
 *
 * Android 没有运行时改图标的公开 API，图标只能是安装包里预置的资源，
 * 所以这里只提供「默认」与「校徽」两套预设；同一时间只启用一个 alias。
 *
 * 切换时用 [PackageManager.DONT_KILL_APP]，但启动 Activity 的 alias 变化仍可能
 * 让部分桌面把旧图标当成已卸载，需要在系统弹窗/桌面上重新拖一次。
 */
enum class AppIcon(val alias: String) {
    DEFAULT("com.sdmu.guanlitong.LauncherDefault"),
    SCHOOL("com.sdmu.guanlitong.LauncherSchool"),
}

object AppIconStore {

    fun current(context: Context): AppIcon {
        val pm = context.packageManager
        return AppIcon.entries.firstOrNull { icon ->
            pm.getComponentEnabledSetting(ComponentName(context, icon.alias)) ==
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } ?: AppIcon.DEFAULT
    }

    /** 先启用目标 alias，再停用另一个，避免桌面短暂看不到任何入口。 */
    fun select(context: Context, icon: AppIcon) {
        val pm = context.packageManager
        pm.setComponentEnabledSetting(
            ComponentName(context, icon.alias),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
        AppIcon.entries.filter { it != icon }.forEach { other ->
            pm.setComponentEnabledSetting(
                ComponentName(context, other.alias),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }
}
