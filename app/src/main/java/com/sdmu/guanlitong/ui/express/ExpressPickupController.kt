package com.sdmu.guanlitong.ui.express

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sdmu.guanlitong.data.express.pickup.PickupGraph
import com.sdmu.guanlitong.data.express.pickup.model.CodeType
import com.sdmu.guanlitong.data.express.pickup.model.Credential
import com.sdmu.guanlitong.data.express.pickup.model.ExpressDetail
import com.sdmu.guanlitong.data.express.pickup.model.ExpressItem
import com.sdmu.guanlitong.data.express.pickup.model.ExpressStatus
import com.sdmu.guanlitong.data.express.pickup.model.IdentityCode
import com.sdmu.guanlitong.data.express.pickup.model.PickupCode
import com.sdmu.guanlitong.data.express.pickup.model.Platform
import com.sdmu.guanlitong.data.express.pickup.model.PlatformError
import com.sdmu.guanlitong.data.express.pickup.model.PlatformLoginState
import com.sdmu.guanlitong.data.express.pickup.platform.api.CapturedRequest
import com.sdmu.guanlitong.data.express.pickup.platform.api.PlatformAdapter
import com.sdmu.guanlitong.data.express.pickup.platform.api.PickupLog
import com.sdmu.guanlitong.data.express.pickup.platform.jd.JdAdapter
import com.sdmu.guanlitong.data.express.pickup.platform.pdd.PddAdapter
import com.sdmu.guanlitong.data.express.pickup.platform.pdd.PddQrClient
import com.sdmu.guanlitong.data.express.pickup.platform.ryll.RyllAdapter
import com.sdmu.guanlitong.data.express.pickup.platform.ryll.RyllOrderDetail
import com.sdmu.guanlitong.data.express.pickup.platform.sf.SfAdapter
import com.sdmu.guanlitong.data.express.pickup.platform.taobao.TaobaoAdapter
import com.sdmu.guanlitong.data.express.pickup.platform.taobao.TbAccountOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class ExpressPickupTab(val label: String) {
    Parcels("快递"),
    Lookup("查询"),
    Identity("身份码"),
    Accounts("账号"),
}

enum class WebKind { TAOBAO_RISK, TAOBAO_FULL_LOGIN, PDD_VERIFY, JD_CAPTCHA, SF_GEETEST }

data class ExpressWebDialog(
    val url: String,
    val title: String,
    val kind: WebKind,
    val asset: Boolean = false,
    val presetCookies: List<Pair<String, String>> = emptyList(),
    val probeUrls: List<String> = emptyList(),
)

data class PddQrUi(
    val content: String? = null,
    val hint: String? = null,
    val smsVerify: Boolean = false,
    val quiz: PddQrClient.QuizQuestion? = null,
    val quizOrder: Int = 0,
    val quizMsg: String? = null,
)

data class LookupOutcome(
    val number: String,
    val pickupCode: PickupCode? = null,
    val detail: ExpressDetail? = null,
    val item: ExpressItem? = null,
    val notice: String? = null,
    val needSuffixPlatform: Platform? = null,
)

data class ExpressPickupUiState(
    val tab: ExpressPickupTab = ExpressPickupTab.Parcels,
    val loggedIn: Set<Platform> = emptySet(),
    val loginStates: Map<Platform, PlatformLoginState> = emptyMap(),
    val busy: Boolean = false,
    val message: String? = null,
    // 包裹列表
    val parcels: List<ExpressItem> = emptyList(),
    val parcelsLoading: Boolean = false,
    val parcelsLoaded: Boolean = false,
    val parcelsError: String? = null,
    // 详情弹窗
    val detailFor: ExpressItem? = null,
    val detail: ExpressDetail? = null,
    val detailLoading: Boolean = false,
    val detailError: String? = null,
    // 单号查询
    val lookupSearching: Boolean = false,
    val lookupNotice: String? = null,
    val lookupResult: LookupOutcome? = null,
    // 身份码
    val identityCodes: Map<Platform, IdentityCode> = emptyMap(),
    val identityLoading: Set<Platform> = emptySet(),
    val identityErrors: Map<Platform, String> = emptyMap(),
    val selectedIdentity: Platform = Platform.TAOBAO,
    // 登录流程
    val tbSmsSent: Boolean = false,
    val tbAccounts: List<TbAccountOption> = emptyList(),
    val webDialog: ExpressWebDialog? = null,
    val pddQr: PddQrUi? = null,
    val jdSmsSent: Boolean = false,
    val sfSmsSent: Boolean = false,
    val ryllVcodeBase64: String? = null,
    val ryllSmsSent: Boolean = false,
)

/**
 * 快递助手页面控制器：把五个平台的协议适配器接到 Compose 状态上。
 *
 * 只在用户进入页面或主动操作时发请求；不做后台轮询和启动预热。
 * 同一页面实例内 30 秒节流，避免切 tab/重组重复打平台接口。
 */
