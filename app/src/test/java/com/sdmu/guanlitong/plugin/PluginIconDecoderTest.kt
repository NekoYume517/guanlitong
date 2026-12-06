package com.sdmu.guanlitong.plugin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class PluginIconDecoderTest {

    private fun icoWith(entries: List<Triple<Int, Int, Int>>): ByteArray {
        // entries: (areaPx, length, offset)
        val header = ByteArray(6 + entries.size * 16)
        val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        bb.putShort(0, 0)
        bb.putShort(2, 1)
        bb.putShort(4, entries.size.toShort())
        entries.forEachIndexed { i, (px, len, off) ->
            val base = 6 + i * 16
            header[base] = if (px >= 256) 0 else px.toByte()
            header[base + 1] = if (px >= 256) 0 else px.toByte()
            bb.putShort(base + 4, 1)
            bb.putShort(base + 6, 32)
            bb.putInt(base + 8, len)
            bb.putInt(base + 12, off)
        }
        // pad body so offsets are valid
        val maxEnd = entries.maxOf { it.third + it.second }
        return header.copyOf(maxEnd.coerceAtLeast(header.size))
    }

    @Test
    fun selectsLargestEntryByArea() {
        val bytes = icoWith(listOf(Triple(32, 100, 6 + 16 * 3), Triple(256, 200, 6 + 16 * 3 + 100)))
        val entry = PluginIconDecoder.selectLargestEntry(bytes)
        assertEquals(6 + 16 * 3 + 100, entry?.offset)
        assertEquals(200, entry?.length)
        assertEquals(256 * 256, entry?.area)
    }

    @Test
    fun returnsNullForNonIco() {
        assertNull(PluginIconDecoder.selectLargestEntry("not an icon".toByteArray()))
        assertNull(PluginIconDecoder.selectLargestEntry(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)))
    }

    @Test
    fun isImageKeyDetectsPngIcoAndSvg() {
        assertTrue(PluginIcons.isImageKey("icon.png"))
        assertTrue(PluginIcons.isImageKey("assets/LOGO.ICO"))
        assertTrue(PluginIcons.isImageKey("assets/logo.svg"))
        assertTrue(!PluginIcons.isImageKey("extension"))
        assertTrue(!PluginIcons.isImageKey(null))
    }

    @Test
    fun isSvgDetectsSvgDocuments() {
        assertTrue(PluginIconDecoder.isSvg("""<svg viewBox="0 0 24 24"><path d="M0 0h24v24z"/></svg>""".toByteArray()))
        assertTrue(
            PluginIconDecoder.isSvg(
                "﻿<?xml version=\"1.0\"?>\n<svg xmlns=\"http://www.w3.org/2000/svg\"/>".toByteArray(),
            ),
        )
        assertTrue(!PluginIconDecoder.isSvg(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)))
        assertTrue(!PluginIconDecoder.isSvg(ByteArray(0)))
    }

    @Test
    fun imageFileStaysInsidePluginDir() {
        val dir = createTempDir()
        try {
            val icon = File(dir, "icon.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            assertEquals(icon.canonicalFile, PluginIcons.imageFile(dir, "icon.png"))
            assertNull(PluginIcons.imageFile(dir, "../escape.png"))
            assertNull(PluginIcons.imageFile(dir, "/etc/passwd.png"))
            File(dir, "logo.svg").writeText("<svg/>")
            assertEquals(File(dir, "logo.svg").canonicalFile, PluginIcons.imageFile(dir, "logo.svg"))
            assertNull(PluginIcons.imageFile(dir, "extension"))
            assertNull(PluginIcons.imageFile(null, "icon.png"))
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun createTempDir(): File =
        File.createTempFile("plugin-icon-test", "").let { file ->
            file.delete()
            file.mkdirs()
            file
        }
}
