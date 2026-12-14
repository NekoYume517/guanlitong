package com.sdmu.guanlitong.data.jwxt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficialSelectionTest {

    @Test
    fun `解析 tab 与控制许可串`() {
        val html = """
            <html><body>
            <input type="hidden" id="firstKklxdm" value="01"/>
            <input type="hidden" id="firstXkkzId" value="NK"/>
            <input type="hidden" id="firstKklxmc" value="专业课"/>
            <input type="hidden" id="xkkz_xh" value="FB"/>
            <ul>
              <li><a id="tab_kklx_01_KZ1_2023_ZY1" onclick="query('01','KZ1','2023','ZY1','许可甲')">专业课</a></li>
              <li><a id="tab_kklx_02_KZ2_2023_ZY2" onclick="query('02','KZ2','2023','ZY2','许可乙')">公共选修课</a></li>
            </ul>
            </body></html>
        """.trimIndent()
        val tabs = parseSelectionTabsHtml(html)
        assertEquals(2, tabs.size)
        assertEquals("01", tabs[0].kklxdm)
        assertEquals("KZ1", tabs[0].xkkzId)
        assertEquals("专业课", tabs[0].name)
        assertEquals("2023", tabs[0].njdm)
        assertEquals("ZY1", tabs[0].zyh)
        // onclick 第 5 个单引号参数是 tab 专属许可串。
        assertEquals("许可甲", tabs[0].controlOrder)
        assertEquals("许可乙", tabs[1].controlOrder)
    }

    @Test
    fun `没有 tab 时回退 first 参数`() {
        val html = """
            <input type="hidden" name="firstKklxdm" value="03">
            <input type="hidden" name="firstXkkzId" value="KZ9">
            <input type="hidden" name="firstKklxmc" value="通识课">
        """.trimIndent()
        val tabs = parseSelectionTabsHtml(html)
        assertEquals(1, tabs.size)
        assertEquals("03", tabs[0].kklxdm)
        assertEquals("KZ9", tabs[0].xkkzId)
        assertEquals("通识课", tabs[0].name)
    }

    @Test
    fun `hidden 字段解析兼容属性顺序与单双引号`() {
        val html = """
            <input name="adzxk" value="0" type="hidden">
            <input type='hidden' id='rkxx' value='abc'>
            <input type="text" name="ignored" value="x">
            <input type="hidden" name="empty">
        """.trimIndent()
        val fields = parseHiddenFields(html)
        assertEquals("0", fields["adzxk"])
        assertEquals("abc", fields["rkxx"])
        assertFalse(fields.containsKey("ignored"))
        assertEquals("", fields["empty"])
    }

    @Test
    fun `分页从第一页零起点`() {
        assertEquals(0 to 50, selectionPageRange(1))
        assertEquals(51 to 100, selectionPageRange(2))
        assertEquals(101 to 150, selectionPageRange(3))
        // 非法页码按第 1 页处理。
        assertEquals(0 to 50, selectionPageRange(0))
    }

    @Test
    fun `课程解析保留官方类型与班级`() {
        val json = org.json.JSONArray(
            """
            [{"kch_id":"K1","kch":"B1","kcmc":"高等数学","xf":"4","kklxdm":"01",
              "cxbj":"0","fxbj":"0","jxb_list":[{"jxb_id":"J1","do_jxb_id":"D1","jxbrl":"60","yxzrs":"20"}]}]
            """.trimIndent(),
        )
        val courses = parseSelectionCourses(json)
        assertEquals("01", courses[0].kklxdm)
        assertEquals("J1", courses[0].classes[0].jxbId)
        assertTrue(courses[0].classes[0].canSelect)
    }
}
