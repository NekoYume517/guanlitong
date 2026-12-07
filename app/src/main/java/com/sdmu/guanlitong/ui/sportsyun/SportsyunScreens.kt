package com.sdmu.guanlitong.ui.sportsyun

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.sportsyun.SportsyunCurrent
import com.sdmu.guanlitong.data.sportsyun.SportsyunHistoryRecord
import com.sdmu.guanlitong.data.sportsyun.SportsyunRepository
import com.sdmu.guanlitong.data.sportsyun.SportsyunScore
import com.sdmu.guanlitong.data.sportsyun.SportsyunStandardTable
import com.sdmu.guanlitong.data.sportsyun.SportsyunStandards
import com.sdmu.guanlitong.ui.components.CenteredLoading
import com.sdmu.guanlitong.ui.components.InlineLoading
import com.sdmu.guanlitong.ui.components.TransientFeedbackState
import com.sdmu.guanlitong.ui.components.connectSnackbar
import com.sdmu.guanlitong.ui.components.rememberFeedbackSnackbarHostState
import com.sdmu.guanlitong.ui.components.rememberTransientFeedbackState
import androidx.compose.material3.SnackbarHost
import com.sdmu.guanlitong.ui.components.LoginRequired
import com.sdmu.guanlitong.ui.components.TabGroup
import com.sdmu.guanlitong.data.sportsyun.sportsyunMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SportsyunScaffold(
    title: String,
    onBack: () -> Unit,
    onRefresh: (() -> Unit)? = null,
    /** 用应用内浏览器打开体测官网（会带上当前登录会话）。 */
    onOpenWeb: (() -> Unit)? = null,
    /** 页面要弹操作反馈时传入；不传则没有底部提示条。 */
    snackbarHost: (@Composable () -> Unit)? = null,
    /** 是否使用随滚动收起的大标题；密码 WebView 页保持固定小标题栏。 */
    collapsingTitle: Boolean = true,
    content: @Composable (PaddingValues) -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = if (collapsingTitle) {
            Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
        } else {
            Modifier
        },
        snackbarHost = { snackbarHost?.invoke() },
        topBar = {
            if (collapsingTitle) {
                LargeFlexibleTopAppBar(
                    title = { Text(title) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                        }
                    },
                    actions = {
                        if (onOpenWeb != null) {
                            IconButton(onClick = onOpenWeb) {
                                Icon(Icons.Outlined.Language, contentDescription = "在应用内浏览器打开")
                            }
                        }
                        if (onRefresh != null) {
                            IconButton(onClick = onRefresh) {
                                Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                            }
                        }
                    },
                    scrollBehavior = scrollBehavior,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                )
            } else {
                TopAppBar(
                    title = { Text(title) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                        }
                    },
                    actions = {
                        if (onOpenWeb != null) {
                            IconButton(onClick = onOpenWeb) {
                                Icon(Icons.Outlined.Language, contentDescription = "在应用内浏览器打开")
                            }
                        }
                        if (onRefresh != null) {
                            IconButton(onClick = onRefresh) {
                                Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                            }
                        }
                    },
                )
            }
        },
        content = content,
    )
}

private data class LoadState<T>(val data: T? = null, val loading: Boolean = true, val error: String? = null)

@Composable
private fun <T> SportsyunDataScreen(
    title: String,
    repo: SportsyunRepository,
    onBack: () -> Unit,
    onLogin: () -> Unit,
    onChangePassword: () -> Unit,
    onOpenWeb: (() -> Unit)? = null,
    loader: suspend SportsyunRepository.() -> T,
    content: @Composable (T) -> Unit,
) {
    val authState by repo.authState.collectAsState()
    // 刚登录完就进页面时，仓库单例可能还拿着旧账号快照。
    LaunchedEffect(Unit) { repo.refreshAccount() }
    val loggedIn by repo.loggedIn.collectAsState()
    val passwordRequired by repo.needsInitialPasswordChange.collectAsState()
    var state by remember(title) { mutableStateOf(LoadState<T>()) }
    var tick by remember { mutableIntStateOf(0) }
    var password by remember { mutableStateOf("") }
    var rememberPassword by remember { mutableStateOf(true) }
    var loginBusy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(tick, authState.ready, loggedIn, passwordRequired) {
        if (loggedIn && !passwordRequired) {
            state = state.copy(loading = state.data == null, error = null)
            try {
                state = LoadState(data = repo.loader(), loading = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                state = state.copy(loading = false, error = e.sportsyunMessage())
            }
        }
    }

    SportsyunScaffold(title, onBack, onRefresh = { tick++ }, onOpenWeb = onOpenWeb) { padding ->
        when {
            passwordRequired -> SportsyunGate(padding, "请先修改初始密码，再查询体测数据。", "修改密码", onChangePassword)
            !loggedIn -> LoginRequired(
                onLogin = onLogin,
                modifier = Modifier.padding(padding),
                serviceId = "sportsyun",
            )
            state.loading && state.data == null -> CenteredLoading(
                Modifier.fillMaxSize().padding(padding),
                "正在读取体测数据…",
            )
            state.data != null -> Column(Modifier.fillMaxSize().padding(padding).fillMaxWidth()) {
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp)) }
                content(state.data!!)
            }
            else -> SportsyunGate(padding, state.error ?: "体测数据没有加载成功", "重试", { tick++ }) {
                if (repo.savedPassword == null) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("密码") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("记住密码", Modifier.weight(1f))
                        androidx.compose.material3.Switch(checked = rememberPassword, onCheckedChange = { rememberPassword = it })
                    }
                    Button(
                        enabled = !loginBusy && password.isNotBlank(),
                        onClick = {
                            val account = repo.account
                            scope.launch {
                                loginBusy = true
                                try {
                                    repo.login(account.username, password, rememberPassword)
                                    repo.markLoggedIn(password, rememberPassword)
                                    tick++
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Throwable) {
                                    state = state.copy(error = e.sportsyunMessage())
                                } finally {
                                    loginBusy = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (loginBusy) InlineLoading(color = MaterialTheme.colorScheme.onPrimary)
                        else Text("重新登录")
                    }
                }
                TextButton(onClick = onLogin, modifier = Modifier.fillMaxWidth()) { Text("管理体测账号") }
            }
        }
    }
}

