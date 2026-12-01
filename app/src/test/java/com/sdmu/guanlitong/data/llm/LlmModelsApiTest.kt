package com.sdmu.guanlitong.data.llm

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** `/models` 响应纯解析：顶层 name/input_modalities 优先、上下文固定 128K；不联网。 */
class LlmModelsApiTest {

    private val payload = JSONObject(
        """
        {"data":[
          {"id":"deepseek-flash","name":"DeepSeek-V4.1-Flash","display_name":"旧名",
           "input_modalities":["text","image"],"context_window":131072},
          {"id":"deepseek-v4-pro","name":"DeepSeek V4 Pro","display_name":"旧名 Pro",
           "input_modalities":["text"],"context_window":64000},
          {"id":"legacy-model","display_name":"Legacy",
           "architecture":{"input_modalities":["text","image"]}},
          {"id":"conflict-model","name":"Conflict","input_modalities":["text"],
           "architecture":{"input_modalities":["text","image"]}},
          {"id":"bare-model"},
          {"name":"no-id","input_modalities":["text","image"]}
        ]}
        """.trimIndent(),
    )

    @Test
    fun parsesTopLevelFieldsAndDropsEntriesWithoutId() {
        val models = LlmModelsApi.parseModelsPayload(payload, LlmProviders.DEEPSEEK_ID)
        assertEquals("没有 id 的条目必须丢弃", 5, models.size)

        val flash = models.first { it.id == "deepseek-flash" }
        assertEquals("顶层 name 优先于 display_name", "DeepSeek-V4.1-Flash", flash.displayName)
        assertTrue(flash.supportsVision)
        assertEquals("不读取厂商 context_window", 128_000, flash.contextWindow)

        val pro = models.first { it.id == "deepseek-v4-pro" }
        assertEquals("DeepSeek V4 Pro", pro.displayName)
        assertFalse(pro.supportsVision)
        assertEquals(128_000, pro.contextWindow)
    }

    @Test
    fun fallsBackToDisplayNameAndArchitectureModalities() {
        val models = LlmModelsApi.parseModelsPayload(payload, LlmProviders.CUSTOM_ID)
        val legacy = models.first { it.id == "legacy-model" }
        assertEquals("没有 name 时用 display_name", "Legacy", legacy.displayName)
        assertTrue("兼容 architecture.input_modalities", legacy.supportsVision)
    }

    @Test
    fun topLevelModalitiesWinOverArchitecture() {
        val models = LlmModelsApi.parseModelsPayload(payload, LlmProviders.CUSTOM_ID)
        val conflict = models.first { it.id == "conflict-model" }
        assertFalse("顶层明确只给 text 时不得回退 architecture", conflict.supportsVision)
    }

    @Test
    fun bareModelKeepsIdAsDisplayNameAndNoVision() {
        val models = LlmModelsApi.parseModelsPayload(payload, LlmProviders.CUSTOM_ID)
        val bare = models.first { it.id == "bare-model" }
        assertEquals("bare-model", bare.displayName)
        assertFalse(bare.supportsVision)
        assertEquals(128_000, bare.contextWindow)
    }

    @Test
    fun missingDataOrEmptyListReturnsEmpty() {
        assertTrue(LlmModelsApi.parseModelsPayload(JSONObject("{}"), "").isEmpty())
        assertTrue(
            LlmModelsApi.parseModelsPayload(JSONObject("""{"data":[]}"""), "").isEmpty(),
        )
    }
}
