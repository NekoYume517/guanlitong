package com.sdmu.guanlitong.ui.account

import androidx.compose.runtime.Composable
import com.sdmu.guanlitong.ui.components.TransientFeedbackState
import com.sdmu.guanlitong.data.Account
import com.sdmu.guanlitong.data.AccountStore
import com.sdmu.guanlitong.data.SchoolService
import com.sdmu.guanlitong.data.jwxt.JwxtSource
import com.sdmu.guanlitong.ui.zhs.ZhsAccountSection

/**
 * 账号登录区所需的上下文。新增服务/插件只需注册一个 section，不再改 [AccountScreen] 的 `when`。
 */
data class AccountSectionScope(
    val service: SchoolService,
    val account: Account,
    val store: AccountStore,
    val serviceUrl: String,
    val jwxtSource: JwxtSource,
    val grabAccount: Account?,
    val grabUrl: String,
    val onOpenWeb: () -> Unit,
    val onOpenTimetable: (() -> Unit)?,
    val onOpenSportsyunPassword: () -> Unit,
    val onSportsyunLoginSuccess: () -> Unit,
    val onGrabLoginChanged: () -> Unit,
    /**
     * 登录区嵌在账号页里，没有自己的 Scaffold；退出登录、登录成功这类结果
     * 通过它弹到账号页底部的提示条上，而不是留在登录区里。
     */
    val feedback: TransientFeedbackState? = null,
)

typealias AccountSectionContent = @Composable (AccountSectionScope) -> Unit

/**
 * 账号登录区注册表：按 serviceId 提供专属登录界面。
 *
 * 未注册的服务由 [AccountScreen] 按 [SchoolService.loginMode] 走通用
 * 账密表单或网页入口——与原先的 `else` 分支行为一致。
 */
object AccountSections {
    private val providers = LinkedHashMap<String, AccountSectionContent>()

    @Synchronized
    fun register(serviceId: String, content: AccountSectionContent) {
        providers[serviceId] = content
    }

    @Synchronized
    fun unregister(serviceId: String) {
        providers.remove(serviceId)
    }

    @Synchronized
    fun providerFor(serviceId: String): AccountSectionContent? = providers[serviceId]

    init {
        register("sdgy") { scope ->
            SdgyLoginSection(account = scope.account, store = scope.store, feedback = scope.feedback)
        }
        register("pu") { scope ->
            PuLoginSection(service = scope.service, account = scope.account, store = scope.store, feedback = scope.feedback)
        }
        register("cx") { scope ->
            CxLoginSection(service = scope.service, account = scope.account, store = scope.store, feedback = scope.feedback)
        }
        register("zhs") { scope ->
            ZhsAccountSection(service = scope.service, account = scope.account, store = scope.store, feedback = scope.feedback)
        }
        register("sportsyun") { scope ->
            SportsyunAccountSection(
                account = scope.account,
                store = scope.store,
                onChangePassword = scope.onOpenSportsyunPassword,
                onLoginSuccess = scope.onSportsyunLoginSuccess,
                feedback = scope.feedback,
            )
        }
    }
}
