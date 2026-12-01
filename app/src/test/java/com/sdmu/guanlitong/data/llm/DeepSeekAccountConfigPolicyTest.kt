package com.sdmu.guanlitong.data.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 多账号 upsert 决策、满槽与按 accountId 删除隔离；纯 JVM。 */
class DeepSeekAccountConfigPolicyTest {

    private fun config(
        id: String,
        providerId: String = LlmProviders.CUSTOM_ID,
        kind: LlmCredentialKind = LlmCredentialKind.API_KEY,
        accountId: String? = null,
    ): LlmConfig = LlmConfig(
        id = id,
        providerId = providerId,
        name = id,
        baseUrl = "https://example.com/v1",
        model = "m",
        apiKeyMasked = "••••0000",
        credentialKind = kind,
        accountId = accountId,
    )

    private fun account(id: String, accountId: String?): LlmConfig = config(
        id = id,
        providerId = LlmProviders.DEEPSEEK_ACCOUNT_ID,
        kind = LlmCredentialKind.DEEPSEEK_ACCOUNT,
        accountId = accountId,
    )

    @Test
    fun sameAccountUpdatesInsteadOfAdding() {
        assertEquals(
            DeepSeekAccountUpsertPlan.UpdateExisting,
            planDeepSeekAccountUpsert(listOf("A"), "A", totalConfigs = 3),
        )
        assertEquals(
            DeepSeekAccountUpsertPlan.UpdateExisting,
            planDeepSeekAccountUpsert(listOf(null), null, totalConfigs = 1),
        )
    }

    @Test
    fun differentAccountIdCreatesNewConfig() {
        assertEquals(
            DeepSeekAccountUpsertPlan.CreateNew,
            planDeepSeekAccountUpsert(listOf("A"), "B", totalConfigs = 2),
        )
        assertEquals(
            DeepSeekAccountUpsertPlan.CreateNew,
            planDeepSeekAccountUpsert(emptyList(), "A", totalConfigs = 0),
        )
    }

    @Test
    fun fullSlotsForNewAccountReturnsFull() {
        assertEquals(
            DeepSeekAccountUpsertPlan.Full,
            planDeepSeekAccountUpsert(listOf("A"), "B", totalConfigs = 5),
        )
    }

    @Test
    fun deletionTargetsOnlyTheMatchingAccount() {
        val configs = listOf(
            config("plain"),
            account("official-a", "A"),
            account("official-b", "B"),
        )
        assertEquals("official-a", deepSeekAccountConfigId(configs, "A"))
        assertEquals("official-b", deepSeekAccountConfigId(configs, "B"))
        assertNull(deepSeekAccountConfigId(configs, "C"))

        val afterDeleteA = configs.filterNot { it.id == "official-a" }
        assertNull(deepSeekAccountConfigId(afterDeleteA, "A"))
        assertEquals("official-b", deepSeekAccountConfigId(afterDeleteA, "B"))
    }
}
