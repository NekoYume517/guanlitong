package com.sdmu.guanlitong.ui.account

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** 体测独立登录，绝不落到通用抢课助手 ApiClient。 */
@Composable
fun SportsyunAccountSection(
    account: Account,
    store: AccountStore,
    onChangePassword: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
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
    var error by remember { mutableStateOf<String?>(null) }
    var showPasswordHelp by remember { mutableStateOf(false) }
    val passwordRequired by repo.needsInitialPasswordChange.collectAsState()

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
                    error = null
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
            onValueChange = { password = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("密码") },
            singleLine = true,
            enabled = !loading,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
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
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (passwordRequired) {
            Text(
                "初始密码需要先修改。请在体测网页完成改密后重新登录。",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
            Button(onClick = onChangePassword, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
                Text("前往网页修改密码")
            }
        }
        Button(
            enabled = !loading,
            onClick = {
                val user = username.trim()
                val pwd = password
                when {
                    user.isBlank() || pwd.isBlank() -> error = "请输入学号和密码"
                    user == pwd -> {
                        repo.markInitialPasswordRequired()
                        store.signOut(SPORTSYUN_SERVICE_ID, clearPassword = false)
                        onChangePassword()
                    }
                    else -> scope.launch {
                        loading = true
                        error = null
                        try {
                            repo.login(user, pwd, rememberPassword)
                            store.markLoggedIn(
                                serviceId = SPORTSYUN_SERVICE_ID,
                                username = user,
                                password = if (rememberPassword) pwd else null,
                            )
                            repo.refreshAccount()
                            if (!rememberPassword) repo.forgetPassword()
                            Toast.makeText(context, "登录成功", Toast.LENGTH_SHORT).show()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            error = e.sportsyunMessage()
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
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (loading) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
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
