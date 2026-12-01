package com.sdmu.guanlitong.data.llm

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 大模型配置的纯 JVM 单测：槽位上限、脱敏与表单校验。
 * 不触碰 Android、Keystore 或网络；密钥全部使用虚构值。
 */
class LlmConfigPolicyTest {

    @Test
    fun slotsAreCappedAtFive() {
        assertTrue("空列表可以添加", LlmConfigPolicy.canAdd(0))
        assertTrue("第 5 个槽位仍可添加", LlmConfigPolicy.canAdd(LlmConfigPolicy.MAX_SLOTS - 1))
        assertFalse("满 5 个后拒绝新增", LlmConfigPolicy.canAdd(LlmConfigPolicy.MAX_SLOTS))
        assertFalse("超出上限也不会放行", LlmConfigPolicy.canAdd(LlmConfigPolicy.MAX_SLOTS + 3))
        assertEquals("槽位上限固定为 5", 5, LlmConfigPolicy.MAX_SLOTS)
    }

    @Test
    fun maskingKeepsOnlyTheTail() {
        assertEquals("长密钥保留末 4 位", "••••0000", LlmConfigPolicy.maskKey("sk-test-0000"))
        assertEquals("末 4 位取自原串", "••••abcd", LlmConfigPolicy.maskKey("abcdefghijabcd"))
        assertEquals("短密钥整串遮蔽，不泄露全部", "••••", LlmConfigPolicy.maskKey("sk12"))
        assertEquals("恰好 4 位也整串遮蔽", "••••", LlmConfigPolicy.maskKey("abcd"))
        assertEquals("空密钥没有脱敏值", "", LlmConfigPolicy.maskKey("   "))
        assertFalse(
            "脱敏结果不得包含原文",
            LlmConfigPolicy.maskKey("sk-secret-9999").contains("secret"),
        )
    }

    @Test
    fun baseUrlTrimsWhitespaceAndTrailingSlash() {
        assertEquals("https://api.deepseek.com/v1", LlmConfigPolicy.normalizeBaseUrl("  https://api.deepseek.com/v1/  "))
        assertEquals("https://api.example.com", LlmConfigPolicy.normalizeBaseUrl("https://api.example.com//"))
    }

    @Test
    fun presetOnlyValidatesModelAndKey() {
        val preset = LlmProviders.deepSeek
        val ok = LlmConfigPolicy.validate(
            custom = false,
            name = "",
            baseUrl = "",
            model = preset.defaultModel,
            apiKey = "sk-test-0000",
            requireApiKey = true,
        )
        assertFalse("预设不需要名称与地址，应通过", ok.hasError)

        val missing = LlmConfigPolicy.validate(
            custom = false,
            name = "",
            baseUrl = "",
            model = "  ",
            apiKey = "",
            requireApiKey = true,
        )
        assertNotNull("模型为空必须报错", missing.model)
        assertNotNull("新增时密钥为空必须报错", missing.apiKey)
        assertNull("预设不校验名称", missing.name)
        assertNull("预设不校验地址", missing.baseUrl)
    }

    @Test
    fun customProviderRequiresNameAndHttpsOrHttpUrl() {
        val bad = LlmConfigPolicy.validate(
            custom = true,
            name = " ",
            baseUrl = "api.example.com/v1",
            model = "gpt-x",
            apiKey = "sk-test-0000",
            requireApiKey = true,
        )
        assertNotNull("自定义厂商必须有名称", bad.name)
        assertNotNull("缺少协议头的地址不合法", bad.baseUrl)

        val good = LlmConfigPolicy.validate(
            custom = true,
            name = "OpenAI",
            baseUrl = "http://10.0.2.2:8080/v1",
            model = "gpt-x",
            apiKey = "sk-test-0000",
            requireApiKey = true,
        )
        assertFalse("合法自定义配置应通过", good.hasError)
    }

    @Test
    fun editingAllowsBlankKeyToKeepTheOldOne() {
        val errors = LlmConfigPolicy.validate(
            custom = false,
            name = "",
            baseUrl = "",
            model = "deepseek-flash",
            apiKey = "",
            requireApiKey = false,
        )
        assertNull("编辑时留空密钥表示沿用", errors.apiKey)
        assertFalse(errors.hasError)
    }

