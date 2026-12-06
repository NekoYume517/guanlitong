package com.sdmu.guanlitong.plugin

import android.content.Context
import android.net.Uri
import android.util.Log
import com.sdmu.guanlitong.BuildConfig
import com.sdmu.guanlitong.data.DashboardStore
import com.sdmu.guanlitong.data.registry.EntryRegistry
import com.sdmu.guanlitong.data.registry.WidgetCatalog
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipFile

data class PluginInstallResult(
    val success: Boolean,
    val message: String,
    val restartRequired: Boolean = false,
)

/** 插件管理页一行；invalid 行带失败原因。 */
data class PluginRow(
    val id: String,
    val name: String,
    val version: Int,
    val sizeBytes: Long,
    val source: PluginSource,
    val valid: Boolean,
    val enabled: Boolean = true,
    val reason: String? = null,
    val pageCount: Int = 0,
    /** 插件图片图标（file://）；为空时用 [iconKey] 解析内置图标。 */
    val iconUrl: String = "",
    /** manifest 里的图标键：内置短键、Material 图标名或包内图片文件名。 */
    val iconKey: String = "",
    /** 从 GitHub 市场装来的来源仓库（owner/repo）；为空表示手动安装或内置。 */
    val repoFullName: String? = null,
)

/**
 * 「先看一眼再装」的预览结果。
 *
 * 从系统「用管院通打开 / 分享到管院通」进来的文件先解析 manifest，只展示插件名称与基本信息，
 * 用户确认后才真正落盘。临时解包目录随对象持有，调用方必须最终 [PluginInstaller.installPreview]
 * 或 [PluginInstaller.discardPreview] 释放。
 */
data class PluginPreview(
    val manifest: PluginManifest?,
    /** 非空表示这个文件不能作为插件安装（读取失败、缺 manifest、版本/兼容性不满足等）。 */
    val error: String?,
    val sizeBytes: Long,
    val zipFile: File,
    val runDir: File,
) {
    val ok: Boolean get() = manifest != null && error == null
}

/**
 * .gyt（zip）插件安装/卸载。
 *
 * 安装流程：复制到 cache 临时目录 → 读 manifest → 校验 id/版本/宿主版本/哈希/签名
 * → 安全解压到临时目录 → 原子替换 filesDir/plugins/{id} → 注册入口。
 *
 * 不负责 UI；调用方需放到 IO 线程。更新后旧 dex 类不能卸载，返回 restartRequired=true。
 */
object PluginInstaller {
    private const val TAG = "PluginInstaller"
    private const val MAX_ZIP_BYTES = 64L * 1024 * 1024
    private const val MAX_UNPACKED_BYTES = 128L * 1024 * 1024
    private const val MAX_ENTRIES = 2000

    fun install(context: Context, uri: Uri): PluginInstallResult {
        val runDir = File(context.cacheDir, "plugin-install/${System.currentTimeMillis()}")
        runDir.mkdirs()
        val zipFile = File(runDir, "plugin.gyt")
        try {
            copyUriTo(context, uri, zipFile)?.let { return fail(it) }
            return installZip(context, zipFile, runDir)
        } finally {
            runDir.deleteRecursively()
        }
    }

    /**
     * 只解析 .gyt/.zip 的 manifest 用于确认弹窗，不做校验以外的落盘。
     *
     * 会先把文件复制到 cache 临时目录，返回对象持有该临时目录；确认安装走 [installPreview]，
     * 放弃安装走 [discardPreview]。全程不读取原始 Uri，系统给的临时读权限失效也不影响后续步骤。
     */
    fun preview(context: Context, uri: Uri): PluginPreview {
        val runDir = File(context.cacheDir, "plugin-install/${System.currentTimeMillis()}")
        runDir.mkdirs()
        val zipFile = File(runDir, "plugin.gyt")
        copyUriTo(context, uri, zipFile)?.let {
            return PluginPreview(null, it, 0L, zipFile, runDir)
        }
        val size = zipFile.length()
        val manifest = try {
            ZipFile(zipFile).use { zip ->
                val entry = zip.getEntry("manifest.json")
                    ?: return PluginPreview(null, "不是有效的插件包：缺少 manifest.json", size, zipFile, runDir)
                val text = zip.getInputStream(entry)
                    .bufferedReader()
                    .use { reader -> reader.readText().take(64 * 1024) }
                PluginManifestJson.parse(text)
            }
        } catch (e: Throwable) {
            return PluginPreview(null, "插件清单解析失败：${e.message ?: "格式错误"}", size, zipFile, runDir)
        }
        val conflict = when {
            manifest.version <= 0 -> "插件版本号无效"
            manifest.entryClass.isBlank() -> "插件清单缺少 entryClass"
            manifest.apiVersion > PLUGIN_API_VERSION ->
                "插件 API 版本 ${manifest.apiVersion} 高于宿主支持的 $PLUGIN_API_VERSION"
            else -> PluginVersionMatcher.check(manifest, BuildConfig.VERSION_NAME)
        }
        if (conflict != null) {
            return PluginPreview(null, conflict, size, zipFile, runDir)
        }
        val registered = PluginRegistry.plugin(manifest.id)
        if (registered?.source == PluginSource.COMPILED) {
            return PluginPreview(null, "「${manifest.name}」是 App 内置插件，无需安装", size, zipFile, runDir)
        }
        if (registered == null && EntryRegistry.serviceById(manifest.id) != null) {
            return PluginPreview(null, "服务 id「${manifest.id}」已被占用", size, zipFile, runDir)
        }
        return PluginPreview(manifest, null, size, zipFile, runDir)
    }

