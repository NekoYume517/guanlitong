package com.sdmu.guanlitong.ui.brush

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.MainActivity
import com.sdmu.guanlitong.service.BrushTaskRegistry
import com.sdmu.guanlitong.service.BrushTaskSnapshot
import com.sdmu.guanlitong.ui.components.TaskRow
import com.sdmu.guanlitong.ui.components.brushTaskRoute
import com.sdmu.guanlitong.ui.page.PageActivity
import com.sdmu.guanlitong.ui.theme.GuanLiTongTheme
import kotlinx.coroutines.launch

/**
 * 系统悬浮窗在「多个进行中任务」时打开这条透明 Activity，用底部 sheet 列出任务。
 *
 * 单任务仍由 [com.sdmu.guanlitong.service.BrushOverlayManager] 直达对应进度页；
 * 这里只负责多选一，点完立即 finish，不留空白页。
 */
class BrushTaskPickerActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(0.4f)
        setContent {
            GuanLiTongTheme {
                PickerSheet(
                    onOpen = { task -> openTask(task) },
                    onDismiss = { finish() },
                )
            }
        }
    }

    private fun openTask(task: BrushTaskSnapshot) {
        val route = brushTaskRoute(this, task)
        if (route != null) {
            startActivity(PageActivity.intent(this, route))
        } else {
            startActivity(
                Intent(this, MainActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP,
                ),
            )
        }
        finish()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickerSheet(onOpen: (BrushTaskSnapshot) -> Unit, onDismiss: () -> Unit) {
    val tasks by BrushTaskRegistry.tasks.collectAsState()
    if (tasks.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // 点任务后先播完收起动画再离开，避免 sheet 被瞬时移除。
    val selectTask: (BrushTaskSnapshot) -> Unit = { task ->
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            if (!sheetState.isVisible) onOpen(task)
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "进行中的任务（${tasks.size}）",
                style = MaterialTheme.typography.titleMedium,
            )
            tasks.forEach { task ->
                TaskRow(task) { selectTask(task) }
            }
        }
    }
}