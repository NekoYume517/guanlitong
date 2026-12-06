package com.sdmu.guanlitong.plugin

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import com.caverock.androidsvg.SVG
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 插件图标解码：同时支持 PNG/JPG、Windows `.ico` 与 `.svg`。
 *
 * `.ico` 里条目可能是 PNG（现代图标常见），也可能是 BMP/DIB。
 * 这里优先挑面积最大的条目；PNG 直接解码，BMP 用最小 BMP 文件头重组后交给 BitmapFactory。
 * `.svg` 用 AndroidSVG 等比栅格化成透明位图，`currentColor` 取中性灰，保证亮/暗主题都看得见。
 * 只是显示用途，解码失败一律返回 null，由调用方回退内置图标。
 */
object PluginIconDecoder {

    fun decode(bytes: ByteArray, maxPx: Int = 192): Bitmap? {
        if (bytes.size < 8) return null
        return when {
            isSvg(bytes) -> decodeSvg(bytes, maxPx)
            isIco(bytes) -> decodeIco(bytes, maxPx)
            else -> decodeBitmap(bytes, maxPx)
        }
    }

    /** 纯逻辑：按文件头判断是否是 SVG，供解码与单测复用。 */
    internal fun isSvg(b: ByteArray): Boolean {
        val head = String(b, 0, minOf(b.size, 1024), Charsets.UTF_8)
            .trimStart('﻿', ' ', '\t', '\r', '\n')
        if (head.isEmpty()) return false
        return head.startsWith("<svg") || (head.startsWith("<?xml") && head.contains("<svg"))
    }

    private fun decodeSvg(bytes: ByteArray, maxPx: Int): Bitmap? {
        // 很多图标库（lucide 等）用 currentColor 作为描边色；宿主没有给它上下文，
        // 直接替换成中性灰，避免解析成黑色后在深色主题里看不见。
        val source = String(bytes, Charsets.UTF_8)
            .trimStart('﻿')
            .replace("currentColor", "#5F6368", ignoreCase = true)
        val svg = runCatching { SVG.getFromString(source) }.getOrNull() ?: return null
        val size = maxPx.coerceIn(16, 512)
        return runCatching {
            // 视口设成正方形，preserveAspectRatio 会保持原比例并居中，不拉伸。
            svg.setDocumentWidth(size.toFloat())
            svg.setDocumentHeight(size.toFloat())
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            svg.renderToCanvas(Canvas(bitmap))
            bitmap
        }.getOrNull()
    }

    private fun isIco(b: ByteArray): Boolean =
        b.size >= 6 && b[0].toInt() == 0 && b[1].toInt() == 0 &&
            b[2].toInt() == 1 && b[3].toInt() == 0

    private fun decodeBitmap(bytes: ByteArray, maxPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxPx || bounds.outHeight / sample > maxPx) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun decodeIco(bytes: ByteArray, maxPx: Int): Bitmap? {
        val entry = selectLargestEntry(bytes) ?: return null
        val payload = bytes.copyOfRange(entry.offset, entry.offset + entry.length)
        decodeBitmap(payload, maxPx)?.let { return it }
        return decodeIcoBmp(payload, maxPx)
    }

    internal data class IcoEntry(val offset: Int, val length: Int, val area: Int)

    /** 纯逻辑：挑面积最大的条目（0×0 视为 256）。供解码与单测复用。 */
    internal fun selectLargestEntry(bytes: ByteArray): IcoEntry? {
        if (bytes.size < 6 || !isIco(bytes)) return null
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val count = bb.getShort(4).toInt() and 0xFFFF
        if (count <= 0) return null
        var best: IcoEntry? = null
        for (i in 0 until count) {
            val base = 6 + i * 16
            if (base + 16 > bytes.size) break
            val w = if (bytes[base].toInt() == 0) 256 else bytes[base].toInt() and 0xFF
            val h = if (bytes[base + 1].toInt() == 0) 256 else bytes[base + 1].toInt() and 0xFF
            val len = bb.getInt(base + 8)
            val off = bb.getInt(base + 12)
            if (off >= 0 && len > 0 && off.toLong() + len <= bytes.size) {
                val area = w * h
                if (best == null || area > best!!.area) best = IcoEntry(off, len, area)
            }
        }
        return best
    }

    /** ICO 内的 DIB：高度是位图高度的两倍（含 AND 掩码），这里还原成 BMP 让系统解码。 */
    private fun decodeIcoBmp(dib: ByteArray, maxPx: Int): Bitmap? {
        if (dib.size < 40) return null
        val bb = ByteBuffer.wrap(dib).order(ByteOrder.LITTLE_ENDIAN)
        val headerSize = bb.getInt(0)
        val width = bb.getInt(4)
        val heightFull = bb.getInt(8)
        val bitCount = bb.getShort(14).toInt() and 0xFFFF
        val compression = bb.getInt(16)
        if (width <= 0 || heightFull <= 0 || compression != 0) return null
        if (headerSize < 40 || headerSize > dib.size) return null
        val height = heightFull / 2
        val paletteEntries = when {
            bitCount <= 8 -> {
                val declared = if (headerSize >= 40) bb.getInt(32) else 0
                if (declared in 1..256) declared else 1 shl bitCount
            }
            else -> 0
        }
        val paletteSize = paletteEntries * 4
        val pixelOffsetInDib = headerSize + paletteSize
        val rowStride = ((width * bitCount + 31) / 32) * 4
        val xorSize = rowStride * height
        val andStride = ((width + 31) / 32) * 4
        val andSize = andStride * height
        if (pixelOffsetInDib + xorSize > dib.size) return null
        val body = dib.copyOf(maxOf(pixelOffsetInDib + xorSize, pixelOffsetInDib + xorSize + andSize))
        // 把 DIB 里的高度改成真实高度，避免 BitmapFactory 按 2× 高度读取。
        ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN).putInt(8, height)
        val offBits = 14 + pixelOffsetInDib
        val total = 14 + body.size
        val out = ByteArrayOutputStream(total)
        out.write(byteArrayOf(0x42, 0x4D))
        out.write(intLe(total))
        out.write(byteArrayOf(0, 0, 0, 0))
        out.write(intLe(offBits))
        out.write(body)
        return decodeBitmap(out.toByteArray(), maxPx)
    }

    private fun intLe(v: Int): ByteArray = byteArrayOf(
        v.toByte(), (v ushr 8).toByte(), (v ushr 16).toByte(), (v ushr 24).toByte(),
    )
}
