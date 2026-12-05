package com.sdmu.guanlitong.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import com.sdmu.guanlitong.ui.theme.Dimens

/**
 * 空态 / 错误态的统一写法：占满可用区域，正中一行原因，需要时给一个「重试」。
 *
 * 作为 Column 的直接子级时传 `Modifier.weight(1f).fillMaxWidth()`，才会占满剩余高度。
 * 不加插画和多余标题，把原因说清楚就够了。
 */
@Composable
fun CenteredMessage(
    text: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
) {
    Box(modifier.fillMaxSize().padding(Dimens.SpaceXxl), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (onRetry != null) {
                Spacer(Modifier.height(Dimens.SpaceMedium))
                TextButton(onClick = onRetry) { Text("重试") }
            }
        }
    }
}
