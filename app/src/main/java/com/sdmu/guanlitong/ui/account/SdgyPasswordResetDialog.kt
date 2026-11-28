package com.sdmu.guanlitong.ui.account

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.sdgy.SdgyPasswordResetProtocol
import kotlinx.coroutines.launch

/**
 * 登录返回强制改密后，在同一个 App 会话中提交新密码。
 * 旧密码由调用方从刚提交的登录表单传入，只作为函数参数使用，不进入可编辑状态。
 * 成功只关闭弹窗并告知调用方；清会话、清旧密码由调用方在持久化层完成。
 */
@Composable
internal fun SdgyPasswordResetDialog(
    oldPassword: String,
    onSubmit: suspend (oldPassword: String, newPassword: String, confirmation: String) -> Unit,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
) {
    var newPassword by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun submit() {
        if (submitting) return
        val validationError = SdgyPasswordResetProtocol.validationError(
            oldPassword,
            newPassword,
            confirmation,
        )
        if (validationError != null) {
            error = validationError
            return
        }
        scope.launch {
            submitting = true
            error = null
            try {
                onSubmit(oldPassword, newPassword, confirmation)
                onChanged()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message?.takeUnless { it.isBlank() } ?: "密码修改失败，请重试"
            } finally {
                submitting = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        title = { Text("更换密码") },
        text = {
            Column {
                Text("当前密码需要更换后才能使用山管 App")
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = newPassword,
                    onValueChange = { if (!submitting) newPassword = it },
                    label = { Text("新密码") },
                    supportingText = { Text("至少 ${SdgyPasswordResetProtocol.MIN_PASSWORD_LENGTH} 位") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !submitting,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = confirmation,
                    onValueChange = { if (!submitting) confirmation = it },
                    label = { Text("确认新密码") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !submitting,
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
                if (submitting) {
                    Spacer(Modifier.height(12.dp))
                    CircularProgressIndicator()
                }
            }
        },
        confirmButton = {
            Button(onClick = ::submit, enabled = !submitting) {
                Text("更换密码")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !submitting) {
                Text("取消")
            }
        },
    )
}
