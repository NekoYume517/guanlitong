package com.sdmu.guanlitong.ui.features

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.ServiceCatalog
import com.sdmu.guanlitong.data.ServiceFeature
import com.sdmu.guanlitong.data.targetServiceId

/**
 * 把功能图标画成桌面快捷方式用的位图：服务强调色圆角底 + 白色图标。
 * 直接复用功能页的 ImageVector，不额外维护一套快捷方式图标资源。
 */
@Composable
internal fun rememberFeatureShortcutIcon(feature: ServiceFeature): Bitmap? {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val accent = ServiceCatalog.byId(feature.targetServiceId)?.accent
        ?: MaterialTheme.colorScheme.primary
    val painter = rememberVectorPainter(feature.icon)
    return remember(feature.id, accent, density, direction) {
        val px = with(density) { 108.dp.roundToPx() }.coerceAtLeast(48)
        val image = ImageBitmap(px, px)
        val canvas = Canvas(image)
        CanvasDrawScope().draw(density, direction, canvas, Size(px.toFloat(), px.toFloat())) {
            drawRoundRect(
                color = accent,
                size = Size(px.toFloat(), px.toFloat()),
                cornerRadius = CornerRadius(px * 0.22f, px * 0.22f),
            )
            val inset = px * 0.24f
            val inner = Size(px - inset * 2, px - inset * 2)
            translate(inset, inset) {
                with(painter) {
                    draw(inner, colorFilter = ColorFilter.tint(Color.White))
                }
            }
        }
        image.asAndroidBitmap()
    }
}