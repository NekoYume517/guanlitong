package com.sdmu.guanlitong.ui.cx

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sdmu.guanlitong.data.cx.CxWorkAiSettings
import com.sdmu.guanlitong.data.llm.LlmAssistant
import com.sdmu.guanlitong.ui.navigation.Routes
import com.sdmu.guanlitong.ui.page.PageActivity

/**
 * 「章节任务点 AI 作答」开关卡：刷课入口与课程详情共用。
 *
 * 无模型配置时开关置灰、不可打开，并给「去配置大模型 API」；有配置且用户从未
 * 改过时默认开启（提示「配置后自动开启」）；手动关闭后持久化。
 */
@Composable
fun CxWorkAiCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val settings = remember(context) { CxWorkAiSettings(context.applicationContext) }
    var hasModel by remember { mutableStateOf(LlmAssistant.hasConfiguredModel(context)) }
    var enabled by remember { mutableStateOf(settings.enabled(hasModel)) }
    var explicit by remember { mutableStateOf(settings.explicitlySet()) }

    // 从大模型设置页返回后重新判断配置是否可用。
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val model = LlmAssistant.hasConfiguredModel(context)
                hasModel = model
                enabled = settings.enabled(model)
                explicit = settings.explicitlySet()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("章节任务点 AI 作答", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "作业/章节测验由模型作答并自动提交，会消耗 token；格式不符的题会跳过",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = enabled,
                    enabled = hasModel,
                    onCheckedChange = { checked ->
                        settings.setEnabled(checked)
                        explicit = true
                        enabled = checked
                    },
                )
            }
            if (!hasModel) {
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "还没有配置大模型 API，配置后开关自动可用",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        PageActivity.start(context, Routes.llmSettings())
                    }) { Text("去配置大模型 API") }
                }
            } else if (!explicit) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "配置后自动开启，可随时关闭",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
