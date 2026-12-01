package com.sdmu.guanlitong.data.sportsyun

import com.sdmu.guanlitong.data.Account
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SportsyunRepositoryTest {
    @Test fun expiredSessionReloginsOnceAndRetries() = runBlocking {
        val transport = FakeTransport(::fixture)
        val repo = repository(transport)
        val result = repo.current()
        assertEquals(2, transport.currentReads.get())
        assertEquals(1, transport.logins.get())
        assertEquals("71.4", result.totalScore)
    }

    @Test fun concurrentExpiredCallsShareOneLogin() = runBlocking {
        val transport = FakeTransport(::fixture)
        val repo = repository(transport)
        val results = (1..4).map { async { repo.current() } }.awaitAll()
        assertEquals(1, transport.logins.get())
        assertEquals(5, transport.currentReads.get())
        assertEquals(4, results.size)
    }

    @Test fun initialPasswordBlocksEveryDataRequest() = runBlocking {
        val transport = FakeTransport(::fixture)
        val repo = repository(transport, initialPassword = true)
        val failures = listOf<suspend () -> Any>(
            { repo.current() }, { repo.history() }, { repo.prescription() }, { repo.standards() },
        ).map { call -> runCatching { call() }.exceptionOrNull() }
        assertTrue(failures.all { (it as? SportsyunException)?.kind == SportsyunErrorKind.INITIAL_PASSWORD })
        assertEquals(0, transport.logins.get())
        assertEquals(0, transport.currentReads.get())
    }

    @Test fun signOutRequiresLoginEvenWithSavedSession() = runBlocking {
        val transport = FakeTransport(::fixture)
        val repo = repository(transport)
        repo.signOut()
        val error = runCatching { repo.current() }.exceptionOrNull() as SportsyunException
        assertEquals(SportsyunErrorKind.AUTH, error.kind)
        assertEquals(0, transport.logins.get())
    }

    @Test fun missingPasswordDoesNotReloginOrClearAccount() = runBlocking {
        val transport = FakeTransport(::fixture)
        val state = FakeAccountState()
        val repo = repository(transport, accountState = state, password = null)
        val error = runCatching { repo.current() }.exceptionOrNull() as SportsyunException
        assertEquals(SportsyunErrorKind.AUTH, error.kind)
        assertTrue(state.account.loggedIn)
        assertEquals(0, transport.logins.get())
        assertEquals(1, transport.currentReads.get())
    }

    @Test fun failedReloginKeepsAccountAndSavedPassword() = runBlocking {
        val transport = FakeTransport(::fixture).apply { failLogin = true }
        val state = FakeAccountState()
        val repo = repository(transport, accountState = state)
        val error = runCatching { repo.current() }.exceptionOrNull() as SportsyunException
        assertEquals(SportsyunErrorKind.AUTH, error.kind)
        assertTrue(state.account.loggedIn)
        assertEquals("fake-password", repo.savedPassword)
        assertEquals(1, transport.logins.get())
        assertEquals(1, transport.currentReads.get())
    }

    @Test fun firstLoginSucceedsWithoutOldSession() = runBlocking {
        val transport = FakeTransport(::fixture).apply { currentReads.set(1) }
        val state = FakeAccountState()
        val repo = repository(transport, accountState = state, savedSession = null, initiallyLoggedIn = false)
        repo.login("student", "fake-password", rememberPassword = true)
        assertEquals("71.4", repo.current().totalScore)
        assertEquals(1, transport.logins.get())
        assertEquals(2, transport.currentReads.get())
    }

    @Test fun notRememberedPasswordIsClearedAfterLogin() = runBlocking {
        val transport = FakeTransport(::fixture)
        val repo = repository(transport, password = null)
        repo.login("student", "temporary-password", rememberPassword = false)
        assertEquals(null, repo.savedPassword)
        repo.forgetPassword()
    }

    @Test fun passwordWebViewUsesOnlyExistingSession() = runBlocking {
        val transport = FakeTransport(::fixture)
        val repo = repository(transport)
        assertEquals("old", repo.webSession?.cookies?.get("JSESSIONID"))
        repo.markInitialPasswordRequired()
        assertEquals(null, repo.webSession)
        assertEquals(0, transport.logins.get())
        assertEquals(0, transport.currentReads.get())
    }

    @Test fun confirmingWebPasswordChangeClearsSessionAndPassword() = runBlocking {
        val transport = FakeTransport(::fixture)
        val state = FakeAccountState()
        val repo = repository(transport, accountState = state)
        repo.completePasswordChange()
        state.account = state.account.copy(loggedIn = false)
        repo.refreshAccount()
        assertEquals(null, repo.savedPassword)
        assertEquals(null, repo.webSession)
        assertFalse(repo.loggedIn.value)
        assertFalse(repo.needsInitialPasswordChange.value)
        val error = runCatching { repo.current() }.exceptionOrNull() as SportsyunException
        assertEquals(SportsyunErrorKind.AUTH, error.kind)
        assertEquals(0, transport.logins.get())
        assertEquals(0, transport.currentReads.get())
    }

    @Test fun loginRequiringPasswordChangeKeepsSessionForNativeChange() = runBlocking {
        val transport = FakeTransport(::fixture).apply { requiresChange = true }
        val repo = repository(transport)
        repo.login("student", "initial-password", rememberPassword = true)
        assertTrue(repo.needsInitialPasswordChange.value)
        assertTrue(repo.hasSession)
        val error = runCatching { repo.current() }.exceptionOrNull() as SportsyunException
        assertEquals(SportsyunErrorKind.INITIAL_PASSWORD, error.kind)
        assertEquals(0, transport.currentReads.get())
    }

    @Test fun autoLoginAfterPasswordChangeSucceeds() = runBlocking {
        val transport = FakeTransport(::fixture).apply { requiresChange = true }
        val repo = repository(transport)
        repo.login("student", "initial-password", rememberPassword = true)
        repo.changePassword("initial-password", "new-password")
        transport.requiresChange = false
        repo.loginAfterPasswordChange("student", "new-password", rememberPassword = true)
        assertEquals(2, transport.logins.get())
        assertTrue(repo.hasSession)
        assertFalse(repo.needsInitialPasswordChange.value)
        assertEquals("new-password", repo.savedPassword)
    }

    @Test fun autoLoginFailureAfterPasswordChangeThrowsAndStaysLoggedOut() = runBlocking {
        val transport = FakeTransport(::fixture).apply { requiresChange = true }
        val repo = repository(transport)
        repo.login("student", "initial-password", rememberPassword = true)
        repo.changePassword("initial-password", "new-password")
        transport.failLogin = true
        val error = runCatching {
            repo.loginAfterPasswordChange("student", "new-password", rememberPassword = true)
        }.exceptionOrNull() as SportsyunException
        assertEquals(SportsyunErrorKind.AUTH, error.kind)
        assertFalse(repo.hasSession)
        assertEquals(null, repo.savedPassword)
    }

    @Test fun changePasswordNetworkFailureKeepsSessionAndSkipsLogin() = runBlocking {
        val transport = FakeTransport(::fixture).apply { requiresChange = true; failChange = true }
        val repo = repository(transport)
        repo.login("student", "initial-password", rememberPassword = true)
        val loginsBefore = transport.logins.get()
        val error = runCatching {
            repo.changePassword("initial-password", "new-password")
        }.exceptionOrNull() as SportsyunException
        assertEquals(SportsyunErrorKind.NETWORK, error.kind)
        assertEquals(loginsBefore, transport.logins.get())
        assertTrue(repo.hasSession)
        assertTrue(repo.needsInitialPasswordChange.value)
    }

    @Test fun autoLoginCancellationPropagates() = runBlocking {
        val transport = FakeTransport(::fixture).apply { requiresChange = true }
        val repo = repository(transport)
        repo.login("student", "initial-password", rememberPassword = true)
        repo.changePassword("initial-password", "new-password")
        transport.suspendLogin = true
        val job = launch {
            runCatching { repo.loginAfterPasswordChange("student", "new-password", true) }
        }
        repeat(10) { yield() }
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
    }

    @Test fun nativeChangePasswordUsesSessionThenClearsIt() = runBlocking {
        val transport = FakeTransport(::fixture).apply { requiresChange = true }
        val repo = repository(transport)
        repo.login("student", "initial-password", rememberPassword = true)
        repo.changePassword("initial-password", "new-password")
        assertEquals(listOf("initial-password" to "new-password"), transport.passwordChanges)
        assertEquals("student", transport.lastStudentId)
        assertFalse(repo.hasSession)
        assertFalse(repo.needsInitialPasswordChange.value)
        assertEquals(null, repo.savedPassword)
        val error = runCatching { repo.current() }.exceptionOrNull() as SportsyunException
        assertEquals(SportsyunErrorKind.AUTH, error.kind)
    }

    private class FakeTransport(private val fixtures: (String) -> String) : SportsyunTransport {
        val logins = AtomicInteger()
        val currentReads = AtomicInteger()
        val passwordChanges = mutableListOf<Pair<String, String>>()
        var lastStudentId = ""
        var failLogin = false
        var requiresChange = false
        var failChange = false
        var suspendLogin = false
        override suspend fun login(username: String, password: String): SportsyunSession {
            logins.incrementAndGet()
            if (suspendLogin) awaitCancellation()
            if (failLogin) throw SportsyunException(SportsyunErrorKind.AUTH, "登录失败")
            return SportsyunSession(mapOf("JSESSIONID" to "new"), requiresPasswordChange = requiresChange)
        }
        override suspend fun restore(session: SportsyunSession) {}
        override suspend fun changePassword(oldPassword: String, newPassword: String, studentId: String) {
            if (failChange) throw SportsyunException(SportsyunErrorKind.NETWORK, "网络连接失败")
            passwordChanges += oldPassword to newPassword
            lastStudentId = studentId
        }
        override suspend fun current(): String {
            if (currentReads.incrementAndGet() == 1) {
                throw SportsyunException(SportsyunErrorKind.AUTH, "过期")
            }
            kotlinx.coroutines.delay(30)
            return fixtures("current.html")
        }
        override suspend fun history() = fixtures("history.html")
        override suspend fun prescription() = fixtures("prescription.html")
        override suspend fun standards() = fixtures("standards.html")
    }

    private class FakeAccountState(initiallyLoggedIn: Boolean = true) {
        var account = Account(serviceId = SPORTSYUN_SERVICE_ID, username = "student", loggedIn = initiallyLoggedIn)
    }

    private fun repository(
        transport: SportsyunTransport,
        initialPassword: Boolean = false,
        accountState: FakeAccountState = FakeAccountState(),
        password: String? = "fake-password",
        savedSession: SportsyunSession? = SportsyunSession(mapOf("JSESSIONID" to "old")),
        initiallyLoggedIn: Boolean = true,
    ): SportsyunRepository {
        accountState.account = accountState.account.copy(loggedIn = initiallyLoggedIn)
        val manager = SportsyunSessionManager(
            preferences = object : SportsyunPreferences {
                var required = initialPassword
                override fun initialPasswordRequired() = required
                override fun setInitialPasswordRequired(value: Boolean) { required = value }
            },
            vault = object : SportsyunPasswordVault {
                var saved: String? = password
                override fun read() = saved
                override fun write(password: String) { saved = password }
                override fun clear() { saved = null }
            },
            sessionStore = object : SportsyunSessionStore {
                var saved: SportsyunSession? = savedSession
                override fun read() = saved
                override fun write(session: SportsyunSession) { saved = session }
                override fun clear() { saved = null }
            },
            transport = transport,
            accountProvider = { accountState.account },
        )
        return SportsyunRepository(manager)
    }

    private fun fixture(name: String): String {
        var dir = Path.of("").toAbsolutePath()
        repeat(6) {
            val candidate = dir.resolve("sportsyun-api/fixtures/$name")
            if (Files.isRegularFile(candidate)) return Files.readString(candidate)
            dir = dir.parent ?: return@repeat
        }
        error("找不到匿名测试样例 $name")
    }
}