@Composable
private fun SportsyunGate(
    padding: PaddingValues,
    message: String,
    action: String,
    onAction: () -> Unit,
    extra: @Composable () -> Unit = {},
) {
    Column(
        Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onAction, modifier = Modifier.fillMaxWidth()) { Text(action) }
        Spacer(Modifier.height(12.dp))
        extra()
    }
}

@Composable
fun SportsyunCurrentScreen(repo: SportsyunRepository, onBack: () -> Unit, onLogin: () -> Unit, onChangePassword: () -> Unit, onOpenWeb: (() -> Unit)? = null) {
    SportsyunDataScreen("当前体测", repo, onBack, onLogin, onChangePassword, onOpenWeb, SportsyunRepository::current) { data ->
        SportsyunCurrentContent(data)
    }
}

@Composable
private fun SportsyunCurrentContent(data: SportsyunCurrent) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { SportsyunTotal(data.totalScore, data.grade, data.bonus, data.deduction) }
        items(data.items) { item -> SportsyunScoreCard(item) }
    }
}

@Composable
private fun SportsyunTotal(total: String, grade: String, bonus: String, deduction: String) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("体测总成绩", style = MaterialTheme.typography.labelLarge)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(total, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(12.dp))
                Text(grade, style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(8.dp))
            Text("加分 $bonus　减分 $deduction", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun SportsyunScoreCard(item: SportsyunScore) {
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(item.level, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            }
            Row {
                Text("测试成绩 ${item.result}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text("分数 ${item.score}", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
fun SportsyunHistoryScreen(repo: SportsyunRepository, onBack: () -> Unit, onLogin: () -> Unit, onChangePassword: () -> Unit, onOpenWeb: (() -> Unit)? = null) {
    SportsyunDataScreen("历年体测", repo, onBack, onLogin, onChangePassword, onOpenWeb, SportsyunRepository::history) { records ->
        if (records.isEmpty()) {
            Text("还没有历年体测记录", Modifier.padding(24.dp))
        } else {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(records) { record: SportsyunHistoryRecord ->
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(record.academicYear, style = MaterialTheme.typography.titleLarge)
                                Text("学年", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(record.totalScore, style = MaterialTheme.typography.headlineMedium)
                            Spacer(Modifier.width(16.dp))
                            Text(record.grade, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SportsyunPrescriptionScreen(repo: SportsyunRepository, onBack: () -> Unit, onLogin: () -> Unit, onChangePassword: () -> Unit, onOpenWeb: (() -> Unit)? = null) {
    SportsyunDataScreen("运动处方", repo, onBack, onLogin, onChangePassword, onOpenWeb, SportsyunRepository::prescription) { data ->
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { SportsyunTotal(data.totalScore, "检测报告", data.bonus, data.deduction) }
            item { Text("测试成绩与得分", style = MaterialTheme.typography.titleMedium) }
            items(data.metrics) { SportsyunScoreCard(it) }
            if (data.diagnosis.isNotBlank()) {
                item { SportsyunTextSection("健康诊断", data.diagnosis) }
            }
            items(data.exercises) { (category, advice) -> SportsyunTextSection(category, advice) }
        }
    }
}

@Composable
private fun SportsyunTextSection(title: String, body: String) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun SportsyunStandardsScreen(repo: SportsyunRepository, onBack: () -> Unit, onLogin: () -> Unit, onChangePassword: () -> Unit, onOpenWeb: (() -> Unit)? = null) {
    SportsyunDataScreen("评分标准", repo, onBack, onLogin, onChangePassword, onOpenWeb, SportsyunRepository::standards) { data ->
        SportsyunStandardsContent(data)
    }
}

@Composable
private fun SportsyunStandardsContent(data: SportsyunStandards) {
    var section by remember { mutableIntStateOf(0) }
    var grade by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TabGroup(
            labels = listOf("男生", "女生", "BMI", "加分"),
            selectedIndex = section,
            onSelect = { section = it },
        )
        when (section) {
            0, 1 -> {
                val table = if (section == 0) data.male else data.female
                TabGroup(
                    labels = listOf("大一 / 大二", "大三 / 大四"),
                    selectedIndex = grade,
                    onSelect = { grade = it },
                )
                Text("网页未注明计量单位，原始数值如下。", style = MaterialTheme.typography.bodySmall)
                table.metrics.mapIndexedNotNull { index, metric ->
                    if (index % 2 == grade) metric.substringBefore(" （") to index else null
                }.forEach { (name, index) ->
                    SportsyunStandardMetric(name, table, index)
                }
                if (table.weights.isNotEmpty()) {
                    SportsyunTextSection("指标权重", table.weights.joinToString("\n") { "${it.first} ${it.second}%" })
                }
            }
            2 -> SportsyunSimpleGrid(data.bmi.rows)
            else -> SportsyunSimpleGrid(data.bonus.rows)
        }
    }
}

@Composable
private fun SportsyunStandardMetric(name: String, table: SportsyunStandardTable, metricIndex: Int) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium)
            table.entries.forEach { entry ->
                Row {
                    Text("${entry.score} 分", Modifier.width(62.dp))
                    Text(entry.level, Modifier.width(60.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(entry.values.getOrElse(metricIndex) { "—" })
                }
            }
        }
    }
}

@Composable
private fun SportsyunSimpleGrid(rows: List<List<String>>) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEach { row -> Text(row.joinToString("　"), style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
fun SportsyunPasswordHelpDialog(onOpenPassword: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("先修改初始密码") },
        text = { Text("初始密码与学号相同，修改后才能查询体测数据。") },
        confirmButton = { Button(onClick = onOpenPassword) { Text("去修改密码") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
fun SportsyunPasswordScreen(repo: SportsyunRepository, onBack: () -> Unit, onRelogin: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val webSession = repo.webSession
    val hasSession = repo.hasSession
    // 有会话时直接弹出原生改密；没有会话才退回网页登录改密。
    var dialogOpen by remember(hasSession) { mutableStateOf(hasSession) }
    var loggingIn by remember { mutableStateOf(false) }
    // 改密后自动登录的结果是一次性提示，走底部提示条。
    val feedback = rememberTransientFeedbackState()
    val snackbar = rememberFeedbackSnackbarHostState()
    feedback.connectSnackbar(snackbar)

    // 改密确认成功后，直接用新密码自动登录；失败留在本页提示，不显示假成功。
    fun loginWithNewPassword(newPlain: String, remember: Boolean) {
        val user = repo.account.username
        if (user.isBlank()) {
            feedback.show("密码已修改，请重新登录")
            return
        }
        scope.launch {
            loggingIn = true
            try {
                repo.loginAfterPasswordChange(user, newPlain, remember)
                Toast.makeText(context, "密码已修改，已用新密码登录", Toast.LENGTH_LONG).show()
                onBack()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                feedback.show("密码已修改，请用新密码登录：${e.sportsyunMessage()}")
            } finally {
                loggingIn = false
            }
        }
    }

    if (dialogOpen && hasSession) {
        SportsyunPasswordResetDialog(
            initialOldPassword = repo.savedPassword.orEmpty(),
            onSubmit = { old, new -> repo.changePassword(old, new) },
            onDismiss = { dialogOpen = false },
            onChanged = { newPlain, remember ->
                dialogOpen = false
                loginWithNewPassword(newPlain, remember)
            },
        )
    }

    SportsyunScaffold(
        "修改体测密码",
        onBack,
        snackbarHost = { SnackbarHost(snackbar) },
        collapsingTitle = false,
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (hasSession) {
                Text("在应用内直接修改体测密码。修改成功后会自动用新密码登录。")
                Button(onClick = { dialogOpen = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("修改密码")
                }
            } else {
                Text("当前没有可用的体测会话，请在体测网页登录后修改密码。")
                SportsyunPasswordWebView(session = webSession, modifier = Modifier.fillMaxWidth().weight(1f, fill = false).height(560.dp))
                Text("完成网页操作后，使用新密码重新登录。", style = MaterialTheme.typography.bodySmall)
                Button(onClick = onRelogin, modifier = Modifier.fillMaxWidth()) {
                    Text("我已完成，重新登录")
                }
            }
            if (loggingIn) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    InlineLoading()
                    Text("正在用新密码登录…", style = MaterialTheme.typography.bodySmall)
                }
            }
            Text("此操作会清除旧密码和登录状态。", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("取消") }
        }
    }
}
