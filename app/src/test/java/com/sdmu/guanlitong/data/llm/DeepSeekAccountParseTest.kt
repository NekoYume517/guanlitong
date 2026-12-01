package com.sdmu.guanlitong.data.llm

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** DeepSeek 官方账号响应纯解析；全部虚构，不联网、不含真实 token。 */
class DeepSeekAccountParseTest {

    @Test
    fun parsesAuthInitAttempt() {
        val root = JSONObject(
            """{"code":0,"data":{"biz_code":0,"biz_data":{
               "authorize_url":"https://platform.deepseek.com/authorize?x=1",
               "authorize_id":"aid-1","expires_in":600}}}""",
        )
        val result = DeepSeekAccountApi.parseAuthInit(
            root = root,
            verifier = "verifier-1",
            state = "state-1",
            redirectUri = "http://127.0.0.1:5000/oauth/callback",
            nowMillis = 1000L,
        ) as DeepSeekResult.Success
        assertEquals("https://platform.deepseek.com/authorize?x=1", result.value.authorizeUrl)
        assertEquals("aid-1", result.value.authorizeId)
        assertEquals("verifier-1", result.value.verifier)
        assertEquals("state-1", result.value.state)
        assertEquals("http://127.0.0.1:5000/oauth/callback", result.value.redirectUri)
        assertEquals(601_000L, result.value.expiresAt)
    }

    @Test
    fun nonZeroBusinessCodeFails() {
        val root = JSONObject(
            """{"code":0,"data":{"biz_code":40003,"biz_msg":"登录已失效"}}""",
        )
        val result = DeepSeekAccountApi.parseAuthInit(
            root = root,
            verifier = "v",
            state = "s",
            redirectUri = "http://127.0.0.1:5000/oauth/callback",
            nowMillis = 0L,
        )
        assertTrue(result is DeepSeekResult.Failure)
        result as DeepSeekResult.Failure
        assertEquals("登录已失效", result.message)
        assertTrue("40003 视为 token 失效语义", result.authInvalid)
    }

    @Test
    fun unauthorizedDetectionCovers401AndTopLevelCode() {
        assertTrue(DeepSeekAccountApi.isUnauthorized(401, null))
        assertTrue(
            DeepSeekAccountApi.isUnauthorized(200, JSONObject("""{"code":40003}""")),
        )
        assertFalse(
            DeepSeekAccountApi.isUnauthorized(
                200,
                JSONObject("""{"code":0,"data":{"biz_code":0}}"""),
            ),
        )
    }

    @Test
    fun parsesExchangeWithOptionalUser() {
        val root = JSONObject(
            """{"code":0,"data":{"biz_code":0,"biz_data":{
               "token":"fake-token-for-test",
               "user":{"id":123,"email":"a@example.com","id_profile":{"name":"小 D","picture":"https://img.example/x.png"}}}}}""",
        )
        val result = DeepSeekAccountApi.parseExchange(root) as DeepSeekResult.Success
        assertEquals("fake-token-for-test", result.value.token)
        assertEquals("123", result.value.user?.id)
        assertEquals("a@example.com", result.value.user?.email)
        assertEquals("小 D", result.value.user?.name)
        assertEquals("https://img.example/x.png", result.value.user?.picture)
    }

    @Test
    fun exchangeWithoutTokenFails() {
        val root = JSONObject("""{"code":0,"data":{"biz_code":0,"biz_data":{"user":{}}}}""")
        assertTrue(DeepSeekAccountApi.parseExchange(root) is DeepSeekResult.Failure)
    }

    @Test
    fun parsesProfileAndMasksContact() {
        val root = JSONObject(
            """{"code":0,"data":{"biz_code":0,"biz_data":{"user":{
               "id":"u1","email":"user@example.com","mobile":"13900000000","mobile_number":"13800001234",
               "id_profile":{"name":"张三","picture":"https://img.example/avatar.png"}}}}}""",
        )
        val user = (DeepSeekAccountApi.parseProfile(root) as DeepSeekResult.Success).value
        assertEquals("u1", user.id)
        assertEquals("138", user.maskedContact.take(3))
        assertEquals("138****1234", user.maskedContact)
        assertEquals("张三", user.displayName)
        assertEquals("张", user.initial)
    }

    @Test
    fun parsesBalanceAndKeepsAmountStrings() {
        val root = JSONObject(
            """{"code":0,"data":{"biz_code":0,"biz_data":{
               "normal_wallets":[
                 {"currency":"USD","balance":"1.00"},
                 {"currency":"CNY","balance":"10.05"}],
               "bonus_wallets":[{"currency":"CNY","balance":"0.50"}]}}}""",
        )
        val balance = (DeepSeekAccountApi.parseBalance(root) as DeepSeekResult.Success).value
        assertEquals("10.05", balance.preferredNormal()?.balance)
        assertEquals("¥10.05", balance.preferredNormal()?.amountText())
        assertEquals("0.50", balance.preferredBonus()?.balance)
        assertEquals("赠送额度优先 CNY", "CNY", balance.preferredBonus()?.currency)
    }

    @Test
    fun missingWalletsFails() {
        val root = JSONObject("""{"code":0,"data":{"biz_code":0,"biz_data":{}}}""")
        assertTrue(DeepSeekAccountApi.parseBalance(root) is DeepSeekResult.Failure)
    }
}
