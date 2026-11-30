package com.sdmu.guanlitong.ui.sdgy

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.sdmu.guanlitong.data.sdgy.SdgyFreeClassroomContext
import com.sdmu.guanlitong.ui.navigation.PayloadVault

/**
 * 空闲教室详情的内存暂存。
 *
 * 查询上下文含换票后的会话信息，不能进路由与 SavedState；路由只带句柄。
 * 句柄失效（进程被杀）时详情页回退到列表，不展示过期会话。
 */
object SdgyClassroomDetails {
    data class Payload(val context: SdgyFreeClassroomContext, val classroom: String)

    private val vault = PayloadVault<Payload>()

    fun put(context: SdgyFreeClassroomContext, classroom: String): String =
        vault.put(Payload(context, classroom))

    fun peek(handle: String): Payload? = vault.peek(handle)
    fun remove(handle: String) = vault.remove(handle)
    fun clear() = vault.clear()
}

/**
 * 教室占用详情：独立路由目的地，参数只有句柄。
 * 句柄取不到时优先复用栈内的空闲教室列表，不压新页、不猜会话。
 */
@Composable
fun SdgyClassroomDetailScreen(
    handle: String,
    onBack: () -> Unit,
    onOpenAccount: () -> Unit,
    onMissing: (() -> Unit)? = null,
) {
    val payload = remember(handle) { SdgyClassroomDetails.peek(handle) }
    if (payload == null) {
        // 没有可安全恢复的上下文：回列表由用户重新查询。
        androidx.compose.runtime.LaunchedEffect(handle) { (onMissing ?: onBack)() }
        Scaffold { padding -> Modifier.padding(padding) }
        return
    }
    ClassroomScheduleScreen(
        repository = rememberSdgyRepository(),
        context = payload.context,
        classroom = payload.classroom,
        onBack = onBack,
        onOpenAccount = onOpenAccount,
    )
}
