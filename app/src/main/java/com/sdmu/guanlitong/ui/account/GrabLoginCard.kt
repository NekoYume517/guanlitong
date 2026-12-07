package com.sdmu.guanlitong.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.Account
import com.sdmu.guanlitong.data.AccountDefaults
import com.sdmu.guanlitong.data.AccountStore
import com.sdmu.guanlitong.data.ApiClient
import com.sdmu.guanlitong.data.CookieUtils
import com.sdmu.guanlitong.ui.components.InlineLoading
import com.sdmu.guanlitong.ui.components.TransientFeedbackState
import com.sdmu.guanlitong.ui.components.rememberNotifier
import kotlinx.coroutines.launch

/**
 * 教务助手登录表单。
 *
 * 教务助手只作为教务数据源，不单独占「我的」里的账号入口；
 * 登录输入框直接嵌在「数据来源 → 教务助手」和原生选课页里。
 */
@Composable
fun GrabLoginCard(
    grabUrl: String,
    account: Account,
    store: AccountStore,
    onLoggedIn: () -> Unit,
    modifier: Modifier = Modifier,
    onSignedOut: () -> Unit = {},
    showTitle: Boolean = true,
    feedback: TransientFeedbackState? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 这张卡没有自己的 Scaffold：在账号页里用它的提示条，单独使用时退回 Toast。
    val notify = rememberNotifier(feedback)

    var username by remember(account.username) { mutableStateOf(account.username) }
    var password by remember(account.username, account.hasPassword) {
        mutableStateOf(store.passwordOf("grab").orEmpty())
    }
    var passwordVisible by remember { mutableStateOf(false) }
    var rememberPassword by remember(account.username, account.hasPassword) {
        mutableStateOf(AccountDefaults.REMEMBER_PASSWORD)
    }
    var loading by remember { mutableStateOf(false) }
    // 校验挂在密码框上；地址没配属于配置问题，弹一次提示。
    var passwordError by remember { mutableStateOf<String?>(null) }

    if (account.loggedIn) {
        LoggedInAccountCard(
            title = "教务助手账号",
            name = account.displayName,
            onSignOut = {
                if (grabUrl.isNotBlank()) {
                    CookieUtils.clearFor(ApiClient.normalizeBaseUrl(grabUrl))
                }
                store.signOut("grab", clearPassword = false)
                notify("已退出教务助手")
                onSignedOut()
            },
            modifier = modifier,
        )
        return
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (showTitle) {
                Text(
                    text = "登录教务助手",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "登录后，课表、成绩、考试和选课都从教务助手取。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("教务助手账号") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = password,
                onValueChange = {
                    password = it
                    if (it.isNotBlank()) passwordError = null
                },
                label = { Text("密码") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                isError = passwordError != null,
                supportingText = passwordError?.let { error -> { Text(error) } },
                visualTransformation = if (passwordVisible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            imageVector = if (passwordVisible) {
                                Icons.Outlined.VisibilityOff
                            } else {
                                Icons.Outlined.Visibility
                            },
                            contentDescription = if (passwordVisible) "隐藏密码" else "显示密码",
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = rememberPassword, onCheckedChange = { rememberPassword = it })
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "记住密码",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Button(
                onClick = {
                    val user = username.trim()
                    when {
                        user.isBlank() || password.isBlank() -> passwordError = "请输入账号和密码"

                        grabUrl.isBlank() -> notify("还没配置教务助手地址")

                        else -> {
                            passwordError = null
                            loading = true
                            scope.launch {
                                val result = ApiClient.login(grabUrl, user, password)
                                loading = false
                                notify(result.message)
                                if (result.success) {
                                    val base = ApiClient.normalizeBaseUrl(grabUrl)
                                    result.cookie?.let { CookieUtils.inject(base, it) }
                                    if (rememberPassword) {
                                        store.markLoggedIn(
                                            serviceId = "grab",
                                            username = user,
                                            password = password,
                                        )
                                    } else {
                                        store.forgetPassword("grab")
                                        store.markLoggedIn(serviceId = "grab", username = user)
                                    }
                                    notify("登录成功")
                                    onLoggedIn()
                                }
                            }
                        }
                    }
                },
                enabled = !loading,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (loading) {
                    InlineLoading(color = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(8.dp))
                }
                Text("登录教务助手")
            }
        }
    }
}