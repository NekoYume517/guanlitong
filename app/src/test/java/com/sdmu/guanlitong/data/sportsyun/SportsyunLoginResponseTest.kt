package com.sdmu.guanlitong.data.sportsyun

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 登录结果判定单测。
 *
 * 失败页样本按 2026-12-01 对真实站点使用虚构账号/密码登录后的匿名响应结构构造：
 * HTTP 200、同样的 head.jsp/left1.jsp frameset、外加 alert 错误与跳回 index.jsp 的脚本。
 * 不含任何真实账号、密码或个人数据。
 */
class SportsyunLoginResponseTest {

    @Test
    fun `wrong credentials page reusing student frames is not a login success`() {
        assertFalse(SportsyunLoginResponse.isStudentFramePage(FAILURE_PAGE))
        assertEquals("用户或者密码有误", SportsyunLoginResponse.errorMessage(FAILURE_PAGE))
    }

    @Test
    fun `plain error page without frames is rejected`() {
        val html = """
            <html><body><div class="error">用户名或密码不正确，请重新登录</div></body></html>
        """.trimIndent()
        assertFalse(SportsyunLoginResponse.isStudentFramePage(html))
        assertTrue(SportsyunLoginResponse.errorMessage(html).contains("不正确"))
    }

    @Test
    fun `student frameset without error script is accepted`() {
        val html = """
            <html><head><title>高校体质健康测试系统</title></head>
            <frameset id="allFrame" rows="70,*">
              <frame src="/student/common/head.jsp" name="menuFrame">
              <frame src="/student/common/left1.jsp" name="left">
            </frameset></html>
        """.trimIndent()
        assertTrue(SportsyunLoginResponse.isStudentFramePage(html))
        assertEquals("", SportsyunLoginResponse.errorMessage(html))
    }

    @Test
    fun `login form echo page is rejected even if it mentions student frames`() {
        val html = """
            <html><body>
            <form action="servlet/adminservlet" method="post">
              <input name="userName" value="000000000000">
              <input name="passwd" value="">
              <input name="operType" value="911">
            </form>
            <!-- /student/common/head.jsp -->
            </body></html>
        """.trimIndent()
        assertFalse(SportsyunLoginResponse.isStudentFramePage(html))
    }

    @Test
    fun `script redirect back to index page is rejected`() {
        val html = """
            <html><head><SCRIPT>
            window.location.href='/index.jsp'
            </SCRIPT></head>
            <frameset><frame src="/student/common/head.jsp"></frameset>
            </html>
        """.trimIndent()
        assertFalse(SportsyunLoginResponse.isStudentFramePage(html))
    }

    @Test
    fun `marker only in text does not count as frame evidence`() {
        val html = """
            <html><body>登录后请访问 /student/common/head.jsp</body></html>
        """.trimIndent()
        assertFalse(SportsyunLoginResponse.isStudentFramePage(html))
    }

    @Test
    fun `blank page is not accepted`() {
        assertFalse(SportsyunLoginResponse.isStudentFramePage(""))
        assertFalse(SportsyunLoginResponse.isStudentFramePage("<html><body></body></html>"))
        assertEquals("", SportsyunLoginResponse.errorMessage(""))
    }

    companion object {
        /** 真实错误页的匿名结构样本：虚构账号 000000000000，密码为占位串。 */
        private val FAILURE_PAGE = """
            <!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN">
            <HTML>
            <HEAD>
            <META http-equiv="Content-Type" content="text/html; charset=UTF-8">
            <META name="GENERATOR" content="IBM WebSphere Studio">
            <SCRIPT LANGUAGE="JavaScript">
            <!--
            alert("用户或者密码有误，请重新登录！");
            window.location.href='/index.jsp'
            //-->
            </SCRIPT>
            <title>高校体质健康测试系统</title>
            </head>
            <frameset id="allFrame" rows="70,*">
              <frame src="/student/common/head.jsp" name="menuFrame">
              <frameset id='mainframe' rows="*" cols="170,*">
                <frame src="/student/common/left1.jsp?userName=000000000000&passwd=placeholder" name="left">
                <frameset id="innerFrame" rows="11,*,16">
                  <frame src="/SportWeb/common/innerHead.htm">
                  <frame src="" name="main">
                  <frame src="/SportWeb/common/innerBottom.htm">
                </frameset>
              </frameset>
            </frameset>
            <noframes><body></body></noframes>
            </html>
        """.trimIndent()
    }
}
