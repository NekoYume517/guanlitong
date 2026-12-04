package com.sdmu.guanlitong.plugin

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.ui.graphics.vector.ImageVector
import java.io.File

/**
 * 插件图标白名单：manifest 只能声明预置键，或随包携带的 `.png`/`.ico` 图片文件。
 * 这样入口注册不依赖加载 dex，也避免插件把任意对象塞进宿主 UI。
 */
object PluginIcons {
    fun resolve(key: String?): ImageVector = when (key?.lowercase()) {
        "water", "waterdrop", "water_drop" -> Icons.Outlined.WaterDrop
        "web", "language" -> Icons.Outlined.Language
        "book", "menubook" -> Icons.Outlined.MenuBook
        "settings" -> Icons.Outlined.Settings
        else -> Icons.Outlined.Extension
    }

    /** 该 icon 值是否是图片文件名（而不是内置图标键）。 */
    fun isImageKey(icon: String?): Boolean {
        val key = icon?.trim()?.lowercase() ?: return false
        return key.endsWith(".png") || key.endsWith(".ico")
    }

    /**
     * 解析插件目录内的图标文件；非法路径、越界或文件不存在时返回 null。
     * 仅允许插件根目录内的相对路径，禁止 `..` 与绝对路径。
     */
    fun imageFile(dir: File?, icon: String?): File? {
        if (dir == null || !isImageKey(icon)) return null
        val name = icon!!.trim().replace('\\', '/')
        if (name.startsWith("/") || name.split('/').any { it == ".." }) return null
        val base = runCatching { dir.canonicalFile }.getOrNull() ?: return null
        val file = runCatching { File(base, name).canonicalFile }.getOrNull() ?: return null
        if (!file.path.startsWith(base.path + File.separator)) return null
        return file.takeIf { it.isFile }
    }

    /** 本地图片的 `file://` URL，供 rememberRemoteIcon 统一加载。 */
    fun fileUrl(file: File?): String = file?.let { "file://${it.absolutePath}" } ?: ""
}
