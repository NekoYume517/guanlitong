package com.sdmu.guanlitong.data.sdgy

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SdgyPasswordResetProtocolTest {

    @Test
    fun `update secret url requires password reset but blank or null does not`() {
        assertEquals(
            "https://example.invalid/fictional-reset",
            SdgyPasswordResetProtocol.requiredResetUrl(
                JSONObject().put("updateSecret_url", "https://example.invalid/fictional-reset"),
            ),
        )
        assertNull(SdgyPasswordResetProtocol.requiredResetUrl(JSONObject().put("updateSecret_url", "")))
        assertNull(SdgyPasswordResetProtocol.requiredResetUrl(JSONObject().put("updateSecret_url", JSONObject.NULL)))
        assertNull(SdgyPasswordResetProtocol.requiredResetUrl(JSONObject()))
    }

    @Test
    fun `request uses official path and old new confirmation field names`() {
        val body = SdgyPasswordResetProtocol.requestBody(
            oldPassword = "fictional-old-password",
            newPassword = "fictional-new-password",
            confirmation = "fictional-new-password",
        )

        assertEquals("/mobileapi_ydxy/api/user/changePasswByOldPassw", SdgyConst.PATH_PASSWORD_RESET)
        assertEquals("fictional-old-password", body.getString("passw"))
        assertEquals("fictional-new-password", body.getString("passwNew"))
        assertEquals("fictional-new-password", body.getString("passwNewAgain"))
        assertEquals(3, body.length())
    }

    @Test
    fun `new password needs six characters and matching confirmation`() {
        assertEquals(
            "请输入旧密码",
            SdgyPasswordResetProtocol.validationError("", "valid-new", "valid-new"),
        )
        assertEquals(
            "新密码至少 6 位",
            SdgyPasswordResetProtocol.validationError("old", "12345", "12345"),
        )
        assertEquals(
            "两次输入的新密码不一致",
            SdgyPasswordResetProtocol.validationError("old", "123456", "654321"),
        )
        assertNull(SdgyPasswordResetProtocol.validationError("old", "123456", "123456"))
    }

    @Test
    fun `invalid request fails locally instead of building a payload`() {
        val error = runCatching {
            SdgyPasswordResetProtocol.requestBody("old", "12345", "12345")
        }.exceptionOrNull()

        assertTrue(error is SdgyException)
        assertEquals("新密码至少 6 位", error?.message)
    }

    @Test
    fun `success decrypts data and parses json object`() {
        val result = SdgyPasswordResetProtocol.parseResponse(
            JSONObject().put("code", 0).put("msg", "success").put("data", "sealed").toString(),
            decrypt = { data ->
                assertEquals("sealed", data)
                """{"changed":true}"""
            },
        )

        assertTrue((result as JSONObject).getBoolean("changed"))
    }

    @Test
    fun `success can have an empty data body or a json array`() {
        val empty = SdgyPasswordResetProtocol.parseResponse("""{"code":0}""") {
            error("Empty data must not be decrypted")
        }
        assertEquals(0, (empty as JSONObject).length())

        val array = SdgyPasswordResetProtocol.parseResponse("""{"code":0,"data":"sealed"}""") {
            """[{"id":1}]"""
        }
        assertEquals(1, (array as JSONArray).getJSONObject(0).getInt("id"))
    }

    @Test
    fun `password errors preserve service code and message without decrypting data`() {
        for (code in 1020..1024) {
            val error = runCatching {
                SdgyPasswordResetProtocol.parseResponse(
                    JSONObject().put("code", code).put("msg", "fictional-error-$code").toString(),
                ) {
                    error("Failed response must not be decrypted")
                }
            }.exceptionOrNull()

            assertTrue(error is SdgyException)
            assertEquals("fictional-error-$code", error?.message)
            assertEquals(code.toString(), (error as SdgyException).code)
        }
    }

    @Test
    fun `malformed and undecryptable responses have a safe readable error`() {
        for (body in listOf("not-json", """{"code":0,"data":"sealed"}""")) {
            val error = runCatching {
                SdgyPasswordResetProtocol.parseResponse(body) {
                    if (body == "not-json") fail("Malformed envelope must not be decrypted")
                    "also-not-json"
                }
            }.exceptionOrNull()

            assertEquals("山管服务器返回了无法识别的数据", error?.message)
        }

        val decryptionError = runCatching {
            SdgyPasswordResetProtocol.parseResponse("""{"code":0,"data":"sealed"}""") {
                throw IllegalArgumentException("fictional-decryption-failure")
            }
        }.exceptionOrNull()
        assertEquals("山管服务器返回了无法识别的数据", decryptionError?.message)
    }
}
