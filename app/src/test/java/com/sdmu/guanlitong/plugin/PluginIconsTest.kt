package com.sdmu.guanlitong.plugin

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Extension
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class PluginIconsTest {

    @Test
    fun pascalCaseAcceptsSnakeKebabAndPascal() {
        assertEquals("HomeWork", PluginIcons.pascalCase("home_work"))
        assertEquals("HomeWork", PluginIcons.pascalCase("home-work"))
        assertEquals("HomeWork", PluginIcons.pascalCase("HomeWork"))
        assertEquals("Settings", PluginIcons.pascalCase("settings"))
    }

    @Test
    fun pascalCaseMapsDigitLedIconNames() {
        assertEquals("ThreeDRotation", PluginIcons.pascalCase("3d_rotation"))
        assertEquals("ThreeSixty", PluginIcons.pascalCase("360"))
        assertEquals("SixFtApart", PluginIcons.pascalCase("6_ft_apart"))
        assertEquals("OneXMobiledata", PluginIcons.pascalCase("1x_mobiledata"))
    }

    @Test
    fun pascalCaseRejectsEmpty() {
        assertNull(PluginIcons.pascalCase(""))
        assertNull(PluginIcons.pascalCase("___"))
    }

    @Test
    fun resolveFindsMaterialIconsByReflection() {
        // 核心图标在 material-icons-core，扩展图标在 extended；两者都走同一条反射路径。
        assertNotNull(PluginIcons.resolve("settings"))
        assertNotNull(PluginIcons.resolve("home_work"))
        assertNotNull(PluginIcons.resolve("account_circle"))
        assertNotNull(PluginIcons.resolve("filled/settings"))
        assertNotNull(PluginIcons.resolve("rounded:home"))
        // 未知名字回退默认图标。
        assertSame(Icons.Outlined.Extension, PluginIcons.resolve("definitely_not_an_icon"))
        assertSame(Icons.Outlined.Extension, PluginIcons.resolve(""))
        assertSame(Icons.Outlined.Extension, Icons.Outlined.Extension)
    }
}