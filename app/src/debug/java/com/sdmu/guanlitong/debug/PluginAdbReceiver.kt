package com.sdmu.guanlitong.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.sdmu.guanlitong.plugin.PluginInstaller
import com.sdmu.guanlitong.plugin.PluginRegistry
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 仅 Debug 构建注册的插件调试入口：让 AI / 自动化用 `adb shell am broadcast` 直接安装、
 * 卸载、启用停用、枚举插件，不必在界面上手点，也不必让人肉测。
 *
 * 只在 `app/src/debug` 源集里，release 包不会包含它，导出的广播也只存在于调试包。
 * 结果同时写到 logcat（tag=PluginAdb，前缀 `RESULT `）和 `filesDir/adb/last_result.json`，
 * 方便脚本用 `adb logcat` 或 `adb pull` 读取。
 *
 * 用法（详见 scripts/adb-plugin.sh 与 docs/plugin-adb-testing.md）：
 * ```
 * adb shell am broadcast -n com.sdmu.guanlitong/com.sdmu.guanlitong.debug.PluginAdbReceiver \
 *     -a com.sdmu.guanlitong.debug.PLUGIN --es op install \
 *     --es path /sdcard/Android/data/com.sdmu.guanlitong/files/adb/full-test.gyt
 * ```
 */
class PluginAdbReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val appContext = context.applicationContext
        Thread {
            val result = try {
                handle(appContext, intent)
            } catch (t: Throwable) {
                fail(intent.getStringExtra(EXTRA_OP).orEmpty(), "${t.javaClass.simpleName}: ${t.message}")
            }
            Log.i(TAG, "RESULT $result")
            runCatching {
                val dir = File(appContext.filesDir, "adb").apply { mkdirs() }
                File(dir, "last_result.json").writeText(result)
            }
            pending.finish()
        }.apply { name = "plugin-adb" }.start()
    }

    private fun handle(context: Context, intent: Intent): String {
        val op = intent.getStringExtra(EXTRA_OP)?.trim()?.lowercase().orEmpty()
        return when (op) {
            "ping" -> ok(op)
                .put("app", context.packageName)
                .put("version", versionName(context))
                .put("debug", isDebug(context))
                .toString()

            "list" -> {
                val rows = JSONArray()
                PluginInstaller.list(context).forEach { row ->
                    rows.put(
                        JSONObject()
                            .put("id", row.id)
                            .put("name", row.name)
                            .put("version", row.version)
                            .put("enabled", row.enabled)
                            .put("valid", row.valid)
                            .put("sizeBytes", row.sizeBytes)
                            .put("source", row.source.name)
                            .apply { row.reason?.let { put("reason", it) } },
                    )
                }
                ok(op).put("count", rows.length()).put("plugins", rows).toString()
            }

            "install" -> {
                val file = resolveFile(context, intent.getStringExtra(EXTRA_PATH))
                    ?: return fail(op, "路径为空或不在允许目录（只允许外部私有目录/files/adb 或 /data/local/tmp）")
                if (!file.exists() || !file.isFile) return fail(op, "文件不存在：${file.absolutePath}")
                val result = PluginInstaller.install(context, Uri.fromFile(file))
                JSONObject()
                    .put("ok", result.success)
                    .put("op", op)
                    .put("message", result.message)
                    .put("restartRequired", result.restartRequired)
                    .toString()
            }

            "uninstall", "enable", "disable" -> {
                val id = intent.getStringExtra(EXTRA_ID)?.trim().orEmpty()
                if (id.isBlank()) return fail(op, "缺少 id")
                val done = when (op) {
                    "uninstall" -> PluginInstaller.uninstall(context, id)
                    else -> PluginRegistry.setEnabled(context, id, op == "enable")
                }
                JSONObject()
                    .put("ok", done)
                    .put("op", op)
                    .put("id", id)
                    .put("message", if (done) "已完成" else "未找到该插件或状态未变化")
                    .toString()
            }

            else -> fail(op, "未知 op；可用：ping/list/install/uninstall/enable/disable")
        }
    }

    /** 只允许读调试目录里的文件，避免广播被滥用读取任意路径。 */
    private fun resolveFile(context: Context, raw: String?): File? {
        val path = raw?.trim().orEmpty()
        if (path.isBlank()) return null
        val file = File(path)
        val allowedRoots = listOfNotNull(
            context.getExternalFilesDir(null)?.absolutePath,
            context.cacheDir.absolutePath,
            context.filesDir.absolutePath,
            "/data/local/tmp",
        )
        val canonical = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
        if (allowedRoots.none { canonical.startsWith("$it/") || canonical == it }) return null
        return file
    }

    private fun ok(op: String): JSONObject = JSONObject().put("ok", true).put("op", op)

    private fun fail(op: String, message: String): String =
        JSONObject().put("ok", false).put("op", op).put("message", message).toString()

    private fun versionName(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }.getOrDefault("")

    private fun isDebug(context: Context): Boolean =
        (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0

    private companion object {
        const val TAG = "PluginAdb"
        const val EXTRA_OP = "op"
        const val EXTRA_PATH = "path"
        const val EXTRA_ID = "id"
    }
}
