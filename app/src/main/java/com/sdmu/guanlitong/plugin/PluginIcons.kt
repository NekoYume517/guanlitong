package com.sdmu.guanlitong.plugin

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * 插件图标白名单：manifest 只能声明预置键，不能传任意资源或类名。
 * 这样入口注册不依赖加载 dex，也避免插件把任意对象塞进宿主 UI。
 */
object PluginIcons {
    fun resolve(key: String?): ImageVector = when (key?.lowercase()) {
        "water", "waterdrop", "water_drop" -> Icons.Outlined.WaterDrop
        "web", "language" -> Icons.Outlined.Language
        "book", "menubook" -> Icons.Outlined.MenuBook
        "print", "printer", "receipt" -> Icons.Outlined.Print
        "settings" -> Icons.Outlined.Settings
        else -> Icons.Outlined.Extension
    }
}
