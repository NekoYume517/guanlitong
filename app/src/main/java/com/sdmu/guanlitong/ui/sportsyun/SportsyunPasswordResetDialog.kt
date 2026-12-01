package com.sdmu.guanlitong.ui.sportsyun

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.AccountDefaults
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * 体测原生改密弹窗，与山管 App 的强制改密弹窗一致：
 * 原始密码、新密码、确认新密码三个输入，提交走站点 `/servlet/adminservlet`。
 *
 * 三个输入都使用 [OutlinedSecureTextField]（安全文本组件，密码键盘由系统安全输入处理）。
 * 只有服务端确认改密成功才回调 [onChanged]；新密码只在内存中交给调用方自动登录，
 * 不写日志、路由或偏好。是否记住密码由弹窗里的开关决定。
 */
@Composable
internal fun SportsyunPasswordResetDialog(
    initialOldPassword: String,
    onSubmit: suspend (oldPassword: String, newPassword: String) -> Unit,
    onDismiss: () -> Unit,
    onChanged: (newPassword: String, rememberPassword: Boolean) -> Unit,
) {
    val oldPassword = rememberTextFieldState(initialOldPassword)
    val newPassword = rememberTextFieldState("")
    val confirmation = rememberTextFieldState("")
    var rememberPassword by remember { mutableStateOf(AccountDefaults.REMEMBER_PASSWORD) }
    var submitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun submit() {
        if (submitting) return
        val old = oldPassword.text.toString()
        val new = newPassword.text.toString()
        val confirm = confirmation.text.toString()
        val validationError = sportsyunPasswordValidationError(old, new, confirm)
        if (validationError != null) {
            error = validationError
            return
        }
        scope.launch {
            submitting = true
            error = null
            try {
                onSubmit(old, new)
                if (!submitting) return@launch
                onChanged(new, rememberPassword)
            } catch (e: CancellationException) {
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
        title = { Text("修改体测密码") },
        text = {
            Column {
                Text("初始密码与学号相同，修改后才能查询体测数据。")
                Spacer(Modifier.height(12.dp))
                OutlinedSecureTextField(
                    state = oldPassword,
                    label = { Text("原始密码") },
                    enabled = !submitting,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedSecureTextField(
                    state = newPassword,
                    label = { Text("新密码") },
                    supportingText = { Text("至少 $SPORTSYUN_MIN_PASSWORD_LENGTH 位") },
                    enabled = !submitting,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedSecureTextField(
                    state = confirmation,
                    label = { Text("确认新密码") },
                    enabled = !submitting,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    onKeyboardAction = { submit() },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("记住密码", Modifier.weight(1f))
                    Switch(
                        checked = rememberPassword,
                        onCheckedChange = { if (!submitting) rememberPassword = it },
                        enabled = !submitting,
                    )
                }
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
            Button(onClick = ::submit, enabled = !submitting) { Text("修改密码") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !submitting) { Text("取消") }
        },
    )
}

internal const val SPORTSYUN_MIN_PASSWORD_LENGTH = 6

/** 与页面脚本一致的本地校验；返回 null 表示可以提交。 */
internal fun sportsyunPasswordValidationError(
    oldPassword: String,
    newPassword: String,
    confirmation: String,
): String? = when {
    oldPassword.isBlank() -> "请输入原始密码"
    newPassword.length < SPORTSYUN_MIN_PASSWORD_LENGTH ->
        "密码长度不能小于${SPORTSYUN_MIN_PASSWORD_LENGTH}位"
    newPassword != confirmation -> "两次输入的密码不一样"
    else -> null
}