    /** 落实一次预览过的安装；无论成功失败都会清理临时目录。 */
    fun installPreview(context: Context, preview: PluginPreview): PluginInstallResult {
        val manifest = preview.manifest
        if (manifest == null || preview.error != null) {
            preview.runDir.deleteRecursively()
            return fail(preview.error ?: "插件包无效")
        }
        return try {
            installZip(context, preview.zipFile, preview.runDir)
        } finally {
            preview.runDir.deleteRecursively()
        }
    }

    /** 放弃一次预览，删除临时副本。 */
    fun discardPreview(preview: PluginPreview) {
        runCatching { preview.runDir.deleteRecursively() }
    }

    /** 把 Uri 内容复制到 dest，返回 null 表示成功，否则是可展示的原因。 */
    private fun copyUriTo(context: Context, uri: Uri, dest: File): String? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            var total = 0L
            dest.outputStream().use { output ->
                val buffer = ByteArray(8192)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_ZIP_BYTES) error("插件包超过 64 MB")
                    output.write(buffer, 0, read)
                }
            }
        } ?: error("无法读取所选文件")
        null
    }.getOrElse { it.message ?: "读取文件失败" }

    fun uninstall(context: Context, pluginId: String): Boolean {
        val plugin = PluginRegistry.plugin(pluginId)
        if (plugin?.source == PluginSource.COMPILED) return false
        val dir = File(context.filesDir, "plugins/$pluginId")
        val existed = dir.exists()
        dir.deleteRecursively()
        PluginRegistry.unregister(context, pluginId)
        // 概览里已添加的插件卡片一并移除，避免留下失效占位。
        val dashboard = DashboardStore.get(context)
        dashboard.items.value
            .filter { it.pluginKey?.startsWith("$pluginId.") == true }
            .forEach { dashboard.remove(it.id) }
        dashboard.forgetPluginAutoPlace(pluginId)
        PluginSourceStore.remove(context, pluginId)
        // 无效目录（未注册但占着位置）也要允许删除。
        return existed || plugin != null
    }

    fun list(context: Context): List<PluginRow> {
        val rows = mutableListOf<PluginRow>()
        PluginRegistry.all().forEach { plugin ->
            val iconKey = plugin.manifest.icon.ifBlank {
                plugin.manifest.entries.firstOrNull()?.icon ?: ""
            }
            rows += PluginRow(
                id = plugin.manifest.id,
                name = plugin.manifest.name,
                version = plugin.manifest.version,
                sizeBytes = plugin.dir?.sizeBytes() ?: 0L,
                source = plugin.source,
                valid = true,
                enabled = PluginRegistry.isEnabled(context, plugin.manifest.id),
                pageCount = plugin.manifest.pages.size,
                iconUrl = PluginIcons.fileUrl(PluginIcons.imageFile(plugin.dir, iconKey)),
                iconKey = iconKey,
                repoFullName = PluginSourceStore.get(context, plugin.manifest.id)?.fullName,
            )
        }
        val registeredIds = rows.mapTo(mutableSetOf()) { it.id }
        val root = File(context.filesDir, "plugins")
        root.listFiles()?.filter { it.isDirectory }?.forEach { dir ->
            if (!registeredIds.add(dir.name)) return@forEach
            val manifestFile = File(dir, "manifest.json")
            if (!manifestFile.isFile) return@forEach
            val manifest = runCatching { PluginManifestJson.parse(manifestFile.readText()) }.getOrNull()
            val reason = when {
                manifest == null -> "manifest.json 解析失败"
                EntryRegistry.serviceById(dir.name) != null ->
                    "服务 id「${dir.name}」已被内置服务占用"
                else -> PluginVerifier.verifyDetailed(manifest, dir) ?: "未注册"
            }
            rows += PluginRow(
                id = dir.name,
                name = manifest?.name ?: dir.name,
                version = manifest?.version ?: 0,
                sizeBytes = dir.sizeBytes(),
                source = PluginSource.LOCAL,
                valid = false,
                enabled = false,
                reason = reason,
                pageCount = manifest?.pages?.size ?: 0,
                iconKey = manifest?.let { it.icon.ifBlank { it.entries.firstOrNull()?.icon ?: "" } }.orEmpty(),
                iconUrl = PluginIcons.fileUrl(
                    PluginIcons.imageFile(
                        dir,
                        manifest?.let { m ->
                            m.icon.ifBlank { m.entries.firstOrNull()?.icon ?: "" }
                        },
                    ),
                ),
            )
        }
        return rows.sortedWith(compareBy({ !it.valid }, { it.name.lowercase() }))
    }

    private fun installZip(context: Context, zipFile: File, runDir: File): PluginInstallResult {
        val unpackDir = File(runDir, "unpacked").apply { mkdirs() }
        return try {
            ZipFile(zipFile).use { zip ->
                val manifestEntry = zip.getEntry("manifest.json")
                    ?: return fail("不是有效的 .gyt：缺少 manifest.json")
                val manifestText = zip.getInputStream(manifestEntry)
                    .bufferedReader()
                    .use { reader -> reader.readText().take(64 * 1024) }
                val manifest = runCatching { PluginManifestJson.parse(manifestText) }
                    .getOrElse { return fail("manifest 解析失败：${it.message}") }

                if (manifest.version <= 0) return fail("插件版本号无效")
                if (manifest.entryClass.isBlank()) return fail("manifest 缺少 entryClass")
                PluginVersionMatcher.check(manifest, BuildConfig.VERSION_NAME)
                    ?.let { return fail(it) }

                val registered = PluginRegistry.plugin(manifest.id)
                if (registered?.source == PluginSource.COMPILED) {
                    return fail("「${manifest.name}」是 App 内置插件，无需安装")
                }
                if (registered == null && EntryRegistry.serviceById(manifest.id) != null) {
                    return fail("服务 id「${manifest.id}」已被占用")
                }

                extractSafely(zip, unpackDir)?.let { return fail(it) }
                PluginVerifier.verifyDetailed(manifest, unpackDir)
                    ?.let { return fail(it) }

                val pluginsRoot = File(context.filesDir, "plugins").apply { mkdirs() }
                val target = File(pluginsRoot, manifest.id)
                val existingVersion = readVersion(target)
                if (existingVersion > manifest.version) {
                    return fail("已安装 v$existingVersion，不能降级到 v${manifest.version}")
                }
                val restartRequired = existingVersion > 0

                val backup = File(pluginsRoot, "${manifest.id}.bak")
                if (backup.exists()) backup.deleteRecursively()
                if (target.exists() && !target.renameTo(backup)) {
                    return fail("无法替换已安装版本")
                }
                val moved = unpackDir.renameTo(target) ||
                    runCatching { unpackDir.copyRecursively(target, overwrite = true) }.isSuccess
                if (!moved) {
                    target.deleteRecursively()
                    backup.renameTo(target)
                    return fail("写入插件目录失败")
                }
                backup.deleteRecursively()

                if (!PluginRegistry.registerInstalled(context, manifest, target)) {
                    target.deleteRecursively()
                    backup.renameTo(target)
                    return fail("注册插件入口失败")
                }
                DashboardStore.get(context).ensurePluginWidgets(WidgetCatalog.all())

                Log.i(TAG, "已安装 ${manifest.id}@${manifest.version}")
                val enabled = PluginRegistry.isEnabled(context, manifest.id)
                return PluginInstallResult(
                    success = true,
                    message = when {
                        !enabled -> "已安装「${manifest.name}」v${manifest.version}，当前为停用状态"
                        restartRequired -> "已更新「${manifest.name}」v${manifest.version}，重启应用后生效"
                        else -> "已安装「${manifest.name}」v${manifest.version}，入口会在功能页/概览出现"
                    },
                    restartRequired = restartRequired,
                )
            }
        } catch (error: Throwable) {
            Log.e(TAG, "安装失败", error)
            fail(error.message ?: "安装失败")
        } finally {
            unpackDir.deleteRecursively()
        }
    }

    /** 返回 null 表示成功，否则返回原因。 */
    private fun extractSafely(zip: ZipFile, dest: File): String? {
        val root = dest.canonicalPath + File.separator
        var count = 0
        var total = 0L
        for (entry in zip.entries()) {
            if (entry.isDirectory) continue
            if (++count > MAX_ENTRIES) return "插件包文件过多（上限 $MAX_ENTRIES）"
            val name = entry.name.replace('\\', '/').trimStart('/')
            if (name.isBlank() || name.split('/').any { it == ".." }) {
                return "插件包包含非法路径：${entry.name}"
            }
            val out = File(dest, name).canonicalFile
            if (!out.path.startsWith(root)) return "插件包路径越界：${entry.name}"
            out.parentFile?.mkdirs()
            zip.getInputStream(entry).use { input ->
                out.outputStream().use { output ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_UNPACKED_BYTES) {
                            error("插件解压后超过 128 MB")
                        }
                        output.write(buffer, 0, read)
                    }
                }
            }
        }
        if (!File(dest, "classes.dex").isFile) return "插件包缺少 classes.dex"
        return null
    }

    private fun readVersion(dir: File): Int {
        val manifest = File(dir, "manifest.json")
        if (!manifest.isFile) return 0
        return runCatching { JSONObject(manifest.readText()).optInt("version", 0) }
            .getOrDefault(0)
    }

    private fun File.sizeBytes(): Long = walkTopDown()
        .filter { it.isFile }
        .sumOf { it.length() }

    private fun fail(message: String): PluginInstallResult =
        PluginInstallResult(success = false, message = message)
}
