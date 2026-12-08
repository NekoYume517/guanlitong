package com.sdmu.guanlitong.data.express

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log

/**
 * 快递助手入口的启动器：把 [ExpressLinks] 里的平台数据变成一次可成功的跳转。
 *
 * 全程不需要登录态，也不需要任何运行时权限：身份码由目标 App 用它自己的会话实时生成。
 * 目标包名必须在 AndroidManifest 的 `<queries>` 里声明，否则 Android 11 起
 * [Intent.resolveActivity] 与 [android.content.pm.PackageManager.getLaunchIntentForPackage]
 * 一律返回 null，功能会整体失效。
 *
 * 降级顺序：逐条试深链 → 网页兜底 → 按包名启动 App 首页。任一步成功即返回 true。
 */
object ExpressLauncher {

    private const val TAG = "ExpressLauncher"

    /** 全部尝试都失败时返回 false，由调用方给用户一句可读提示。 */
    fun open(context: Context, platform: ExpressPlatform): Boolean {
        for (uri in platform.deepLinks) {
            for (pkg in platform.packages) {
                if (startView(context, uri, pkg)) return true
            }
        }
        if (platform.webUrl.isNotBlank()) {
            // 先让目标 App 自己打开网页，登录态还在；打不开再交给系统浏览器。
            if (platform.packages.any { startView(context, platform.webUrl, it) }) return true
            if (startView(context, platform.webUrl, null)) return true
        }
        return platform.packages.any { startApp(context, it) }
    }

    /**
     * 用 ACTION_VIEW 打开一条地址。
     *
     * 先 [Intent.resolveActivity] 判空再 [Context.startActivity]，因此不会抛
     * [ActivityNotFoundException]；带包名限定可以避免 scheme 被别的 App 抢走。
     */
    private fun startView(context: Context, uri: String, packageName: String?): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
            packageName?.let(::setPackage)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            if (intent.resolveActivity(context.packageManager) == null) {
                Log.i(TAG, "no activity resolves $uri for ${packageName ?: "any package"}")
                false
            } else {
                context.startActivity(intent)
                true
            }
        } catch (error: ActivityNotFoundException) {
            false
        } catch (error: SecurityException) {
            false
        }
    }

    /** 深链与网页都打不开时的最后一步：按包名把 App 拉起来。 */
    private fun startApp(context: Context, packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (error: ActivityNotFoundException) {
            false
        } catch (error: SecurityException) {
            false
        }
    }
}
