package com.sdmu.guanlitong.data.sportsyun

import android.content.Context
import com.sdmu.guanlitong.data.Account
import com.sdmu.guanlitong.data.AccountStore
import com.sdmu.guanlitong.data.Secrets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 本机只记初始密码门槛；密码复用 AccountStore 的 Keystore 加密存储。 */
interface SportsyunPreferences {
    fun initialPasswordRequired(): Boolean
    fun setInitialPasswordRequired(value: Boolean)
}

interface SportsyunPasswordVault {
    fun read(): String?
    fun write(password: String)
    fun clear()
}

interface SportsyunSessionStore {
    fun read(): SportsyunSession?
    fun write(session: SportsyunSession)
    fun clear()
}

/** 传输抽象使四个接口都能用假会话测试，不需要真实账号或网络。 */
interface SportsyunTransport {
    suspend fun login(username: String, password: String): SportsyunSession
    suspend fun restore(session: SportsyunSession)
    suspend fun current(): String
    suspend fun history(): String
    suspend fun prescription(): String
    suspend fun standards(): String
}

class SportsyunHttpTransport(private val http: SportsyunHttp = SportsyunHttp()) : SportsyunTransport {
    override suspend fun login(username: String, password: String) = http.login(username, password)
    override suspend fun restore(session: SportsyunSession) = http.restore(session)
    override suspend fun current() = http.current()
    override suspend fun history() = http.history()
    override suspend fun prescription() = http.prescription()
    override suspend fun standards() = http.standards()
}

data class SportsyunAuthState(
    val username: String = "",
    val ready: Boolean = false,
    val requiresPasswordChange: Boolean = false,
)