    @Test
    fun deepSeekPresetUsesTheAgreedDefaults() {
        val deepSeek = LlmProviders.byId(LlmProviders.DEEPSEEK_ID)
        assertNotNull("预设目录应包含 DeepSeek", deepSeek)
        assertEquals("deepseek", deepSeek!!.id)
        assertEquals("默认模型固定", "deepseek-flash", deepSeek.defaultModel)
        assertEquals("Base URL 固定", "https://api.deepseek.com/v1", deepSeek.baseUrl)
        assertEquals("预设顺序为 DeepSeek、官方账号、OpenCode Go", 3, LlmProviders.presets.size)
        assertEquals(LlmProviders.DEEPSEEK_ID, LlmProviders.presets[0].id)
        assertEquals(LlmProviders.DEEPSEEK_ACCOUNT_ID, LlmProviders.presets[1].id)
        assertEquals(LlmProviders.OPENCODE_GO_ID, LlmProviders.presets[2].id)
    }

    @Test
    fun openCodeGoPresetUsesDocumentedDefaults() {
        val opencode = LlmProviders.byId(LlmProviders.OPENCODE_GO_ID)
        assertNotNull(opencode)
        assertEquals("OpenCode Go", opencode!!.displayName)
        assertEquals("https://opencode.ai/inference/go/openai/v1", opencode.baseUrl)
        assertEquals("默认模型交给用户获取或手填", "", opencode.defaultModel)
        assertEquals(
            LlmApiFormat.CHAT_COMPLETIONS,
            LlmProviders.defaultApiFormat(LlmProviders.OPENCODE_GO_ID),
        )
    }

    @Test
    fun configNameIsEditableForEveryProvider() {
        val preset = LlmConfig(
            id = "id",
            providerId = LlmProviders.DEEPSEEK_ID,
            name = "我的 DeepSeek",
            baseUrl = "https://api.deepseek.com/v1",
            model = "deepseek-flash",
            apiKeyMasked = "••••0000",
        )
        assertEquals("我的 DeepSeek", preset.displayName)
        assertEquals("DeepSeek", preset.copy(name = "").displayName)
        assertNull(
            LlmConfigPolicy.validate(
                custom = false,
                name = "我的 DeepSeek",
                baseUrl = "",
                model = "deepseek-flash",
                apiKey = "sk-test-0000",
                requireApiKey = true,
            ).name,
        )
        assertNotNull(
            LlmConfigPolicy.validate(
                custom = false,
                name = "名".repeat(41),
                baseUrl = "",
                model = "deepseek-flash",
                apiKey = "sk-test-0000",
                requireApiKey = true,
            ).name,
        )
    }

    @Test
    fun configProjectionExposesNoPlainKey() {
        val config = LlmConfig(
            id = "id-1",
            providerId = LlmProviders.DEEPSEEK_ID,
            name = "DeepSeek",
            baseUrl = "https://api.deepseek.com/v1",
            model = "deepseek-flash",
            apiKeyMasked = "••••0000",
        )
        assertEquals("预设展示名来自目录", "DeepSeek", config.displayName)
        assertEquals("首字母标记固定", "D", config.initial)
        assertTrue("有脱敏值即视为已保存密钥", config.hasApiKey)
        assertFalse("预设不是自定义厂商", config.isCustom)
    }

    @Test
    fun disableReasoningDefaultsToFalseForOldConfigs() {
        val old = LlmConfig(
            id = "old",
            providerId = LlmProviders.DEEPSEEK_ID,
            name = "DeepSeek",
            baseUrl = "https://api.deepseek.com/v1",
            model = "deepseek-flash",
            apiKeyMasked = "••••0000",
        )
        assertFalse("旧配置投影默认不取消思考", old.disableReasoning)
        assertTrue("新配置可以显式打开", old.copy(disableReasoning = true).disableReasoning)

        // 落盘 JSON 缺字段或字段为 null 时都回退 false，true 才生效。
        assertFalse(parseDisableReasoning(JSONObject()))
        assertFalse(parseDisableReasoning(JSONObject().put("disableReasoning", JSONObject.NULL)))
        assertTrue(parseDisableReasoning(JSONObject().put("disableReasoning", true)))
        assertFalse(parseDisableReasoning(JSONObject().put("disableReasoning", false)))
    }
}