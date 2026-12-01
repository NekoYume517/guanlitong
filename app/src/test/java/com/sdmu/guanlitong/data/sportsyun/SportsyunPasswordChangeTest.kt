package com.sdmu.guanlitong.data.sportsyun

import com.sdmu.guanlitong.ui.sportsyun.sportsyunPasswordValidationError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 体测「更改密码」页判定与结果解析。
 *
 * 样本按 2026-12-01 登录后真实页面的匿名结构构造：字段 oldpwd/newpwd/okpwd/password/xh/operType=301，
 * 成功与失败都在页面末尾追加 alert；学号使用虚构值，不含真实账号或密码。
 */
class SportsyunPasswordChangeTest {

    @Test
    fun `change page is detected by oldpwd and operType 301`() {
        assertTrue(SportsyunPasswordChange.isChangePage(CHANGE_PAGE))
        assertFalse(SportsyunPasswordChange.isChangePage("<html><body>普通页面</body></html>"))
        assertFalse(SportsyunPasswordChange.isChangePage(""))
    }

    @Test
    fun `success alert on change page is parsed`() {
        val result = SportsyunPasswordChange.result(CHANGE_PAGE + "<script>alert('修改密码成功！');</script>")
        assertTrue(result.success)
    }

    @Test
    fun `wrong old password alert is surfaced`() {
        val result = SportsyunPasswordChange.result(
            CHANGE_PAGE + "<script>alert('输入的原始密码不正确！');</script>",
        )
        assertFalse(result.success)
        assertTrue(result.message.contains("原始密码不正确"))
    }

    @Test
    fun `static validation alerts are ignored`() {
        // 页面自带的表单校验提示不能当成服务端失败原因。
        val result = SportsyunPasswordChange.result(CHANGE_PAGE)
        assertFalse(result.success)
        assertTrue(result.message.isBlank())
    }

    @Test
    fun `local validation matches page script rules`() {
        assertEquals("请输入原始密码", sportsyunPasswordValidationError("", "abcdef", "abcdef"))
        assertEquals("密码长度不能小于6位", sportsyunPasswordValidationError("old", "12345", "12345"))
        assertEquals("两次输入的密码不一样", sportsyunPasswordValidationError("old", "abcdef", "abcdeg"))
        assertNull(sportsyunPasswordValidationError("old", "abcdef", "abcdef"))
    }

    companion object {
        private val CHANGE_PAGE = """
            <html><head>
            <script>
            alert("请输入新密码！");
            alert("请确认新密码！");
            alert("您两次输入的密码不一样！");
            alert("密码长度不能小于6位");
            </script>
            </head><body>
            <form name="formone" method="POST" action="/servlet/adminservlet">
              <input type='password' name='oldpwd' id='oldpwd'>
              <input type='password' name='newpwd' id='newpwd'/>
              <input type='password' name='okpwd' id='okpwd'/>
              <input type="hidden" name="password">
              <input type="hidden" name="xh" value="000000000000">
              <input type="hidden" name="operType" value="301">
            </form>
            </body></html>
        """.trimIndent()
    }
}