class SportsyunSessionManager(
    private val preferences: SportsyunPreferences,
    private val vault: SportsyunPasswordVault,
    private val sessionStore: SportsyunSessionStore,
    internal var transport: SportsyunTransport,
    internal val accountProvider: () -> Account,
) {
    private val mutex = Mutex()
    /** HttpURLConnection 传输共享 Cookie，恢复会话和查询必须作为同一临界区执行。 */
    private val transportPermit = Semaphore(1)
    private var signedOut = false
    private val _state = MutableStateFlow(SportsyunAuthState())
    val state: StateFlow<SportsyunAuthState> = _state.asStateFlow()
    private var session: SportsyunSession? = null
    private var generation = 0L

    init {
        sessionStore.read()?.let { saved ->
            if (saved.cookies["JSESSIONID"].isNullOrBlank()) sessionStore.clear() else session = saved
        }
        signedOut = !accountProvider().loggedIn
    }

    suspend fun login(username: String, password: String, rememberPassword: Boolean) = mutex.withLock {
        if (username.isBlank() || password.isBlank()) {
            throw SportsyunException(SportsyunErrorKind.AUTH, "请输入学号和密码")
        }
        val fresh = transportPermit.withPermit { transport.login(username.trim(), password) }
        session = fresh
        sessionStore.write(fresh)
        if (rememberPassword) vault.write(password) else vault.clear()
        preferences.setInitialPasswordRequired(false)
        signedOut = false
        _state.value = SportsyunAuthState(username = username.trim(), ready = true)
        generation++
    }

    fun markInitialPasswordRequired() {
        if (preferences.initialPasswordRequired()) return
        preferences.setInitialPasswordRequired(true)
        // 初始密码会话不进 WebView，也不允许重登读取；新密码只能在网页输入。
        session = null
        sessionStore.clear()
        vault.clear()
        generation++
        signedOut = true
        _state.value = _state.value.copy(requiresPasswordChange = true, ready = false)
    }

    fun needsInitialPasswordChange(): Boolean = preferences.initialPasswordRequired()

    fun signOut() {
        signedOut = true
        session = null
        sessionStore.clear()
        _state.value = SportsyunAuthState()
        preferences.setInitialPasswordRequired(false)
    }

    fun forgetPassword() = vault.clear()
    fun savedPassword(): String? = vault.read()
    fun webSession(): SportsyunSession? = session?.takeIf {
        !needsInitialPasswordChange() && it.cookies["JSESSIONID"]?.isNotBlank() == true
    }

    /** 用户声明已在网页完成改密；不推断结果，只清除旧会话和旧密码要求重新登录。 */
    fun finishPasswordChange() {
        session = null
        sessionStore.clear()
        vault.clear()
        generation++
        signedOut = true
        preferences.setInitialPasswordRequired(false)
        _state.value = SportsyunAuthState(username = accountProvider().username, ready = false)
    }

    /** 所有页面共用这一道认证门：过期只重登并重试一次，等待者复用同一代新会话。 */
    suspend fun <T> withSession(block: suspend () -> T): T {
        if (needsInitialPasswordChange()) {
            throw SportsyunException(SportsyunErrorKind.INITIAL_PASSWORD, "请先修改初始密码")
        }
        val active = session ?: throw SportsyunException(SportsyunErrorKind.AUTH, "请先登录体测账号")
        if (!accountProvider().loggedIn && signedOut) {
            throw SportsyunException(SportsyunErrorKind.AUTH, "请先登录体测账号")
        }
        if (active.cookies["JSESSIONID"].isNullOrBlank()) {
            throw SportsyunException(SportsyunErrorKind.AUTH, "体测登录已过期")
        }
        val seen = generation
        try {
            return transportPermit.withPermit {
                transport.restore(active)
                block()
            }
        } catch (e: SportsyunException) {
            if (e.kind != SportsyunErrorKind.AUTH) throw e
        }
        val renewed = mutex.withLock {
            if (generation != seen && session != null) {
                session
            } else {
                reauthenticateLocked()
            }
        } ?: throw SportsyunException(SportsyunErrorKind.AUTH, "体测登录已过期，请重新登录")
        if (!accountProvider().loggedIn && signedOut) {
            throw SportsyunException(SportsyunErrorKind.AUTH, "请先登录体测账号")
        }
        return transportPermit.withPermit {
            transport.restore(renewed)
            try {
                block()
            } catch (e: SportsyunException) {
                if (e.kind == SportsyunErrorKind.AUTH) {
                    throw SportsyunException(SportsyunErrorKind.AUTH, "体测登录已过期，请重新登录")
                }
                throw e
            }
        }
    }

    private suspend fun reauthenticateLocked(): SportsyunSession? {
        val account = accountProvider()
        val password = vault.read() ?: return null
        if (account.username.isBlank() || !account.loggedIn) return null
        return try {
            val fresh = transportPermit.withPermit { transport.login(account.username, password) }
            session = fresh
            sessionStore.write(fresh)
            generation++
            _state.value = _state.value.copy(username = account.username, ready = true)
            fresh
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
}

class SportsyunRepository internal constructor(
    private val session: SportsyunSessionManager,
    private val accountStore: AccountStore? = null,
) {
    val authState = session.state
    val needsInitialPasswordChange = MutableStateFlow(session.needsInitialPasswordChange())
    val savedPassword get() = session.savedPassword()
    val webSession get() = session.webSession()
    val account get() = session.accountProvider()
    val loggedIn = MutableStateFlow(account.loggedIn)
    fun refreshAccount() {
        loggedIn.value = account.loggedIn
    }

    /** 自动重登表单登录成功后仍写入同一账号状态槽。 */
    fun markLoggedIn(password: String, rememberPassword: Boolean) {
        accountStore?.markLoggedIn(
            serviceId = SPORTSYUN_SERVICE_ID,
            username = account.username,
            password = if (rememberPassword) password else null,
        )
        refreshAccount()
    }

    suspend fun login(username: String, password: String, rememberPassword: Boolean) {
        session.login(username, password, rememberPassword)
        loggedIn.value = true
        needsInitialPasswordChange.value = false
        refreshAccount()
    }

    fun markInitialPasswordRequired() {
        session.markInitialPasswordRequired()
        // 初始密码不保留在 Keystore，避免后续自动重登带出门槛后的账号。
        accountStore?.forgetPassword(SPORTSYUN_SERVICE_ID)
        refreshAccount()
        loggedIn.value = false
        needsInitialPasswordChange.value = true
    }

    fun signOut() {
        session.signOut()
        loggedIn.value = false
        needsInitialPasswordChange.value = false
    }

    fun completePasswordChange() {
        session.finishPasswordChange()
        accountStore?.signOut(SPORTSYUN_SERVICE_ID, clearPassword = true)
        loggedIn.value = false
        needsInitialPasswordChange.value = false
        refreshAccount()
    }
    fun forgetPassword() = session.forgetPassword()

    suspend fun current(): SportsyunCurrent = withContext(Dispatchers.IO) {
        session.withSession { SportsyunParser.current(sessionTransport.current()) }
    }

    suspend fun history(): List<SportsyunHistoryRecord> = withContext(Dispatchers.IO) {
        session.withSession { SportsyunParser.history(sessionTransport.history()) }
    }

    suspend fun prescription(): SportsyunPrescription = withContext(Dispatchers.IO) {
        session.withSession { SportsyunParser.prescription(sessionTransport.prescription()) }
    }

    suspend fun standards(): SportsyunStandards = withContext(Dispatchers.IO) {
        session.withSession { SportsyunParser.standards(sessionTransport.standards()) }
    }

    private val sessionTransport: SportsyunTransport get() = session.transport

    companion object {
        @Volatile private var instance: SportsyunRepository? = null

        fun get(context: Context, store: AccountStore = AccountStore(context)): SportsyunRepository =
            instance ?: synchronized(this) {
                instance ?: SportsyunRepository(newManager(context, store), store).also { instance = it }
            }

        private fun newManager(context: Context, store: AccountStore): SportsyunSessionManager {
            val app = context.applicationContext
            return SportsyunSessionManager(
                preferences = AndroidSportsyunPreferences(app),
                vault = AndroidSportsyunVault(store),
                sessionStore = AndroidSportsyunSessionStore(app),
                transport = SportsyunHttpTransport(),
                accountProvider = { store.accountOf(SPORTSYUN_SERVICE_ID) },
            )
        }
    }
}

private class AndroidSportsyunPreferences(context: Context) : SportsyunPreferences {
    private val prefs = context.getSharedPreferences("guanlitong_sportsyun", Context.MODE_PRIVATE)
    override fun initialPasswordRequired() = prefs.getBoolean("initial_password", false)
    override fun setInitialPasswordRequired(value: Boolean) {
        prefs.edit().putBoolean("initial_password", value).apply()
    }
}

private class AndroidSportsyunVault(private val store: AccountStore) : SportsyunPasswordVault {
    override fun read(): String? = store.passwordOf(SPORTSYUN_SERVICE_ID)
    override fun write(password: String) = store.rememberPassword(SPORTSYUN_SERVICE_ID, password)
    override fun clear() = store.forgetPassword(SPORTSYUN_SERVICE_ID)
}

/** 只保存 JSESSIONID，且经项目 Secrets 加密；密码不进会话文件。 */
private class AndroidSportsyunSessionStore(context: Context) : SportsyunSessionStore {
    private val prefs = context.getSharedPreferences("guanlitong_sportsyun_session", Context.MODE_PRIVATE)
    override fun read(): SportsyunSession? {
        val sealed = prefs.getString("session", null) ?: return null
        val value = Secrets.decrypt(sealed) ?: return null
        return runCatching {
            val obj = org.json.JSONObject(value)
            val cookies = buildMap {
                obj.keys().forEach { key -> put(key, obj.getString(key)) }
            }
            SportsyunSession(cookies)
        }.getOrNull()
    }

    override fun write(session: SportsyunSession) {
        val obj = org.json.JSONObject()
        session.cookies.filterKeys { it == "JSESSIONID" }.forEach { (key, value) -> obj.put(key, value) }
        Secrets.encrypt(obj.toString())?.let { prefs.edit().putString("session", it).apply() }
    }

    override fun clear() {
        prefs.edit().clear().apply()
    }
}