class ExpressPickupController(
    context: Context,
    private val scope: CoroutineScope,
) {
    init {
        PickupGraph.init(context.applicationContext)
    }

    private val graph = PickupGraph
    private val adapters: Map<Platform, PlatformAdapter> = graph.registry.adapters
    private val session = graph.session

    var state by mutableStateOf(ExpressPickupUiState())
        private set

    private var parcelsJob: Job? = null
    private var pddQrJob: Job? = null
    private var lastParcelsAt = 0L
    private val pendingPhones = mutableMapOf<Platform, String>()

    // 拼多多扫码中间态
    private var pddSecretKey = ""
    private var pddTicket = ""
    private var pddVat = ""
    private var pddSalt = ""

    init {
        scope.launch {
            session.credentials.collect { creds ->
                state = state.copy(loggedIn = creds.keys)
            }
        }
        scope.launch {
            session.loginStates.collect { states ->
                state = state.copy(loginStates = states)
            }
        }
    }

    fun dispose() {
        parcelsJob?.cancel()
        pddQrJob?.cancel()
    }

    fun setTab(tab: ExpressPickupTab) {
        state = state.copy(tab = tab)
    }

    fun clearMessage() {
        state = state.copy(message = null)
    }

    fun showMessage(text: String) {
        state = state.copy(message = text)
    }

    fun isLoggedIn(platform: Platform): Boolean = platform in state.loggedIn

    fun credential(platform: Platform): Credential? = session.credentials.value[platform]

    fun needRelogin(platform: Platform): Boolean = state.loginStates[platform]?.needRelogin == true

    private fun errorText(e: Throwable): String = when (e) {
        is CancellationException -> throw e
        is PlatformError -> e.message ?: "操作失败"
        else -> e.message?.takeIf { it.isNotBlank() } ?: "操作失败"
    }

    private fun refreshLoginStates(force: Boolean = false) {
        session.verifyAll(adapters, force = force)
    }

    fun checkLoginStates() {
        refreshLoginStates(force = true)
        state = state.copy(message = "正在检查各平台登录状态…")
    }

    // ==================== 包裹列表 ====================

    fun loadParcels(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && state.parcelsLoaded && now - lastParcelsAt < 30_000) return
        if (parcelsJob?.isActive == true) return
        lastParcelsAt = now
        state = state.copy(parcelsLoading = true, parcelsError = null)
        parcelsJob = scope.launch {
            try {
                val creds = session.credentials.value
                val active = listOf(Platform.SF, Platform.TAOBAO, Platform.PDD, Platform.RYLL).filter { creds[it] != null }
                if (active.isEmpty()) {
                    state = state.copy(
                        parcelsLoading = false,
                        parcelsLoaded = true,
                        parcels = emptyList(),
                        parcelsError = "还没有登录快递账号，请先到「账号」登录",
                    )
                    return@launch
                }
                val out = java.util.Collections.synchronizedList(mutableListOf<ExpressItem>())
                val errors = java.util.Collections.synchronizedList(mutableListOf<String>())
                coroutineScope {
                    for (platform in active) {
                        launch {
                            try {
                                val cred = creds.getValue(platform)
                                val items = adapters.getValue(platform).fetchExpressList(cred, 1)
                                out += items
                                session.markAlive(platform)
                            } catch (e: PlatformError.NeedRelogin) {
                                session.markNeedRelogin(platform)
                                errors += "${platform.label}登录已失效，请重新登录"
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                PickupLog.w("Express", "${platform.label} 包裹列表失败：${e.message}")
                                errors += "${platform.label}：${errorText(e)}"
                            }
                        }
                    }
                }
                val merged = dedupeByTrackingNo(out.toList())
                state = state.copy(
                    parcels = merged,
                    parcelsLoading = false,
                    parcelsLoaded = true,
                    parcelsError = errors.takeIf { it.isNotEmpty() }?.joinToString("；"),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state = state.copy(
                    parcelsLoading = false,
                    parcelsLoaded = true,
                    parcelsError = errorText(e),
                )
            }
        }
    }

    private fun dedupeByTrackingNo(items: List<ExpressItem>): List<ExpressItem> {
        val out = LinkedHashMap<String, ExpressItem>()
        for (item in items) {
            val key = (item.trackingNo ?: item.id).uppercase()
            val old = out[key]
            out[key] = if (old == null) item else mergeDuplicate(old, item)
        }
        return out.values.sortedWith(
            compareBy(
                { statusRank(it.status) },
                { -(it.arrivedAt ?: 0L) },
            )
        )
    }

    private fun statusRank(status: ExpressStatus): Int = when (status) {
        ExpressStatus.WAIT_PICKUP -> 0
        ExpressStatus.IN_TRANSIT, ExpressStatus.UNKNOWN -> 1
        ExpressStatus.PICKED, ExpressStatus.TIMEOUT -> 2
    }

    private fun mergeDuplicate(a: ExpressItem, b: ExpressItem): ExpressItem {
        val base = if (!a.pickupCode.isNullOrBlank() || b.pickupCode.isNullOrBlank()) a else b
        val other = if (base === a) b else a
        return base.copy(
            pickupCode = base.pickupCode?.takeIf { it.isNotBlank() } ?: other.pickupCode,
            pickupCodeSource = base.pickupCodeSource ?: other.pickupCodeSource,
            station = base.station.ifBlank { other.station },
            stationAddress = base.stationAddress ?: other.stationAddress,
            trackingNo = base.trackingNo ?: other.trackingNo,
            summary = base.summary ?: other.summary,
            imageUrl = base.imageUrl ?: other.imageUrl,
            status = if (base.status == ExpressStatus.WAIT_PICKUP || other.status == ExpressStatus.WAIT_PICKUP) {
                ExpressStatus.WAIT_PICKUP
            } else base.status,
            arrivedAt = base.arrivedAt ?: other.arrivedAt,
            raw = base.raw ?: other.raw,
        )
    }

    fun loadDetail(item: ExpressItem) {
        state = state.copy(detailFor = item, detail = null, detailError = null, detailLoading = true)
        scope.launch {
            val cred = session.credentials.value[item.platform]
            val detail = if (cred == null) null else runCatching {
                adapters.getValue(item.platform).fetchDetail(cred, item)
            }.getOrNull()
            if (state.detailFor?.id == item.id) {
                state = state.copy(
                    detail = detail,
                    detailLoading = false,
                    detailError = if (detail == null) "这个平台暂时没有更多物流详情" else null,
                )
            }
        }
    }

    fun dismissDetail() {
        state = state.copy(detailFor = null, detail = null, detailError = null, detailLoading = false)
    }

    // ==================== 单号查询 / 取件码 ====================

    private val sfWaybill = Regex("^SF\\d{10,16}$")
    private val ryllWaybill = Regex("^YT\\d{8,18}$")

    fun extractTrackingNo(raw: String): String =
        com.sdmu.guanlitong.data.express.pickup.model.ExpressParsing.extractTrackingNo(raw)

    fun lookup(rawInput: String, suffix: String) {
        val no = extractTrackingNo(rawInput)
        val tail = suffix.trim()
        if (no.length < 6) {
            state = state.copy(lookupResult = null, lookupNotice = "未识别到有效运单号，请检查后重试")
            return
        }
        if (tail.isNotEmpty() && (tail.length != 4 || tail.any { !it.isDigit() })) {
            state = state.copy(lookupNotice = "手机后四位请输入 4 位数字")
            return
        }
        state = state.copy(lookupSearching = true, lookupNotice = null, lookupResult = null)
        scope.launch {
            try {
                val creds = session.credentials.value
                // 第 0 层：本地包裹列表秒查
                val local = state.parcels.firstOrNull {
                    (it.trackingNo ?: it.id).equals(no, ignoreCase = true)
                }
                if (local != null && !local.pickupCode.isNullOrBlank() && tail.isEmpty()) {
                    val detail = creds[local.platform]?.let { c ->
                        runCatching { adapters.getValue(local.platform).fetchDetail(c, local) }.getOrNull()
                    }
                    state = state.copy(
                        lookupSearching = false,
                        lookupResult = LookupOutcome(
                            number = no,
                            pickupCode = PickupCode(no, local.platform, local.pickupCode),
                            detail = detail,
                            item = local,
                            notice = "已从本地包裹列表命中（${local.station.ifBlank { local.platform.label }}）",
                        ),
                    )
                    return@launch
                }

                val checked = mutableListOf<String>()
                val unlogged = mutableListOf<String>()
                var tbItem: ExpressItem? = null
                var pddCode: PickupCode? = null
                var sfCode: PickupCode? = null
                var ryllDetail: RyllOrderDetail? = null
                var ryllCode: PickupCode? = null

                val tbCred = creds[Platform.TAOBAO]
                val pddCred = creds[Platform.PDD]
                val sfCred = creds[Platform.SF]
                val ryllCred = creds[Platform.RYLL]
                if (tbCred == null) unlogged += "淘宝/菜鸟"
                if (pddCred == null) unlogged += "拼多多"
                if (sfCred == null && sfWaybill.matches(no)) unlogged += "顺丰"
                if (ryllCred == null) unlogged += "如意邻里"

                coroutineScope {
                    val tbDef = tbCred?.let { c ->
                        checked += "淘宝/菜鸟"
                        async {
                            runCatching { (adapters.getValue(Platform.TAOBAO) as TaobaoAdapter).lookupWaybill(c, no) }
                                .onFailure { PickupLog.w("Lookup", "淘宝查询失败：${it.message}") }
                                .getOrNull()
                        }
                    }
                    val pddDef = pddCred?.let { c ->
                        checked += "拼多多"
                        async {
                            runCatching { adapters.getValue(Platform.PDD).fetchPickupCode(c, no) }
                                .onFailure { PickupLog.w("Lookup", "拼多多查询失败：${it.message}") }
                                .getOrNull()
                        }
                    }
                    val sfDef = sfCred?.let { c ->
                        checked += "顺丰"
                        async {
                            runCatching {
                                val adapter = adapters.getValue(Platform.SF) as SfAdapter
                                if (tail.length == 4) adapter.fetchPickupCodeWithSuffix(c, no, tail)
                                else adapter.fetchPickupCode(c, no)
                            }.onFailure { PickupLog.w("Lookup", "顺丰查询失败：${it.message}") }.getOrNull()
                        }
                    }
                    val ryllDef = if (ryllCred != null || ryllWaybill.matches(no)) {
                        checked += "如意邻里"
                        async {
                            runCatching {
                                val adapter = adapters.getValue(Platform.RYLL) as RyllAdapter
                                adapter.queryOrderDetail(no, ryllCred?.token)
                            }.onFailure { PickupLog.w("Lookup", "如意邻里查询失败：${it.message}") }.getOrNull()
                        }
                    } else null
                    val ryllTailDef = if (tail.length == 4 && ryllCred != null) {
                        async {
                            runCatching {
                                (adapters.getValue(Platform.RYLL) as RyllAdapter)
                                    .fetchPickupCodeWithTail(ryllCred, no, tail)
                            }.getOrNull()
                        }
                    } else null

                    tbItem = tbDef?.await()
                    pddCode = pddDef?.await()?.takeIf { it.code.isNotBlank() }
                    sfCode = sfDef?.await()?.takeIf { it.code.isNotBlank() }
                    ryllDetail = ryllDef?.await()
                    ryllCode = ryllTailDef?.await()?.takeIf { it.code.isNotBlank() }
                        ?: ryllDetail?.pickupCode?.takeIf { it.isNotBlank() }?.let { PickupCode(no, Platform.RYLL, it) }
                }

                val tbCode = tbItem?.pickupCode?.takeIf { it.isNotBlank() }?.let { PickupCode(no, Platform.TAOBAO, it) }
                val bestCode = tbCode ?: pddCode ?: sfCode ?: ryllCode

                // 轨迹详情：优先菜鸟完整时间线，其次如意邻里
                val detail: ExpressDetail? = when {
                    tbItem != null && tbCred != null ->
                        runCatching { (adapters.getValue(Platform.TAOBAO) as TaobaoAdapter).fetchDetail(tbCred, tbItem!!) }.getOrNull()
                    ryllDetail != null -> ryllDetailToDetail(no, ryllDetail!!)
                    else -> null
                }

                if (bestCode != null) {
                    state = state.copy(
                        lookupSearching = false,
                        lookupResult = LookupOutcome(
                            number = no,
                            pickupCode = bestCode,
                            detail = detail,
                            item = tbItem,
                            notice = "来自${bestCode.platform.label}",
                        ),
                    )
                    return@launch
                }
                if (tbItem != null) {
                    val item = tbItem!!
                    val msg = when (item.status) {
                        ExpressStatus.PICKED -> "淘宝/菜鸟显示已签收（${item.station}）"
                        ExpressStatus.WAIT_PICKUP -> "淘宝/菜鸟显示已入库（${item.station}），但接口未返回取件码，可打开菜鸟 App 查看"
                        else -> "淘宝/菜鸟显示运输中（${item.station}）"
                    }
                    state = state.copy(
                        lookupSearching = false,
                        lookupResult = LookupOutcome(number = no, item = item, detail = detail, notice = msg),
                    )
                    return@launch
                }
                if (ryllDetail != null) {
                    val d = ryllDetail!!
                    val atStation = d.atStation
                    val signed = d.status.contains("SIGN", true) || d.statusName.contains("签收")
                    val needTail = atStation && ryllCred != null && tail.isEmpty()
                    state = state.copy(
                        lookupSearching = false,
                        lookupResult = LookupOutcome(
                            number = no,
                            detail = detail,
                            notice = when {
                                signed -> "如意邻里显示已签收"
                                needTail -> "已到驿站，填写收件手机后 4 位可获取取件码"
                                atStation && ryllCred == null -> "已到驿站，登录如意邻里或淘宝/拼多多可获取取件码"
                                else -> "已查到如意邻里物流轨迹"
                            },
                            needSuffixPlatform = if (needTail) Platform.RYLL else null,
                        ),
                    )
                    return@launch
                }
                if (tail.isEmpty() && ((sfWaybill.matches(no) && sfCred != null) || (ryllWaybill.matches(no) && ryllCred != null))) {
                    val target = if (sfWaybill.matches(no) && sfCred != null) Platform.SF else Platform.RYLL
                    state = state.copy(
                        lookupSearching = false,
                        lookupResult = LookupOutcome(
                            number = no,
                            notice = "暂未直接出码，可填写收件手机后 4 位再查询",
                            needSuffixPlatform = target,
                        ),
                    )
                    return@launch
                }

                val notice = buildString {
                    append("未查到 $no 的取件码")
                    if (checked.isNotEmpty()) append("（已查：${checked.distinct().joinToString("、")}")
                    if (unlogged.isNotEmpty()) {
                        append(if (checked.isNotEmpty()) "；未登录：" else "（未登录：")
                        append(unlogged.distinct().joinToString("、"))
                    }
                    if (checked.isNotEmpty() || unlogged.isNotEmpty()) append("）")
                }
                state = state.copy(
                    lookupSearching = false,
                    lookupResult = LookupOutcome(number = no, notice = notice),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state = state.copy(
                    lookupSearching = false,
                    lookupResult = LookupOutcome(number = no, notice = "查询失败：${errorText(e)}"),
                )
            }
        }
    }

    private fun ryllDetailToDetail(no: String, d: RyllOrderDetail): ExpressDetail = ExpressDetail(
        trackingNo = d.mailNo.ifBlank { no },
        statusDesc = d.statusName.takeIf { it.isNotBlank() },
        courier = "圆通速递",
        tracks = d.tracks.map { t ->
            com.sdmu.guanlitong.data.express.pickup.model.TrackPoint(
                opName = t.opName,
                opTime = t.opTime,
                description = listOfNotNull(t.description, t.orgName).joinToString(" · ").ifBlank { null },
            )
        },
        fromTo = listOfNotNull(d.fromCity, d.toCity).joinToString(" → ").ifBlank { null },
        sender = d.senderName,
        receiver = d.receiverName,
    )

    // ==================== 身份码 ====================

    fun selectIdentity(platform: Platform) {
        state = state.copy(selectedIdentity = platform)
    }

    fun refreshIdentity(platform: Platform = state.selectedIdentity, force: Boolean = false) {
        val cred = session.credentials.value[platform]
        if (cred == null) {
            state = state.copy(
                identityCodes = state.identityCodes - platform,
                identityErrors = state.identityErrors + (platform to "还没有登录${platform.label}"),
            )
            return
        }
        if (platform in state.identityLoading) return
        val existing = state.identityCodes[platform]
        if (!force && existing != null && (existing.expireAt == null || existing.expireAt > System.currentTimeMillis())) return
        state = state.copy(
            identityLoading = state.identityLoading + platform,
            identityErrors = state.identityErrors - platform,
        )
        scope.launch {
            try {
                val code = adapters.getValue(platform).fetchIdentityCode(cred)
                session.markAlive(platform)
                state = state.copy(
                    identityCodes = state.identityCodes + (platform to code),
                    identityLoading = state.identityLoading - platform,
                )
            } catch (e: PlatformError.NeedRelogin) {
                session.markNeedRelogin(platform)
                state = state.copy(
                    identityLoading = state.identityLoading - platform,
                    identityErrors = state.identityErrors + (platform to "登录已失效，请重新登录"),
                )
            } catch (e: PlatformError.NeedActivate) {
                state = state.copy(
                    identityLoading = state.identityLoading - platform,
                    identityErrors = state.identityErrors + (platform to "需要先激活：${e.detail}"),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state = state.copy(
                    identityLoading = state.identityLoading - platform,
                    identityErrors = state.identityErrors + (platform to errorText(e)),
                )
            }
        }
    }

    /** 顺丰身份码本地公式用到的静态段；未获取过时返回 null */
    fun sfStaticSeg(): String? =
        session.credentials.value[Platform.SF]?.extra?.get("staticSeg")?.takeIf { it.isNotBlank() }

    // ==================== 登录：淘宝 ====================

    fun taobaoSendSms(phone: String) {
        if (phone.length != 11) {
            state = state.copy(message = "请输入 11 位手机号")
            return
        }
        pendingPhones[Platform.TAOBAO] = phone
        scope.launch {
            state = state.copy(busy = true, message = null)
            try {
                adapters.getValue(Platform.TAOBAO).sendSmsCode(phone)
                state = state.copy(busy = false, tbSmsSent = true, message = "验证码已发送")
            } catch (e: Exception) {
                state = state.copy(busy = false, message = "发送失败：${errorText(e)}")
            }
        }
    }

    fun taobaoLogin(code: String) {
        val phone = pendingPhones[Platform.TAOBAO].orEmpty()
        if (phone.isEmpty()) {
            state = state.copy(message = "请先获取验证码")
            return
        }
        if (code.isBlank()) {
            state = state.copy(message = "请输入短信验证码")
            return
        }
        scope.launch {
            state = state.copy(busy = true, message = null)
            try {
                val adapter = adapters.getValue(Platform.TAOBAO) as TaobaoAdapter
                when (val r = adapter.smsLogin(phone, code)) {
                    is TaobaoAdapter.SmsLoginResult.Done -> {
                        session.upsert(r.cred)
                        state = state.copy(busy = false, tbSmsSent = false, message = "淘宝登录成功")
                        onPlatformLoggedIn(Platform.TAOBAO)
                    }
                    is TaobaoAdapter.SmsLoginResult.NeedSelect -> {
                        state = state.copy(busy = false, tbAccounts = r.accounts)
                    }
                    is TaobaoAdapter.SmsLoginResult.RiskCheck -> {
                        state = state.copy(busy = false, webDialog = taobaoRiskDialog(r.url))
                    }
                }
            } catch (e: Exception) {
                state = state.copy(busy = false, message = "登录失败：${errorText(e)}")
            }
        }
    }

    private var lastTbUniqId = ""

    fun taobaoSelectAccount(uniqId: String) {
        lastTbUniqId = uniqId
        scope.launch {
            state = state.copy(busy = true, message = null, tbAccounts = emptyList())
            try {
                val adapter = adapters.getValue(Platform.TAOBAO) as TaobaoAdapter
                when (val r = adapter.selectAccount(lastTbUniqId)) {
                    is TaobaoAdapter.SelectResult.Done -> {
                        session.upsert(r.cred)
                        state = state.copy(busy = false, tbSmsSent = false, message = "淘宝登录成功")
                        onPlatformLoggedIn(Platform.TAOBAO)
                    }
                    is TaobaoAdapter.SelectResult.RiskCheck -> {
                        state = state.copy(busy = false, webDialog = taobaoRiskDialog(r.url))
                    }
                }
            } catch (e: Exception) {
                state = state.copy(busy = false, message = "账号登录失败：${errorText(e)}")
            }
        }
    }

    fun taobaoDismissAccounts() {
        state = state.copy(tbAccounts = emptyList())
    }

    private fun taobaoRiskDialog(url: String): ExpressWebDialog {
        val adapter = adapters.getValue(Platform.TAOBAO) as TaobaoAdapter
        val pairs = adapter.loginCookieHeader.split(';')
            .map { it.trim() }
            .filter { it.contains('=') }
            .flatMap { kv ->
                val attrs = "$kv; Domain=.taobao.com; Path=/; Secure"
                listOf("https://www.taobao.com/" to attrs, "https://login.m.taobao.com/" to attrs)
            }
        return ExpressWebDialog(
            url = url,
            title = "淘宝安全验证",
            kind = WebKind.TAOBAO_RISK,
            presetCookies = pairs,
            probeUrls = listOf("https://www.taobao.com/", "https://login.m.taobao.com/", "https://m.taobao.com/"),
        )
    }

    fun taobaoOpenWebLogin() {
        state = state.copy(
            tbAccounts = emptyList(),
            webDialog = ExpressWebDialog(
                url = "https://login.m.taobao.com/login.htm",
                title = "淘宝网页登录",
                kind = WebKind.TAOBAO_FULL_LOGIN,
                probeUrls = listOf("https://www.taobao.com/", "https://login.m.taobao.com/", "https://m.taobao.com/"),
            ),
        )
    }

    fun onWebCookies(header: String) {
        val dialog = state.webDialog ?: return
        if (header.isBlank()) return
        when (dialog.kind) {
            WebKind.TAOBAO_RISK, WebKind.TAOBAO_FULL_LOGIN -> {
                val fullLogin = dialog.kind == WebKind.TAOBAO_FULL_LOGIN
                state = state.copy(webDialog = null, busy = true, message = null)
                scope.launch {
                    try {
                        val adapter = adapters.getValue(Platform.TAOBAO) as TaobaoAdapter
                        val cred = if (fullLogin) adapter.completeWebViewLogin(header) else adapter.completeRiskCheck(header)
                        session.upsert(cred)
                        state = state.copy(busy = false, tbSmsSent = false, message = "淘宝登录成功")
                        onPlatformLoggedIn(Platform.TAOBAO)
                    } catch (e: Exception) {
                        state = state.copy(busy = false, message = "淘宝登录失败：${errorText(e)}")
                    }
                }
            }
            WebKind.PDD_VERIFY -> {
                val cookies = header.split(';').mapNotNull { raw ->
                    val kv = raw.trim()
                    val idx = kv.indexOf('=')
                    if (idx <= 0) null else kv.substring(0, idx).trim() to kv.substring(idx + 1).trim()
                }.toMap()
                val adapter = adapters.getValue(Platform.PDD) as PddAdapter
                val cred = adapter.detectLoginSuccess(CapturedRequest("", "GET", emptyMap()), cookies) ?: return
                state = state.copy(webDialog = null, pddQr = null)
                scope.launch {
                    session.upsert(cred)
                    state = state.copy(message = "拼多多登录成功")
                    onPlatformLoggedIn(Platform.PDD)
                }
            }
            else -> Unit
        }
    }

    fun dismissWebDialog() {
        state = state.copy(webDialog = null)
    }

    private fun onPlatformLoggedIn(platform: Platform) {
        state = state.copy(
            loginStates = state.loginStates - platform,
            parcelsLoaded = false,
        )
        if (state.tab == ExpressPickupTab.Parcels) {
            lastParcelsAt = 0L
            loadParcels(force = true)
        }
    }

    // ==================== 登录：拼多多（扫码） ====================

    fun pddStartQr() {
        pddQrJob?.cancel()
        state = state.copy(
            pddQr = PddQrUi(hint = "正在生成二维码…"),
            message = null,
        )
        pddQrJob = scope.launch {
            try {
                genLoop@ while (isActive) {
                    val qr = graph.pddQrClient.genQr()
                    pddSecretKey = qr.secretKey
                    state = state.copy(
                        pddQr = PddQrUi(
                            content = qr.qrContent,
                            hint = "请用拼多多 App 扫描二维码；二维码约 2 分钟有效，过期会自动刷新",
                        ),
                    )
                    val ticket = pollPddQr(qr.secretKey) ?: return@launch
                    if (ticket.isEmpty()) {
                        state = state.copy(pddQr = state.pddQr?.copy(hint = "二维码已过期，正在刷新…"))
                        continue@genLoop
                    }
                    pddTicket = ticket
                    state = state.copy(pddQr = state.pddQr?.copy(hint = "已确认，正在换取登录态…"))
                    when (val auth = graph.pddQrClient.authTicket(ticket, qr.secretKey)) {
                        is PddQrClient.AuthResult.Ok -> {
                            onPddLoginSuccess(auth.credential)
                            return@launch
                        }
                        is PddQrClient.AuthResult.NeedVerify -> {
                            handlePddVerify(auth.verifyAuthToken)
                            return@launch
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PickupLog.w("PDD", "扫码登录失败：${e.message}")
                state = state.copy(pddQr = null, message = "扫码登录失败：${errorText(e)}")
            }
        }
    }

    private suspend fun pollPddQr(secretKey: String): String? {
        while (true) {
            if (state.pddQr == null) return null
            when (val r = graph.pddQrClient.checkQr(secretKey)) {
                is PddQrClient.CheckResult.Ticket -> return r.ticket
                is PddQrClient.CheckResult.Expired -> return ""
                is PddQrClient.CheckResult.Waiting -> delay(3000)
            }
        }
    }

    private suspend fun handlePddVerify(vat: String) {
        pddVat = vat
        var type = -1
        try {
            val pre = graph.pddQrClient.vcPreCk(vat)
            pddSalt = pre.salt
            type = graph.pddQrClient.obtainCaptcha(vat, pre.salt)
        } catch (e: Exception) {
            PickupLog.w("PDD", "二次验证预检失败：${e.message}")
        }
        if (type in 1..3) {
            state = state.copy(
                pddQr = state.pddQr?.copy(
                    content = null,
                    smsVerify = true,
                    hint = "安全验证：验证码已发送到绑定手机号，请输入短信验证码",
                ),
            )
            return
        }
        val quiz = runCatching { graph.pddQrClient.challengeCaptcha(vat, pddSalt) }.getOrNull()
        if (quiz != null) {
            state = state.copy(
                pddQr = state.pddQr?.copy(
                    content = null,
                    quiz = quiz,
                    quizOrder = 1,
                    quizMsg = null,
                    hint = "安全验证：请选择正确答案",
                ),
            )
            return
        }
        state = state.copy(
            pddQr = null,
            webDialog = ExpressWebDialog(
                url = pddVerifyPageUrl(),
                title = "拼多多安全验证",
                kind = WebKind.PDD_VERIFY,
                probeUrls = listOf("https://mobile.yangkeduo.com/"),
            ),
        )
    }

    private fun pddVerifyPageUrl(): String {
        fun q(v: String) = java.net.URLEncoder.encode(v, "UTF-8")
        return "https://mobile.yangkeduo.com/psnl_verification.html" +
            "?VerifyAuthToken=${q(pddVat)}&secret_key=${q(pddSecretKey)}" +
            "&ticket=${q(pddTicket)}&from=qr_code_login"
    }

    fun pddVerifySms(code: String) {
        if (code.isBlank()) {
            state = state.copy(message = "请输入短信验证码")
            return
        }
        scope.launch {
            state = state.copy(busy = true, message = null)
            try {
                if (!graph.pddQrClient.userVerify(pddVat, pddSalt, code)) {
                    state = state.copy(busy = false, message = "验证码校验未通过，请重试")
                    return@launch
                }
                when (val auth = graph.pddQrClient.authTicket(pddTicket, pddSecretKey, pddVat, 1)) {
                    is PddQrClient.AuthResult.Ok -> onPddLoginSuccess(auth.credential)
                    is PddQrClient.AuthResult.NeedVerify -> {
                        state = state.copy(
                            busy = false,
                            pddQr = null,
                            webDialog = ExpressWebDialog(
                                url = pddVerifyPageUrl(),
                                title = "拼多多安全验证",
                                kind = WebKind.PDD_VERIFY,
                                probeUrls = listOf("https://mobile.yangkeduo.com/"),
                            ),
                        )
                    }
                }
            } catch (e: Exception) {
                state = state.copy(busy = false, message = "验证失败：${errorText(e)}")
            }
        }
    }

    fun pddAnswerQuiz(optionKeys: List<String>) {
        val q = state.pddQr?.quiz ?: return
        scope.launch {
            state = state.copy(busy = true, pddQr = state.pddQr?.copy(quizMsg = null))
            try {
                val code = graph.pddQrClient.challengeVerify(
                    vat = pddVat,
                    salt = pddSalt,
                    questionId = q.questionId,
                    optionKeys = optionKeys,
                    questionOrderNumber = state.pddQr?.quizOrder ?: 1,
                )
                when (code) {
                    0 -> when (val auth = graph.pddQrClient.authTicket(pddTicket, pddSecretKey, pddVat, 1)) {
                        is PddQrClient.AuthResult.Ok -> onPddLoginSuccess(auth.credential)
                        is PddQrClient.AuthResult.NeedVerify ->
                            state = state.copy(busy = false, pddQr = null, message = "验证通过但服务端仍要求验证，请重新扫码")
                    }
                    3002 -> {
                        val next = graph.pddQrClient.challengeCaptcha(pddVat, pddSalt)
                        state = if (next != null) {
                            state.copy(
                                busy = false,
                                pddQr = state.pddQr?.copy(
                                    quiz = next,
                                    quizOrder = (state.pddQr?.quizOrder ?: 1) + 1,
                                    quizMsg = "答案不正确，请再试一次",
                                ),
                            )
                        } else {
                            state.copy(busy = false, pddQr = null, message = "验证异常，请关闭后重新扫码")
                        }
                    }
                    else -> state = state.copy(
                        busy = false,
                        pddQr = state.pddQr?.copy(quizMsg = "提交失败（code=$code），请重试"),
                    )
                }
            } catch (e: Exception) {
                state = state.copy(busy = false, pddQr = state.pddQr?.copy(quizMsg = "提交失败：${errorText(e)}"))
            }
        }
    }

    private fun onPddLoginSuccess(cred: Credential) {
        scope.launch {
            session.upsert(cred)
            state = state.copy(busy = false, pddQr = null, message = "拼多多登录成功")
            onPlatformLoggedIn(Platform.PDD)
        }
    }

    fun pddCancelQr() {
        pddQrJob?.cancel()
        pddQrJob = null
        state = state.copy(pddQr = null)
    }

    // ==================== 登录：京东 ====================

    fun jdPrepareSms(phone: String) {
        if (phone.length != 11) {
            state = state.copy(message = "请输入 11 位手机号")
            return
        }
        pendingPhones[Platform.JD] = phone
        scope.launch {
            state = state.copy(busy = true, message = null, jdSmsSent = false)
            try {
                val url = (adapters.getValue(Platform.JD) as JdAdapter).prepareSmsLogin(phone)
                state = state.copy(
                    busy = false,
                    webDialog = ExpressWebDialog(url = url, title = "京东安全验证", kind = WebKind.JD_CAPTCHA),
                )
            } catch (e: Exception) {
                state = state.copy(busy = false, message = "准备失败：${errorText(e)}")
            }
        }
    }

    fun jdOnCaptchaResult(dataJson: String) {
        if (dataJson.isBlank()) {
            state = state.copy(webDialog = null, message = "验证未通过或已取消")
            return
        }
        scope.launch {
            state = state.copy(webDialog = null, busy = true)
            try {
                val root = org.json.JSONObject(dataJson)
                val vt = root.optString("vt").ifEmpty {
                    root.optJSONObject("data")?.optString("vt").orEmpty()
                }.ifEmpty {
                    root.optJSONObject("data")?.optJSONObject("data")?.optString("vt").orEmpty()
                }
                if (vt.isEmpty()) {
                    state = state.copy(busy = false, message = "验证未通过，请重试")
                    return@launch
                }
                (adapters.getValue(Platform.JD) as JdAdapter).sendSmsWithVt(vt)
                state = state.copy(busy = false, jdSmsSent = true, message = "验证码已发送")
            } catch (e: Exception) {
                state = state.copy(busy = false, message = "发送验证码失败：${errorText(e)}")
            }
        }
    }

    fun jdVerifySms(code: String) {
        if (code.isBlank()) {
            state = state.copy(message = "请输入短信验证码")
            return
        }
        scope.launch {
            state = state.copy(busy = true, message = null)
            try {
                val cred = (adapters.getValue(Platform.JD) as JdAdapter).verifySmsCode(code)
                session.upsert(cred)
                state = state.copy(busy = false, jdSmsSent = false, message = "京东登录成功")
                onPlatformLoggedIn(Platform.JD)
            } catch (e: Exception) {
                state = state.copy(busy = false, message = "登录失败：${errorText(e)}")
            }
        }
    }

    fun jdLoginManual(ptKey: String, pin: String) {
        if (ptKey.isBlank() || pin.isBlank()) {
            state = state.copy(message = "pt_key 与 pin 均必填")
            return
        }
        scope.launch {
            state = state.copy(busy = true, message = null)
            try {
                val cred = (adapters.getValue(Platform.JD) as JdAdapter).loginWithCookie(ptKey.trim(), pin.trim())
                session.upsert(cred)
                state = state.copy(busy = false, message = "京东凭据已保存")
                onPlatformLoggedIn(Platform.JD)
            } catch (e: Exception) {
                state = state.copy(busy = false, message = "保存失败：${errorText(e)}")
            }
        }
    }

    // ==================== 登录：顺丰 ====================

    fun sfStartCaptcha(phone: String) {
        if (phone.length != 11) {
            state = state.copy(message = "请输入 11 位手机号")
            return
        }
        pendingPhones[Platform.SF] = phone
        state = state.copy(
            message = null,
            sfSmsSent = false,
            webDialog = ExpressWebDialog(url = "", title = "顺丰安全验证", kind = WebKind.SF_GEETEST, asset = true),
        )
    }

    fun sfOnCaptchaResult(dataJson: String) {
        if (dataJson.isBlank()) {
            state = state.copy(webDialog = null, message = "验证未通过或已取消")
            return
        }
        val phone = pendingPhones[Platform.SF].orEmpty()
        if (phone.isEmpty()) {
            state = state.copy(webDialog = null, message = "请重新输入手机号获取验证码")
            return
        }
        scope.launch {
            state = state.copy(webDialog = null, busy = true)
            try {
                val r = org.json.JSONObject(dataJson)
                val gt = mapOf(
                    "lot_number" to r.optString("lot_number"),
                    "captcha_output" to r.optString("captcha_output"),
                    "pass_token" to r.optString("pass_token"),
                    "gen_time" to r.optString("gen_time"),
                )
                if (gt.values.any { it.isEmpty() }) {
                    state = state.copy(busy = false, message = "验证未通过，请重试")
                    return@launch
                }
                (adapters.getValue(Platform.SF) as SfAdapter).sendSmsCode(phone, gt)
                state = state.copy(busy = false, sfSmsSent = true, message = "验证码已发送")
            } catch (e: Exception) {
                state = state.copy(busy = false, message = "发送失败：${errorText(e)}")
            }
        }
    }

    fun sfLoginSms(code: String) {
        val phone = pendingPhones[Platform.SF].orEmpty()
        if (phone.isEmpty()) {
            state = state.copy(message = "请先获取验证码")
            return
        }
        if (code.isBlank()) {
            state = state.copy(message = "请输入短信验证码")
            return
        }
        scope.launch {
            state = state.copy(busy = true, message = null)
            try {
                val cred = adapters.getValue(Platform.SF).loginWithSmsCode(phone, code)
                session.upsert(cred)
                state = state.copy(busy = false, sfSmsSent = false, message = "顺丰登录成功")
                onPlatformLoggedIn(Platform.SF)
            } catch (e: Exception) {
                state = state.copy(busy = false, message = "登录失败：${errorText(e)}")
            }
        }
    }

    fun sfLoginManual(token: String) {
        val t = token.trim()
        if (t.isEmpty()) {
            state = state.copy(message = "请粘贴 YJY-Auth token")
            return
        }
        scope.launch {
            try {
                val cred = Credential(Platform.SF, t, emptyMap(), System.currentTimeMillis())
                session.upsert(cred)
                state = state.copy(message = "顺丰凭据已保存")
                onPlatformLoggedIn(Platform.SF)
            } catch (e: Exception) {
                state = state.copy(message = "保存失败：${errorText(e)}")
            }
        }
    }

    // ==================== 登录：如意邻里 ====================

    fun ryllFetchVcode() {
        scope.launch {
            state = state.copy(busy = true, message = null)
            try {
                val v = (adapters.getValue(Platform.RYLL) as RyllAdapter).fetchVcode()
                state = state.copy(busy = false, ryllVcodeBase64 = v.base64Png)
            } catch (e: Exception) {
                state = state.copy(busy = false, message = "获取图形码失败：${errorText(e)}")
            }
        }
    }

    fun ryllSendSms(phone: String, captcha: String) {
        if (phone.length != 11) {
            state = state.copy(message = "请输入 11 位手机号")
            return
        }
        if (captcha.isBlank()) {
            state = state.copy(message = "请输入图形验证码")
            return
        }
        scope.launch {
            state = state.copy(busy = true, message = null)
            try {
                (adapters.getValue(Platform.RYLL) as RyllAdapter).sendSms(phone, captcha)
                state = state.copy(busy = false, ryllSmsSent = true, message = "验证码已发送")
            } catch (e: Exception) {
                state = state.copy(busy = false, message = "发送失败：${errorText(e)}（已刷新图形码）")
                ryllFetchVcode()
            }
        }
    }

    fun ryllLogin(code: String) {
        if (code.isBlank()) {
            state = state.copy(message = "请输入短信验证码")
            return
        }
        scope.launch {
            state = state.copy(busy = true, message = null)
            try {
                val cred = (adapters.getValue(Platform.RYLL) as RyllAdapter).loginWithSms(code)
                session.upsert(cred)
                state = state.copy(busy = false, ryllSmsSent = false, message = "如意邻里登录成功")
                onPlatformLoggedIn(Platform.RYLL)
            } catch (e: Exception) {
                state = state.copy(busy = false, message = "登录失败：${errorText(e)}")
            }
        }
    }

    fun logout(platform: Platform) {
        session.clear(platform)
        state = state.copy(
            message = "已退出${platform.label}",
            parcels = state.parcels.filterNot { it.platform == platform },
            identityCodes = state.identityCodes - platform,
            identityErrors = state.identityErrors - platform,
            loginStates = state.loginStates - platform,
        )
    }
}
