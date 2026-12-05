package com.sdmu.guanlitong.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.Account
import com.sdmu.guanlitong.data.AccountDefaults
import com.sdmu.guanlitong.data.AccountStore
import com.sdmu.guanlitong.data.sportsyun.SPORTSYUN_SERVICE_ID
import com.sdmu.guanlitong.data.sportsyun.SportsyunRepository
import com.sdmu.guanlitong.data.sportsyun.SportsyunErrorKind
import com.sdmu.guanlitong.data.sportsyun.SportsyunException
import com.sdmu.guanlitong.data.sportsyun.sportsyunMessage
import com.sdmu.guanlitong.ui.components.InlineLoading
import com.sdmu.guanlitong.ui.components.TransientFeedbackState
import com.sdmu.guanlitong.ui.components.rememberNotifier
import com.sdmu.guanlitong.ui.sportsyun.SportsyunPasswordResetDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** 体测独立登录，绝不落到通用抢课助手 ApiClient。 */
@Composable
fun SportsyunAccountSection(
    account: Account,
    store: AccountStore,
    onChangePassword: () -> Unit,
    onLoginSuccess: () -> Unit = {},
    modifier: Modifier = Modifier,
    feedback: TransientFeedbackState? = null,
) {
    val context = LocalContext.current
    // 登录区没有自己的 Scaffold：在账号页里用它的提示条，单独使用时退回 Toast。
    val notify = rememberNotifier(feedback)
    val repo = remember(context, store) { SportsyunRepository.get(context, store) }
    val scope = rememberCoroutineScope()
    var username by remember(account.username) { mutableStateOf(account.username.ifBlank { repo.authState.value.username }) }
    var password by remember { mutableStateOf(repo.savedPassword.orEmpty()) }
    val authState by repo.authState.collectAsState()
    androidx.compose.runtime.LaunchedEffect(authState.username) {
        if (username.isBlank()) username = authState.username
    }
    var rememberPassword by remember { mutableStateOf(AccountDefaults.REMEMBER_PASSWORD) }
    var visible by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    // 「请输入学号和密码」是表单校验，挂在密码框上；登录失败走一次性提示。
    var passwordError by remember { mutableStateOf<String?>(null) }
    var showPasswordHelp by remember { mutableStateOf(false) }
    var passwordDialogDismissed by remember(account.username) { mutableStateOf(false) }
    val passwordRequired by repo.needsInitialPasswordChange.collectAsState()

    // 改密服务端确认成功后，用刚输入的新密码自动登录；新密码只在内存中传递。
    fun loginWithNewPassword(newPlain: String, remember: Boolean) {
        val user = account.username.ifBlank { repo.account.username }
        if (user.isBlank()) {
            notify("密码已修改，请重新登录")
            return
        }
        scope.launch {
            loading = true
            try {
                repo.loginAfterPasswordChange(user, newPlain, remember)
                notify("密码已修改，已用新密码登录")
                onLoginSuccess()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                notify("密码已修改，请用新密码登录：${e.sportsyunMessage()}")
            } finally {
                loading = false
            }
        }
    }

    // 默认密码登录被接受、站点要求先改密时，直接弹出与山管 App 一致的重置密码弹窗。
    if (authState.requiresPasswordChange && !passwordDialogDismissed) {
        SportsyunPasswordResetDialog(
            initialOldPassword = repo.savedPassword.orEmpty(),
            onSubmit = { old, new -> repo.changePassword(old, new) },
            onDismiss = { passwordDialogDismissed = true },
            onChanged = { newPlain, remember ->
                passwordDialogDismissed = true
                password = ""
                rememberPassword = remember
                loginWithNewPassword(newPlain, remember)
            },
        )
    }

    if (showPasswordHelp) {
        AlertDialog(
            onDismissRequest = { showPasswordHelp = false },
            title = { Text("在网页修改密码") },
            text = { Text("网页会沿用当前体测登录状态。如果网页要求登录，请先登录，再进入修改密码页。完成后返回，并选择「我已完成，重新登录」。取消不会查询体测数据。") },
            confirmButton = { Button(onClick = { showPasswordHelp = false; onChangePassword() }) { Text("打开修改密码页") } },
            dismissButton = { TextButton(onClick = { showPasswordHelp = false }) { Text("取消") } },
        )
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (repo.loggedIn.collectAsState().value && !passwordRequired) {
            LoggedInAccountCard(
                title = "体测账号",
                name = account.username,
                onSignOut = {
                    repo.signOut()
                    store.signOut(SPORTSYUN_SERVICE_ID, clearPassword = true)
                    repo.refreshAccount()
                    username = ""
                    password = ""
                    rememberPassword = AccountDefaults.REMEMBER_PASSWORD
                    passwordError = null
                },
            )
            Text(
                if (repo.savedPassword != null) "登录过期时会用本机保存的密码自动重登。"
                else "没有保存密码，登录过期后需要重新输入。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = { showPasswordHelp = true }, modifier = Modifier.fillMaxWidth()) {
                Text("修改密码")
            }
            return@Column
        }

        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("学号") },
            singleLine = true,
            enabled = !loading,
        )
        OutlinedTextField(
            value = password,
            onValueChange = {
                password = it
                if (it.isNotBlank()) passwordError = null
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("密码") },
            singleLine = true,
            enabled = !loading,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            isError = passwordError != null,
            supportingText = passwordError?.let { error -> { Text(error) } },
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { visible = !visible }) {
                    Icon(
                        if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = if (visible) "隐藏密码" else "显示密码",
                    )
                }
            },
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("记住密码", Modifier.weight(1f))
            Switch(
                checked = rememberPassword,
                onCheckedChange = {
                    rememberPassword = it
                    if (!it) repo.forgetPassword()
                },
                enabled = !loading,
            )
        }
        if (passwordRequired) {
            Text(
                "需要先修改密码才能查询体测数据。",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
            Button(onClick = onChangePassword, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
                Text("修改密码")
            }
        }
        Button(
            enabled = !loading,
            onClick = {
                val user = username.trim()
                val pwd = password
                when {
                    user.isBlank() || pwd.isBlank() -> passwordError = "请输入学号和密码"
                    else -> {
                        passwordError = null
                        scope.launch {
                            loading = true
                            try {
                                repo.login(user, pwd, rememberPassword)
                                store.markLoggedIn(
                                    serviceId = SPORTSYUN_SERVICE_ID,
                                    username = user,
                                    password = if (rememberPassword) pwd else null,
                                )
                                repo.refreshAccount()
                                if (!rememberPassword) repo.forgetPassword()
                                if (repo.authState.value.requiresPasswordChange) {
                                    passwordDialogDismissed = false
                                    notify("需要先修改密码")
                                } else {
                                    notify("登录成功")
                                    onLoginSuccess()
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Throwable) {
                                notify(e.sportsyunMessage())
                                val message = (e as? SportsyunException)?.message.orEmpty()
                                if (e is SportsyunException && e.kind == SportsyunErrorKind.AUTH &&
                                    listOf("初始密码", "修改密码", "改密").any { message.contains(it) }
                                ) {
                                    repo.markInitialPasswordRequired()
                                    store.signOut(SPORTSYUN_SERVICE_ID, clearPassword = false)
                                    onChangePassword()
                                }
                            } finally {
                                loading = false
                        }
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (loading) {
                InlineLoading(color = MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.width(8.dp))
            }
            Text(if (account.loggedIn) "重新登录" else "登录体测")
        }
        Text(
            "初始密码与学号相同。登录信息通过 HTTP 传输。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
