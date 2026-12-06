package com.sdmu.guanlitong.plugin

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.ui.graphics.vector.ImageVector
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * 插件图标解析：manifest 可以声明
 *
 * - 宿主预置短键（`water` / `web` / `book` / `settings` / `extension`）；
 * - Material 图标名，默认 Outlined，支持 `filled/`、`rounded/`、`sharp/`、`twotone/` 前缀，
 *   写法可用 `home_work`、`home-work`、`HomeWork`；
 * - 随包携带的 `.png` / `.ico` / `.svg` 图片文件。
 *
 * Material 图标按类名反射取向量（`androidx.compose.material.icons.outlined.HomeWorkKt`），
 * 因此不必为每个图标写映射表；R8 侧用 proguard-rules.pro 的 keep 保证图标类不被裁掉/改名。
 * 入口注册不依赖加载插件 dex，也避免插件把任意对象塞进宿主 UI。
 */
object PluginIcons {

    /** 已解析结果；同一 key 只反射一次。解析失败也缓存，避免每次重组重复找类。 */
    private val cache = ConcurrentHashMap<String, ImageVector>()

    private val PRESETS = mapOf(
        "water" to Icons.Outlined.WaterDrop,
        "waterdrop" to Icons.Outlined.WaterDrop,
        "water_drop" to Icons.Outlined.WaterDrop,
        "web" to Icons.Outlined.Language,
        "language" to Icons.Outlined.Language,
        "book" to Icons.Outlined.MenuBook,
        "menubook" to Icons.Outlined.MenuBook,
        "settings" to Icons.Outlined.Settings,
        "extension" to Icons.Outlined.Extension,
    )

    private class StyleSpec(val pkg: String, val receiver: Any, val mirroredReceiver: Any)

    private val STYLES = mapOf(
        "outlined" to StyleSpec("outlined", Icons.Outlined, Icons.AutoMirrored.Outlined),
        "filled" to StyleSpec("filled", Icons.Filled, Icons.AutoMirrored.Filled),
        "rounded" to StyleSpec("rounded", Icons.Rounded, Icons.AutoMirrored.Rounded),
        "sharp" to StyleSpec("sharp", Icons.Sharp, Icons.AutoMirrored.Sharp),
        "twotone" to StyleSpec("twotone", Icons.TwoTone, Icons.AutoMirrored.TwoTone),
    )

    /** 图标库里以数字开头的名字用了英文数字前缀，按 Compose 的类名补齐。 */
    private val NUMBER_PREFIXES = mapOf(
        "3d" to "ThreeD",
        "360" to "ThreeSixty",
        "4k" to "FourK",
        "5g" to "FiveG",
        "1x" to "OneX",
        "2d" to "TwoD",
        "6" to "Six",
        "8k" to "EightK",
        "9k" to "NineK",
        "10k" to "TenK",
    )

    /** 解析内置图标键；未知名字回退 [Icons.Outlined.Extension]。 */
    fun resolve(key: String?): ImageVector {
        val raw = key?.trim().orEmpty()
        if (raw.isEmpty()) return Icons.Outlined.Extension
        cache[raw]?.let { return it }
        return resolveUncached(raw).also { cache[raw] = it }
    }

    private fun resolveUncached(raw: String): ImageVector {
        PRESETS[raw.lowercase()]?.let { return it }
        val (style, name) = splitStyle(raw)
        val spec = STYLES[style] ?: return Icons.Outlined.Extension
        val pascal = pascalCase(name) ?: return Icons.Outlined.Extension
        return lookup(spec, pascal) ?: Icons.Outlined.Extension
    }

    /** `filled/home_work`、`sharp:settings` 或裸名字（默认 outlined）。 */
    private fun splitStyle(raw: String): Pair<String, String> {
        val separator = raw.indexOfFirst { it == ':' || it == '/' }
        if (separator > 0) {
            val style = raw.substring(0, separator).lowercase()
            if (style in STYLES) return style to raw.substring(separator + 1)
        }
        return "outlined" to raw
    }

    /**
     * `home_work` / `home-work` / `HomeWork` → `HomeWork`；已写成 PascalCase 的原样保留。
     * 供反射与单测复用。
     */
    internal fun pascalCase(raw: String): String? {
        val parts = raw.split('_', '-', ' ', '.').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        return buildString {
            parts.forEachIndexed { index, part ->
                val segment = if (index == 0) {
                    NUMBER_PREFIXES[part.lowercase()] ?: part
                } else {
                    part
                }
                if (segment.isEmpty()) return null
                append(segment[0].uppercaseChar())
                append(segment.substring(1))
            }
        }
    }

    /**
     * 先按普通包取，再按 AutoMirrored 包取（方向性图标放在 automirrored 下）。
     * 类名或 getter 不存在时返回 null，由调用方回退。
     */
    private fun lookup(spec: StyleSpec, name: String): ImageVector? =
        invokeGetter("androidx.compose.material.icons.${spec.pkg}.${name}Kt", spec.receiver, name)
            ?: invokeGetter(
                "androidx.compose.material.icons.automirrored.${spec.pkg}.${name}Kt",
                spec.mirroredReceiver,
                name,
            )

    private fun invokeGetter(classFqn: String, receiver: Any, name: String): ImageVector? =
        runCatching {
            val cls = Class.forName(classFqn, false, PluginIcons::class.java.classLoader)
            cls.getMethod("get$name", receiver.javaClass).invoke(null, receiver) as? ImageVector
        }.getOrNull()

    /** 该 icon 值是否是图片文件名（而不是内置图标键）。 */
    fun isImageKey(icon: String?): Boolean {
        val key = icon?.trim()?.lowercase() ?: return false
        return key.endsWith(".png") || key.endsWith(".ico") || key.endsWith(".svg")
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