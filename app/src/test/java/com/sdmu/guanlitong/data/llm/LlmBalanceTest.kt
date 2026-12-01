package com.sdmu.guanlitong.data.llm

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** DeepSeek 余额响应纯解析；全部虚构数据，不联网。 */
class LlmBalanceTest {

    @Test
    fun parsesCnyAndKeepsAmountsAsStrings() {
        val json = JSONObject(
            """{"is_available":true,"balance_infos":[
               {"currency":"CNY","total_balance":"10.05","granted_balance":"0.00","topped_up_balance":"10.05"}
            ]}""",
        )
        val result = LlmBalanceApi.parseBalance(json) as LlmBalanceResult.Success
        assertEquals("CNY", result.balance.currency)
        assertEquals("10.05", result.balance.total)
        assertEquals("0.00", result.balance.granted)
        assertEquals("10.05", result.balance.toppedUp)
        assertTrue(result.balance.isAvailable)
    }

    @Test
    fun parsesUsd() {
        val json = JSONObject(
            """{"is_available":false,"balance_infos":[
               {"currency":"USD","total_balance":"1.23","granted_balance":"0.23","topped_up_balance":"1.00"}
            ]}""",
        )
        val result = LlmBalanceApi.parseBalance(json) as LlmBalanceResult.Success
        assertEquals("USD", result.balance.currency)
        assertEquals("1.23", result.balance.total)
        assertEquals(false, result.balance.isAvailable)
    }

    @Test
    fun prefersCnyOverFirstEntry() {
        val json = JSONObject(
            """{"is_available":true,"balance_infos":[
               {"currency":"USD","total_balance":"1.00","granted_balance":"0","topped_up_balance":"1.00"},
               {"currency":"CNY","total_balance":"10.05","granted_balance":"0.00","topped_up_balance":"10.05"}
            ]}""",
        )
        val result = LlmBalanceApi.parseBalance(json) as LlmBalanceResult.Success
        assertEquals("CNY", result.balance.currency)
        assertEquals("10.05", result.balance.total)
    }

    @Test
    fun formatMoneyRoundsToTwoDecimals() {
        assertEquals("¥9.94", formatMoney("CNY", "9.936739900000000"))
        assertEquals("¥10.05", formatMoney("CNY", "10.05"))
        assertEquals("\$1.01", formatMoney("USD", "1.005"))
        assertEquals("JPY 100.00", formatMoney("JPY", "100"))
        assertEquals("¥0.00", formatMoney("CNY", "0"))
        assertNull("非法金额不显示", formatMoney("CNY", "abc"))
        assertNull(formatMoney("CNY", ""))
    }

    @Test
    fun amountStringDoesNotLosePrecision() {
        val precise = "10.050000000000001"
        val json = JSONObject(
            """{"is_available":true,"balance_infos":[
               {"currency":"CNY","total_balance":"$precise","granted_balance":"0","topped_up_balance":"1"}
            ]}""",
        )
        val result = LlmBalanceApi.parseBalance(json) as LlmBalanceResult.Success
        assertEquals(precise, result.balance.total)
    }

    @Test
    fun emptyBalanceInfosFails() {
        val result = LlmBalanceApi.parseBalance(JSONObject("""{"balance_infos":[]}"""))
        assertTrue(result is LlmBalanceResult.Failure)
        assertTrue((result as LlmBalanceResult.Failure).message.isNotBlank())
    }

    @Test
    fun missingBalanceInfosOrInvalidStructureFails() {
        assertTrue(LlmBalanceApi.parseBalance(JSONObject("{}")) is LlmBalanceResult.Failure)
        assertTrue(
            LlmBalanceApi.parseBalance(JSONObject("""{"balance_infos":"oops"}"""))
                is LlmBalanceResult.Failure,
        )
        assertTrue(
            LlmBalanceApi.parseBalance(JSONObject("""{"balance_infos":[true]}"""))
                is LlmBalanceResult.Failure,
        )
    }

    @Test
    fun missingCurrencyOrTotalFails() {
        val missingCurrency = LlmBalanceApi.parseBalance(
            JSONObject(
                """{"balance_infos":[{"total_balance":"10.05","granted_balance":"0","topped_up_balance":"10.05"}]}""",
            ),
        )
        assertTrue(missingCurrency is LlmBalanceResult.Failure)

        val missingTotal = LlmBalanceApi.parseBalance(
            JSONObject(
                """{"balance_infos":[{"currency":"CNY","granted_balance":"0","topped_up_balance":"10.05"}]}""",
            ),
        )
        assertTrue(missingTotal is LlmBalanceResult.Failure)
    }
}
