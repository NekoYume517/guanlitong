package com.sdmu.guanlitong.ui.express

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.sdmu.guanlitong.data.express.pickup.model.CodeType

/** 用 zxing 离线生成身份码的二维码或 Code128 条形码（白底，方便驿站扫码枪识别）。 */
@Composable
fun PickupCodeImage(
    content: String,
    type: CodeType,
    modifier: Modifier = Modifier,
    sizeDp: Int = 240,
) {
    val bitmap = remember(content, type) { renderCode(content, type) }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = "身份码",
            modifier = modifier
                .clip(RoundedCornerShape(8.dp))
                .background(androidx.compose.ui.graphics.Color.White)
                .padding(10.dp),
            contentScale = ContentScale.Fit,
        )
    }
}

fun encodeQrBitmap(content: String, size: Int = 560): Bitmap? = runCatching {
    val matrix = MultiFormatWriter().encode(
        content, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 2),
    )
    Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565).also { bmp ->
        for (x in 0 until size) for (y in 0 until size) {
            bmp.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
        }
    }
}.getOrNull()

private fun renderCode(content: String, type: CodeType): ImageBitmap? {
    if (content.isBlank()) return null
    return runCatching {
        val hints = mapOf(EncodeHintType.MARGIN to 2)
        when (type) {
            CodeType.QR, CodeType.IMAGE_URL -> {
                val size = 720
                val matrix = MultiFormatWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints)
                Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565).also { bmp ->
                    for (x in 0 until size) for (y in 0 until size) {
                        bmp.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
                    }
                }.asImageBitmap()
            }
            CodeType.BARCODE -> {
                val w = 900
                val h = 300
                val matrix = MultiFormatWriter().encode(content, BarcodeFormat.CODE_128, w, h, hints)
                Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565).also { bmp ->
                    for (x in 0 until w) for (y in 0 until h) {
                        bmp.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
                    }
                }.asImageBitmap()
            }
        }
    }.getOrNull()
}
