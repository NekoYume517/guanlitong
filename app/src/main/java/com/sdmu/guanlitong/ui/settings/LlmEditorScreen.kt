package com.sdmu.guanlitong.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.llm.DeepSeekAccountApi
import com.sdmu.guanlitong.data.llm.DeepSeekAccountStore
import com.sdmu.guanlitong.data.llm.DeepSeekAccountUpsertResult
import com.sdmu.guanlitong.data.llm.DeepSeekResult
import com.sdmu.guanlitong.data.llm.LlmApiFormat
import com.sdmu.guanlitong.data.llm.LlmBalance
import com.sdmu.guanlitong.data.llm.LlmBalanceApi
import com.sdmu.guanlitong.data.llm.LlmBalanceResult
import com.sdmu.guanlitong.data.llm.LlmConfig
import com.sdmu.guanlitong.data.llm.LlmConfigPolicy
import com.sdmu.guanlitong.data.llm.LlmConfigStore
import com.sdmu.guanlitong.data.llm.LlmCredentialKind
import com.sdmu.guanlitong.data.llm.LlmFieldErrors
import com.sdmu.guanlitong.data.llm.LlmModelCatalog
import com.sdmu.guanlitong.data.llm.LlmModelInfo
import com.sdmu.guanlitong.data.llm.LlmModelsApi
import com.sdmu.guanlitong.data.llm.LlmModelsResult
import com.sdmu.guanlitong.data.llm.LlmProvider
import com.sdmu.guanlitong.data.llm.LlmProviders
import com.sdmu.guanlitong.data.llm.OpenCodeUsage
import com.sdmu.guanlitong.data.llm.OpenCodeUsageApi
import com.sdmu.guanlitong.data.llm.OpenCodeUsageMeter
import com.sdmu.guanlitong.data.llm.OpenCodeUsageResult
import com.sdmu.guanlitong.data.llm.formatMoney
import com.sdmu.guanlitong.data.llm.headersToText
import com.sdmu.guanlitong.data.llm.newOpenCodeSessionId
import com.sdmu.guanlitong.data.llm.openCodeHeaders
import com.sdmu.guanlitong.data.llm.parseHeaders
import com.sdmu.guanlitong.data.llm.sanitizeHeaders
import com.sdmu.guanlitong.ui.components.InlineLoading
import com.sdmu.guanlitong.ui.components.TabGroup
import com.sdmu.guanlitong.ui.navigation.Routes
import com.sdmu.guanlitong.ui.page.PageActivity
import kotlinx.coroutines.launch
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 大模型配置的全屏添加/编辑页。由 [LlmSettingsScreen] 通过 PageActivity 打开：
 * `configId == null` 为添加，否则按 id 读取已有配置进行编辑。
 *
 * 添加顺序按「先填 Key 再拉模型」：地址与密钥 → API 格式 → 获取模型 → 模型字段。
 * 模型仍可手动输入；从厂商列表选中后才回填上下文与图片支持，不凭型号瞎猜。
 *
 * 系统返回交给 PageActivity 原生处理，本页不自行拦截返回。
 * 密钥只经 [LlmConfigStore] 加密落盘，界面从不回显明文。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LlmEditorScreen(
    configId: String?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val store = remember(context) { LlmConfigStore(context) }
    val accountStore = remember(context) { DeepSeekAccountStore(context) }
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var accountLoggedIn by remember { mutableStateOf(false) }
    var accountLabel by remember { mutableStateOf("") }
    var accountError by remember { mutableStateOf<String?>(null) }

    fun refreshAccountState() {
        val user = accountStore.user()
        accountLoggedIn = accountStore.token() != null
        accountLabel = listOfNotNull(
            user?.name?.trim()?.takeIf { it.isNotEmpty() },
            user?.maskedContact?.takeIf { it.isNotBlank() },
        ).joinToString(" ").ifBlank { "DeepSeek 官方账号" }
    }

    LaunchedEffect(Unit) { refreshAccountState() }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshAccountState()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val editing = remember(configId) {
        configId?.let { id -> store.load().firstOrNull { it.id == id }?.toConfig() }
    }

    // 配置可能已被删除或链接失效：给出明确提示，不崩溃也不展示空表单。
    if (configId != null && editing == null) {
        MissingConfigPane(onBack = onBack, modifier = modifier)
        return
    }

    val editingProvider = editing?.let { LlmProviders.byId(it.providerId) }
    var selectedProvider by remember {
        mutableStateOf(if (editing == null) LlmProviders.deepSeek else editingProvider)
    }
    var presetModel by remember {
        mutableStateOf(
            if (editing != null && editingProvider != null) editing.model
            else LlmProviders.deepSeek.defaultModel,
        )
    }
    var nameInput by remember {
        mutableStateOf(
            editing?.name?.takeIf { it.isNotBlank() }
                ?: editing?.displayName
                ?: LlmProviders.deepSeek.displayName,
        )
    }
    var customBaseUrl by remember {
        mutableStateOf(if (editing != null && editingProvider == null) editing.baseUrl else "")
    }
    var customModel by remember {
        mutableStateOf(if (editing != null && editingProvider == null) editing.model else "")
    }
    var apiKey by remember { mutableStateOf("") }
    var keyVisible by remember { mutableStateOf(false) }
    var apiFormat by remember { mutableStateOf(editing?.apiFormat ?: LlmApiFormat.AUTO) }
    var supportsVision by remember { mutableStateOf(editing?.supportsVision ?: false) }
    var disableReasoning by remember { mutableStateOf(editing?.disableReasoning ?: false) }
    var models by remember { mutableStateOf<List<LlmModelInfo>>(emptyList()) }
    var fetching by remember { mutableStateOf(false) }
    var fetchError by remember { mutableStateOf<String?>(null) }
    // 失败才用红色；「请求成功但没有模型」只是说明，不算失败。
    var fetchFailed by remember { mutableStateOf(false) }
    var modelMenuOpen by remember { mutableStateOf(false) }
    var balance by remember { mutableStateOf<LlmBalance?>(null) }
    var openCodeUsage by remember { mutableStateOf<OpenCodeUsage?>(null) }
    var balanceError by remember { mutableStateOf<String?>(null) }
    var balanceLoading by remember { mutableStateOf(false) }
    var errors by remember { mutableStateOf(LlmFieldErrors()) }
    var storageError by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var headersText by remember {
        val saved = headersToText(editing?.headers.orEmpty())
        mutableStateOf(
            saved.ifBlank {
                if (editingProvider?.id == LlmProviders.OPENCODE_GO_ID) {
                    headersToText(openCodeHeaders(newOpenCodeSessionId()))
                } else {
                    ""
                }
            },
        )
    }
    var headersExpanded by remember { mutableStateOf(false) }
    var headersError by remember { mutableStateOf<String?>(null) }

    // 编辑页留空密钥时，用已保存的密钥去拉模型；明文只在内存里用一次，不展示。
    val storedKey = remember(editing?.id) {
        editing?.id?.let { store.apiKeyOf(it) }.orEmpty()
    }

    val isAccountConfig = editing?.credentialKind == LlmCredentialKind.DEEPSEEK_ACCOUNT ||
        selectedProvider?.id == LlmProviders.DEEPSEEK_ACCOUNT_ID
    val editingAccount = editing?.takeIf { it.isDeepSeekAccount }
    val editingAccountToken = remember(editingAccount?.id) {
        editingAccount?.id?.let { store.apiKeyOf(it) }
    }
    val accountPresetLoggedIn = if (editingAccount != null) {
        !editingAccountToken.isNullOrBlank()
    } else {
        accountLoggedIn
    }
    val accountPresetLabel = editingAccount?.name?.takeIf { it.isNotBlank() }
        ?: accountLabel
    val custom = selectedProvider == null
    val fallbackName = when {
        custom -> "自定义厂商"
        selectedProvider?.id == LlmProviders.DEEPSEEK_ACCOUNT_ID -> "DeepSeek 官方账号"
        else -> selectedProvider!!.displayName
    }
    val name = nameInput.trim().ifBlank { fallbackName }
    val baseUrl = if (custom) customBaseUrl else selectedProvider!!.baseUrl
    val model = if (custom) customModel else presetModel
    // 上下文统一 128K，旧配置没有存值也按这个显示。
    val contextLabel = LlmModelCatalog.contextShort(LlmModelCatalog.DEFAULT_CONTEXT_WINDOW)
        ?.let { "上下文 $it" }
        ?: "上下文未知"
    val visionLabel = if (supportsVision) "支持图片" else "不支持图片"
    val apiKeyPlaceholder = when {
        editing?.hasApiKey == true -> "留空则不更换"
        selectedProvider?.id == LlmProviders.OPENCODE_GO_ID -> "oc_sk_..."
        else -> "粘贴密钥"
    }
    // 余额接口目前只有 DeepSeek 提供；自定义厂商填 DeepSeek 地址时同样适用。
    val isDeepSeek = selectedProvider?.id == LlmProviders.DEEPSEEK_ID ||
        baseUrl.contains("deepseek", ignoreCase = true)
    // OpenCode Go 的余额入口改为限额查询：预设或自定义地址命中 opencode.ai 都适用。
    val isOpenCode = selectedProvider?.id == LlmProviders.OPENCODE_GO_ID ||
        OpenCodeUsageApi.isOpenCodeBaseUrl(baseUrl)

    fun selectProvider(provider: LlmProvider?) {
        selectedProvider = provider
        // 切回预设时恢复预设默认模型；自定义草稿只在自定义模式里使用，不会串进预设。
        if (provider != null) presetModel = provider.defaultModel
        nameInput = when {
            provider == null -> ""
            provider.id == LlmProviders.DEEPSEEK_ACCOUNT_ID -> "DeepSeek 官方账号"
            else -> provider.displayName
        }
        apiFormat = LlmProviders.defaultApiFormat(provider?.id)
        supportsVision = provider?.id == LlmProviders.DEEPSEEK_ACCOUNT_ID
        if (provider?.id == LlmProviders.OPENCODE_GO_ID && headersText.isBlank()) {
            // 选中 OpenCode Go 时预填稳定 session 头，之后随配置保存，可手动修改/删除。
            headersText = headersToText(openCodeHeaders(newOpenCodeSessionId()))
        }
        models = emptyList()
        fetchError = null
        fetchFailed = false
        accountError = null
        modelMenuOpen = false
        balance = null
        openCodeUsage = null
        balanceError = null
    }

    fun applyModel(info: LlmModelInfo) {
        if (custom) customModel = info.id else presetModel = info.id
        supportsVision = info.supportsVision
        modelMenuOpen = false
    }

    fun officialToken(): String? = editingAccountToken ?: accountStore.token()

    fun fetchModels() {
        if (fetching) return
        val token = if (isAccountConfig) officialToken() else null
        if (isAccountConfig && token.isNullOrBlank()) {
            fetchError = "请先登录 DeepSeek 官方账号"
            fetchFailed = true
            return
        }
        val key = apiKey.trim().ifBlank { storedKey }
        if (baseUrl.isBlank()) {
            fetchError = "请先填写 Base URL"
            fetchFailed = true
            return
        }
        if (!isAccountConfig && key.isBlank()) {
            fetchError = "请先填写 API Key"
            fetchFailed = true
            return
        }
        fetchError = null
        fetchFailed = false
        fetching = true
        scope.launch {
            // 官方账号配置用 x-dsh-auth-token 调 /models，不能带 Bearer Key。
            when (val result = LlmModelsApi.fetch(
                baseUrl = baseUrl,
                apiKey = if (isAccountConfig) "" else key,
                format = apiFormat,
                authToken = token,
                headers = sanitizeHeaders(parseHeaders(headersText).headers),
            )) {
                is LlmModelsResult.Success -> {
                    models = result.models
                    // AUTO 只在这里落地：探测成功后才把表单的自动探测换成具体格式。
                    if (apiFormat == LlmApiFormat.AUTO) apiFormat = result.resolvedFormat
                    if (result.models.isEmpty()) {
                        fetchError = "请求成功，但没有返回模型"
                        fetchFailed = false
                    } else {
                        fetchError = null
                        fetchFailed = false
                        modelMenuOpen = true
                    }
                }
                is LlmModelsResult.Failure -> {
                    fetchError = result.message
                    fetchFailed = true
                }
            }
            fetching = false
        }
    }

    fun queryBalance() {
        if (balanceLoading) return
        if (isAccountConfig) {
            val token = officialToken()
            if (token.isNullOrBlank()) {
                balanceError = "请先登录 DeepSeek 官方账号"
                return
            }
            balanceError = null
            balanceLoading = true
            scope.launch {
                when (val result = DeepSeekAccountApi.balance(token)) {
                    is DeepSeekResult.Success -> {
                        val normal = result.value.preferredNormal()
                        val bonus = result.value.preferredBonus()
                        balance = normal?.let {
                            LlmBalance(
                                currency = it.currency,
                                total = it.balance,
                                granted = bonus?.balance.orEmpty(),
                                toppedUp = "",
                                isAvailable = true,
                            )
                        }
                        balanceError = if (balance == null) "没有返回余额信息" else null
                    }
                    is DeepSeekResult.Failure -> {
                        balance = null
                        balanceError = result.message
                        if (result.authInvalid) {
                            accountStore.clear()
                            accountLoggedIn = false
                            accountLabel = ""
                        }
                    }
                }
                balanceLoading = false
            }
            return
        }

        val key = apiKey.trim().ifBlank { storedKey }
        if (isOpenCode) {
            if (key.isBlank()) {
                balanceError = "请先填写 API Key"
                return
            }
            balanceError = null
            balanceLoading = true
            scope.launch {
                when (val result = OpenCodeUsageApi.query(baseUrl, key)) {
                    is OpenCodeUsageResult.Success -> {
                        openCodeUsage = result.usage
                        balanceError = null
                    }
                    is OpenCodeUsageResult.Failure -> {
                        openCodeUsage = null
                        balanceError = result.message
                    }
                }
                balanceLoading = false
            }
            return
        }

        if (key.isBlank()) {
            balanceError = "请先填写 API Key"
            return
        }
        balanceError = null
        balanceLoading = true
        scope.launch {
            when (val result = LlmBalanceApi.query(baseUrl, key)) {
                is LlmBalanceResult.Success -> {
                    balance = result.balance
                    balanceError = null
                }
                is LlmBalanceResult.Failure -> {
                    balance = null
                    balanceError = result.message
                }
            }
            balanceLoading = false
        }
    }

    // 官方账号配置进入编辑器时自动查一次余额，避免手动查询前显示「未查询 + 401」。
    LaunchedEffect(isAccountConfig, editing?.id) {
        if (isAccountConfig && editing != null && balance == null) {
            queryBalance()
        }
    }

    fun submit() {
        val parsedHeaders = parseHeaders(headersText)
        if (parsedHeaders.error != null) {
            headersError = parsedHeaders.error
            headersExpanded = true
            return
        }
        headersError = null
        val customHeaders = sanitizeHeaders(parsedHeaders.headers)

        val result = LlmConfigPolicy.validate(
            custom = custom,
            name = name,
            baseUrl = baseUrl,
            model = model,
            apiKey = apiKey,
            requireApiKey = editing == null && !isAccountConfig,
        )
        errors = result
        storageError = false
        accountError = null
        if (result.hasError) return

        if (isAccountConfig) {
            // 官方账号预设不走普通 add/update 的空 Key 路径，统一 upsert 唯一账号配置。
            val token = officialToken()
            if (token.isNullOrBlank()) {
                accountError = "请先登录 DeepSeek 官方账号"
                return
            }
            val user = accountStore.user()
            val accountId = editingAccount?.accountId ?: user?.id
            val displayName = name
            when (
                store.upsertDeepSeekAccount(
                    token = token,
                    displayName = displayName,
                    model = model,
                    accountId = accountId,
                    headers = customHeaders,
                    disableReasoning = disableReasoning,
                )
            ) {
                DeepSeekAccountUpsertResult.FULL -> {
                    accountError = "模型配置已满，无法写入官方账号配置"
                    return
                }
                DeepSeekAccountUpsertResult.ENCRYPTION_FAILED -> {
                    accountError = "本机安全存储不可用，配置未能保存"
                    return
                }
                DeepSeekAccountUpsertResult.CREATED,
                DeepSeekAccountUpsertResult.UPDATED,
                -> onBack()
            }
            return
        }

        val providerId = selectedProvider?.id ?: LlmProviders.CUSTOM_ID
        val resolvedName = name
        val resolvedUrl = if (custom) {
            LlmConfigPolicy.normalizeBaseUrl(customBaseUrl)
        } else {
            selectedProvider!!.baseUrl
        }
        val saved = if (editing != null) {
            store.update(
                id = editing.id,
                providerId = providerId,
                name = resolvedName,
                baseUrl = resolvedUrl,
                model = model,
                apiKey = apiKey.takeIf { it.isNotBlank() },
                apiFormat = apiFormat,
                contextWindow = LlmModelCatalog.DEFAULT_CONTEXT_WINDOW,
                supportsVision = supportsVision,
                disableReasoning = disableReasoning,
                credentialKind = editing.credentialKind,
                headers = customHeaders,
            )
        } else {
            store.add(
                providerId = providerId,
                name = resolvedName,
                baseUrl = resolvedUrl,
                model = model,
                apiKey = apiKey,
                apiFormat = apiFormat,
                contextWindow = LlmModelCatalog.DEFAULT_CONTEXT_WINDOW,
                supportsVision = supportsVision,
                disableReasoning = disableReasoning,
                credentialKind = LlmCredentialKind.API_KEY,
                headers = customHeaders,
            ) != null
        }
        // 失败留在本页就地提示；成功由调用方关闭 Activity 回列表。
        if (saved) onBack() else storageError = true
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(if (editing == null) "添加模型" else "编辑配置") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                if (editing == null) {
                    ProviderChoices(selected = selectedProvider, onSelect = ::selectProvider)
                } else {
                    EditorHeader(config = editing)
                }
            }

            item {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("名称") },
                    placeholder = { Text(fallbackName) },
                    singleLine = true,
                    isError = errors.name != null,
                    supportingText = errors.name?.let { { Text(it) } },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (custom) {
                item {
                    OutlinedTextField(
                        value = customBaseUrl,
                        onValueChange = { customBaseUrl = it },
                        label = { Text("Base URL") },
                        placeholder = { Text("https://api.example.com/v1") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        isError = errors.baseUrl != null,
                        supportingText = errors.baseUrl?.let { { Text(it) } },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else if (!isAccountConfig) {
                item {
                    Text(
                        text = "地址 ${selectedProvider!!.baseUrl}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }

            if (isAccountConfig) {
                item {
                    Column(
                        modifier = Modifier.padding(horizontal = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = if (accountPresetLoggedIn) {
                                "已登录：$accountPresetLabel"
                            } else {
                                "使用 DeepSeek 官方账号授权"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(
                            onClick = { PageActivity.start(context, Routes.deepSeekLogin()) },
                        ) {
                            Text(if (accountPresetLoggedIn) "登录其他账号" else "登录 DeepSeek")
                        }
                        accountError?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }

            if (!isAccountConfig) {
                item {
                    OutlinedTextField(
                        value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API Key") },
                    placeholder = { Text(apiKeyPlaceholder) },
                    singleLine = true,
                    visualTransformation = if (keyVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { keyVisible = !keyVisible }) {
                            Icon(
                                imageVector = if (keyVisible) {
                                    Icons.Outlined.VisibilityOff
                                } else {
                                    Icons.Outlined.Visibility
                                },
                                contentDescription = if (keyVisible) "隐藏密钥" else "显示密钥",
                            )
                        }
                    },
                    isError = errors.apiKey != null,
                    supportingText = errors.apiKey?.let { { Text(it) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "API 格式",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    TabGroup(
                        labels = LlmApiFormat.entries.map { it.displayName },
                        selectedIndex = LlmApiFormat.entries.indexOf(apiFormat),
                        onSelect = {
                            apiFormat = LlmApiFormat.entries[it]
                            fetchError = null
                            fetchFailed = false
                        },
                        scrollable = true,
                    )
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = ::fetchModels,
                        enabled = !fetching,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (fetching) {
                            InlineLoading()
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("获取模型")
                    }
                    fetchError?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (fetchFailed) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
            }

            item {
                Box(Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = model,
                        onValueChange = {
                            if (custom) customModel = it else presetModel = it
                            // 手动改成别的模型后，列表项带出的图片能力不再可信。
                            supportsVision = false
                        },
                        label = { Text("模型") },
                        placeholder = { Text(if (custom) "例如 gpt-x" else "例如 deepseek-flash") },
                        singleLine = true,
                        isError = errors.model != null,
                        supportingText = errors.model?.let { { Text(it) } },
                        trailingIcon = {
                            IconButton(
                                onClick = { if (models.isNotEmpty()) modelMenuOpen = true },
                                enabled = models.isNotEmpty(),
                            ) {
                                Icon(Icons.Outlined.ArrowDropDown, contentDescription = "从模型列表选择")
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    DropdownMenu(
                        expanded = modelMenuOpen,
                        onDismissRequest = { modelMenuOpen = false },
                    ) {
                        models.forEach { info ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(
                                            text = info.displayName,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (info.displayName != info.id) {
                                            Text(
                                                text = info.id,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.outline,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                },
                                onClick = { applyModel(info) },
                            )
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "$contextLabel · $visionLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "支持图片",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = supportsVision,
                        onCheckedChange = { supportsVision = it },
                    )
                }
            }

            if (isDeepSeek || isOpenCode) {
                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = if (isOpenCode) "限额" else "余额",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (isOpenCode) {
                                        if (openCodeUsage == null) {
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = "未查询",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                    } else {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = balance?.let { formatBalanceTotal(it) } ?: "未查询",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        balance?.let { current ->
                                            val details = buildList {
                                                formatMoney(current.currency, current.toppedUp)?.let {
                                                    add("充值余额 $it")
                                                }
                                                formatMoney(current.currency, current.granted)?.let {
                                                    add("赠送余额 $it")
                                                }
                                            }
                                            if (details.isNotEmpty()) {
                                                Text(
                                                    text = details.joinToString(" · "),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.outline,
                                                )
                                            }
                                            if (!current.isAvailable) {
                                                Text(
                                                    text = "当前不可用",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.error,
                                                )
                                            }
                                        }
                                    }
                                }
                                OutlinedButton(
                                    onClick = ::queryBalance,
                                    enabled = !balanceLoading,
                                ) {
                                    Text(
                                        when {
                                            balanceLoading -> "查询中…"
                                            isOpenCode -> "查询限额"
                                            else -> "查询余额"
                                        },
                                    )
                                }
                            }
                            if (isOpenCode) {
                                openCodeUsage?.let { usage ->
                                    Column(
                                        modifier = Modifier.padding(top = 4.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        listOfNotNull(
                                            usage.rolling,
                                            usage.weekly,
                                            usage.monthly,
                                        ).forEach { meter ->
                                            OpenCodeMeterRow(meter)
                                        }
                                    }
                                }
                            }
                            balanceError?.let {
                                Text(
                                    text = it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { headersExpanded = !headersExpanded }) {
                        Text(if (headersExpanded) "收起高级设置" else "高级设置")
                    }
                    if (headersExpanded) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "取消思考",
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    text = "不请求思考过程，响应更快",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = disableReasoning,
                                onCheckedChange = { disableReasoning = it },
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        OutlinedTextField(
                            value = headersText,
                            onValueChange = {
                                headersText = it
                                headersError = null
                            },
                            label = { Text("自定义请求头") },
                            placeholder = { Text("每行一个 Header-Name: value\n# 以 # 开头为注释") },
                            minLines = 4,
                            isError = headersError != null,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = "每行一个 Header-Name: value，支持空行与 # 注释。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                        headersError?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }

            if (storageError) {
                item {
                    Text(
                        text = "本机安全存储暂不可用，配置未能保存。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }

            item {
                Button(
                    onClick = ::submit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                ) {
                    Text(if (editing == null) "添加" else "保存")
                }
            }

            if (editing != null) {
                item {
                    TextButton(
                        onClick = { confirmDelete = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("删除这个配置", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    if (confirmDelete && editing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除这个配置？") },
            text = {
                Text(
                    if (editing.isDeepSeekAccount) {
                        "「${editing.displayName}」是 DeepSeek 官方账号配置，删除会同时退出官方账号。"
                    } else {
                        "「${editing.displayName}」的模型名与已保存的密钥都会从本机删除。"
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (editing.isDeepSeekAccount) {
                            accountStore.clearIfAccount(editing.accountId)
                        }
                        store.remove(editing.id)
                        confirmDelete = false
                        onBack()
                    },
                ) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("取消") }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MissingConfigPane(onBack: () -> Unit, modifier: Modifier = Modifier) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("编辑配置") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "配置不存在或已删除",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                )
                TextButton(onClick = onBack) { Text("返回") }
            }
        }
    }
}

/** 供应商选择：单个入口（默认 DeepSeek），点击弹出底部面板切换。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProviderChoices(selected: LlmProvider?, onSelect: (LlmProvider?) -> Unit) {
    var sheetOpen by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    // 选中后先播完收起动画再移除，否则面板会被瞬时销毁；状态回到 Hidden，下次展开才有进入动画。
    val dismissAndSelect: (LlmProvider?) -> Unit = { provider ->
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            if (!sheetState.isVisible) {
                sheetOpen = false
                onSelect(provider)
            }
        }
    }

    Card(
        onClick = { sheetOpen = true },
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ProviderMark(providerMark(selected), size = 34.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "供应商",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = providerTitle(selected),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(Icons.Outlined.ArrowDropDown, contentDescription = "切换供应商")
        }
    }

    if (sheetOpen) {
        ModalBottomSheet(
            onDismissRequest = { sheetOpen = false },
            sheetState = sheetState,
        ) {
            Column(Modifier.padding(bottom = 24.dp)) {
                Text(
                    text = "选择供应商",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                LlmProviders.presets.forEach { provider ->
                    ProviderOptionRow(
                        mark = providerMark(provider),
                        title = providerTitle(provider),
                        selected = selected?.id == provider.id,
                        onClick = { dismissAndSelect(provider) },
                    )
                }
                ProviderOptionRow(
                    mark = "自",
                    title = "自定义厂商",
                    selected = selected == null,
                    onClick = { dismissAndSelect(null) },
                )
            }
        }
    }
}

/** 预设的展示名：官方账号统一叫「DeepSeek 官方账号」。 */
private fun providerTitle(provider: LlmProvider?): String = when {
    provider == null -> "自定义厂商"
    provider.id == LlmProviders.DEEPSEEK_ACCOUNT_ID -> "DeepSeek 官方账号"
    else -> provider.displayName
}

/** 圆形首字母：DeepSeek 系列统一 D，其余取名称首字。 */
private fun providerMark(provider: LlmProvider?): String = when (provider?.id) {
    null -> "自"
    LlmProviders.DEEPSEEK_ID, LlmProviders.DEEPSEEK_ACCOUNT_ID -> "D"
    else -> provider.displayName.take(1).uppercase()
}

@Composable
private fun ProviderOptionRow(
    mark: String,
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProviderMark(mark, size = 40.dp)
        Spacer(Modifier.width(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                imageVector = Icons.Outlined.Check,
                contentDescription = "已选择",
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** OpenCode Go 单个额度窗口：标签 + 百分比 + 进度条 + 本地重置时间。 */
@Composable
private fun OpenCodeMeterRow(meter: OpenCodeUsageMeter) {
    val limited = meter.status.isNotBlank() && !meter.status.equals("ok", ignoreCase = true)
    val accent = if (limited) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = meter.label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = buildString {
                    append(meter.percent).append('%')
                    if (limited) append(" · ").append(meter.status)
                },
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        LinearProgressIndicator(
            progress = { meter.percent / 100f },
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp),
            color = accent,
        )
        openCodeResetLabel(meter.resetsAt)?.let { label ->
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

/** ISO8601 转本地「MM-dd HH:mm 重置」；解析失败返回 null，不显示。 */
private fun openCodeResetLabel(resetsAt: String?): String? {
    val raw = resetsAt?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val instant = runCatching { Instant.parse(raw) }
        .recoverCatching { OffsetDateTime.parse(raw).toInstant() }
        .getOrNull() ?: return null
    val local = instant.atZone(ZoneId.systemDefault())
    return local.format(DateTimeFormatter.ofPattern("MM-dd HH:mm")) + " 重置"
}

/** 余额统一两位小数；非法金额不展示。 */
private fun formatBalanceTotal(balance: LlmBalance): String =
    formatMoney(balance.currency, balance.total) ?: "未查询"

/** 编辑时只读展示当前厂商，不允许在这里更换。 */
@Composable
private fun EditorHeader(config: LlmConfig) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ProviderMark(config.initial, size = 42.dp)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(
                    text = config.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (config.isCustom) "自定义厂商" else "预设厂商",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
