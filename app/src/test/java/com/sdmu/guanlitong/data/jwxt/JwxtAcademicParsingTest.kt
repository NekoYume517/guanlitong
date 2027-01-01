package com.sdmu.guanlitong.data.jwxt

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 学业、重修、教学计划、教材和个人信息的纯解析测试；全部是虚构响应，不连网。 */
class JwxtAcademicParsingTest {

    // ── 学业情况 ────────────────────────────────

    private val statusHtml = """
        <html><body>
        <div style="color:red;"><font color="red">张三&nbsp;同学，您的课程修读情况如下：</font></div>
        <div>平均学分绩点(GPA)：<span style="color:
            red;">3.42
        </span></div>
        <div>统计时间：2026-11-29 08:00:00</div>
        <script>
        var s = '';
        s += "<li><a href='#' data-content='通识教育'>通识</a>";
        s += "<input type='hidden' fxfyqjd_id='' xfyqjd_id='N1' yqzdxf='10' yxxf='4' sftg='0'/>";
        s += "<li><a href='#' data-content='人文社科'>人文</a>";
        s += "<input type='hidden' fxfyqjd_id='N1' xfyqjd_id='N2' yqzdxf='6' yxxf='6' sftg='1'/>";
        s += "<li><a href='#' data-content='专业课程'>专业</a>";
        s += "<input type='hidden' fxfyqjd_id='' xfyqjd_id='N3' yqzdxf='20' yxxf='5' sftg='0'/>";
        </script></body></html>
    """.trimIndent()

    @Test fun readsStudentHeaderAndCreditTree() {
        val status = JwxtAcademicParsing.academicStatus(statusHtml)
        assertEquals("张三", status.studentName)
        assertEquals("3.42", status.gpa)
        assertEquals("2026-11-29 08:00:00", status.statTime)
        assertEquals(2, status.nodes.size)
        assertEquals(listOf("通识教育", "专业课程"), status.nodes.map { it.name })
        assertEquals(10.0, status.nodes[0].required, 0.001)
        assertEquals(4.0, status.nodes[0].earned, 0.001)
        assertFalse(status.nodes[0].passed)
        assertEquals(1, status.nodes[0].children.size)
        assertEquals("N1", status.nodes[0].children[0].parentId)
        assertTrue(status.nodes[0].children[0].passed)
        // 总完成度只累加顶层要求，子节点已经算在父节点里。
        assertEquals(30.0, status.totalRequired, 0.001)
        assertEquals(9.0, status.totalEarned, 0.001)
    }

    @Test fun academicNamesIgnoreJsConcatenationResidue() {
        // 官方页面由 JS 拼接渲染：<p class='title1'>" + 不是名字，真正的名字在 data-content 里。
        val html = """
            <script>
            s += "<li><a href='#' data-content='培养方案完成度'>";
            s += "<p class='title1'>" +
            s += "<input type='hidden' fxfyqjd_id='' xfyqjd_id='R1' yqzdxf='158' yxxf='65' sftg='0'/>";
            s += "<li><a href='#' data-content='通识必修课'>";
            s += "<p class='title1'>" +
            s += "<input type='hidden' fxfyqjd_id='R1' xfyqjd_id='R2' yqzdxf='54' yxxf='34' sftg='0'/>";
            </script>
        """.trimIndent()
        val status = JwxtAcademicParsing.academicStatus(html)
        assertEquals("培养方案完成度", status.nodes.single().name)
        assertEquals("通识必修课", status.nodes.single().children.single().name)
        assertTrue(status.nodes.none { it.name == "\" +" })
    }

    @Test fun academicNameFallsBackToTheNextLineJsText() {
        // 名字在 hidden input 之后、且被包在 JS 字符串里时，取下一行的文本并清理引号与加号。
        val html = """
            <script>
            s += "<input type='hidden' fxfyqjd_id='' xfyqjd_id='S1' yqzdxf='30' yxxf='21' sftg='0'/>" +
            "<p class='title1'>" +
            " + "通识选修课" + " +
            "</p>" +
            </script>
        """.trimIndent()
        val status = JwxtAcademicParsing.academicStatus(html)
        assertEquals("通识选修课", status.nodes.single().name)
    }

    @Test fun requirementNodesUseTheSameSyntaxWithoutPageHeader() {
        val nodes = JwxtAcademicParsing.creditNodes(statusHtml)
        assertEquals(setOf("N1", "N2", "N3"), nodes.map { it.id }.toSet())
    }

    @Test fun grabTreeIsReadAsIs() {
        val json = JSONObject(
            """{"success":true,"student_name":"李四","gpa":"3.9","stat_time":"2026-11-01",
               "tree":[{"id":"A","name":"专业课","required_credits":20,"earned_credits":12,"passed":false,
                        "children":[{"id":"A1","name":"必修","required_credits":10,"earned_credits":10,"passed":true}]}]}""",
        )
        val tree = JwxtAcademicParsing.creditTree(json)
        assertEquals(1, tree.size)
        assertEquals("专业课", tree[0].name)
        assertEquals(20.0, tree[0].required, 0.001)
        assertEquals("必修", tree[0].children.single().name)
        assertTrue(tree[0].children.single().passed)
    }

    @Test fun academicCoursesAcceptUpperCaseKeysAndCountPassed() {
        val array = JSONArray(
            """[{"KCH":"C1","KCMC":"高等数学","XF":"5","CJ":"88","JD":"3.8","XNMC":"2025-2026","XQMMC":"1","KCXZ":"必修","KCLB":"通识"},
                {"KCH":"C2","KCMC":"体育","XF":"1","CJ":"未开放","KCZT":"0","XNMC":"2025-2026","XQMMC":"1"},
                {"KCH":"C3","KCMC":"物理","XF":"4","CJ":"52","XNMC":"2025-2026","XQMMC":"2"}]""",
        )
        val list = JwxtAcademicParsing.academicCourses(array)
        assertEquals(3, list.courses.size)
        assertEquals(1, list.passed)
        assertTrue(list.courses[0].passed)
        assertEquals("2025-2026 1", list.courses[0].semester)
        assertFalse(list.courses[2].passed)
    }

    @Test fun warningsKeepCategoriesAndCourseStates() {
        val json = JSONObject(
            """{"items":[
                {"xfyqjdmc":"通识限选","yqzdxf":"6","kcList":[
                    {"kcmc":"艺术鉴赏","xf":"2","bfzcj":"55","xnmc":"2025-2026"},
                    {"kcmc":"心理课","xf":"2","tdbj":"1"}]},
                {"fxfyqjdMc":"专业选修","yqzdxf":"8","kcList":[]}]}""",
        )
        val categories = JwxtAcademicParsing.academicWarning(json)
        assertEquals(listOf("通识限选", "专业选修"), categories.map { it.name })
        assertEquals("6", categories[0].requiredCredit)
        assertEquals("不及格", categories[0].courses[0].status)
        assertEquals("退课", categories[0].courses[1].status)
        assertTrue(categories[1].courses.isEmpty())
    }

    // ── 重修 ────────────────────────────────────

    @Test fun retakeItemsUseLowercaseKeysFromTheBackend() {
        val json = JSONObject(
            """{"items":[{"kch":"C1","kcmc":"高等数学","kkbmmc":"理学院","kclbmc":"必修",
                          "xf":"5","jsxm":"王老师","sksj":"周一 1-2 节","skdd":"A101",
                          "cxxnmc":"2025-2026学年","cxxqmc":"第一学期","cxzt":"可选"}],"total":42}""",
        )
        val page = JwxtAcademicParsing.retakePage(json)
        assertEquals(42, page.total)
        val course = page.items.single()
        assertEquals("高等数学", course.name)
        assertEquals("理学院", course.department)
        // 学年和学期分开：学年用于「学年」筛选与 xnm 参数，学期用于「学期」筛选与 xqm 参数。
        assertEquals("2025-2026学年", course.year)
        assertEquals("第一学期", course.term)
        assertEquals("周一 1-2 节", course.time)
    }

    @Test fun retakeYearFallsBackToCodesWhenOnlyCodesAreReturned() {
        val json = JSONObject(
            """{"items":[{"kcmc":"线性代数","CXXNM":"2025","CXXQM":"12"}],"total":1}""",
        )
        val course = JwxtAcademicParsing.retakePage(json).items.single()
        assertEquals("2025", course.year)
        assertEquals("12", course.term)
    }

    @Test fun retakeOptionsComeFromTheSelectBoxes() {
        val html = """
            <select name="xnm"><option value="">全部</option><option value="2025">2025-2026</option></select>
            <select name="xqm"><option value="3">第一学期</option></select>
            <select name="kkbm_id"><option value="D1">理学院</option></select>
            <select name="kclbdm"><option value="01">必修</option></select>
        """.trimIndent()
        val options = JwxtAcademicParsing.retakeOptions(html)
        assertEquals(listOf("2025"), options.years.map { it.value })
        assertEquals(listOf("3"), options.terms.map { it.value })
        assertEquals(listOf("D1"), options.departments.map { it.value })
        assertEquals(listOf("01"), options.categories.map { it.value })
    }

    // ── 教学计划 ────────────────────────────────

    @Test fun teachingPlansAreKeyedByPlanId() {
        val json = JSONObject(
            """{"items":[
                {"jxzxjhxx_id":"P1","zymc":"信息管理与信息系统","zyh":"120102","njmc":"2024","xz":"4",
                 "kcs":"58","dlbs":"01","bjgs":"1","sfgazy":"0","jhxnmc":"2024-2025"},
                {"zymc":"缺少 ID"}]}""",
        )
        val plans = JwxtAcademicParsing.teachingPlans(json)
        val plan = plans.single()
        assertEquals("P1", plan.id)
        assertEquals("信息管理与信息系统", plan.major)
        assertEquals("58", plan.courseCount)
        assertEquals("1", plan.trainingForm)
        assertEquals("0", plan.archived)
        assertEquals("2024-2025", plan.planYearName)
    }

    @Test fun teachingPlansAcceptUppercaseKeysFromOfficialSource() {
        val json = JSONObject(
            """{"items":[{"JXZXJHXX_ID":"P2","ZYMC":"英语","ZYH":"050201","NJMC":"2023",
                          "BJGS":"2","SFGAZY":"是","JHXNMC":"2023-2024"}]}""",
        )
        val plan = JwxtAcademicParsing.teachingPlans(json).single()
        assertEquals("P2", plan.id)
        assertEquals("2", plan.trainingForm)
        assertEquals("是", plan.archived)
        assertEquals("2023-2024", plan.planYearName)
    }

    @Test fun teachingPlanCoursesMapStructuredFieldsAndFlags() {
        val json = JSONObject(
            """{"items":[{"kch":"C1","kcmc":"数据库","xf":"4","kcsx":"必修","kclb":"专业课",
                          "kkbmmc":"管理学院","jyxdxnm":"2025","jyxdxqm":"1",
                          "zxss":"64","llss":"48","sjss":"8","syxs":"4","sxss":"4",
                          "sfbx":"1","sfxx":"0","sxbj":"1","sfxwkc":"是","sfzyhxkc":"1",
                          "xdyqjd":"专业核心课","yxxdxnm":"2025","yxxdxqm":"2",
                          "zxs":"4","khfs":"考试"}]}""",
        )
        val course = JwxtAcademicParsing.teachingPlanCourses(json).single()
        assertEquals("数据库", course.name)
        assertEquals("管理学院", course.department)
        assertEquals("2025", course.year)
        assertEquals("1", course.term)
        assertEquals("64", course.totalHours)
        assertEquals("48", course.theoryHours)
        assertEquals("8", course.practiceHours)
        assertEquals("4", course.experimentHours)
        assertEquals("4", course.computerHours)
        assertEquals("专业核心课", course.requirementNode)
        assertEquals(true, course.required)
        assertEquals(false, course.elective)
        assertEquals(true, course.limited)
        assertEquals(true, course.degreeCourse)
        assertEquals(true, course.majorCore)
        assertEquals("2025", course.allowedYear)
        assertEquals("2", course.allowedTerm)
        // 已结构化的是否字段不再重复进 extras，未知字段仍按中文标签保留。
        assertTrue(course.extras.contains("考核方式" to "考试"))
        assertTrue(course.extras.none { it.first == "是否学位课程" })
    }

    // ── 教材 ────────────────────────────────────

    @Test fun textbooksReadActualReturnedFields() {
        val json = JSONObject(
            """{"items":[{"jcmc":"数据结构","jczz":"严蔚敏","cbs":"清华大学出版社","bbh":"第2版",
                          "isbn":"9787302000000","price":"45.00","kcmc":"数据结构","xnm":"2025","xqm":"1",
                          "xkzt":"已选"}],"total":3}""",
        )
        val page = JwxtAcademicParsing.textbooks(json)
        assertEquals(3, page.total)
        val book = page.items.single()
        assertEquals("数据结构", book.name)
        assertEquals("清华大学出版社", book.publisher)
        assertEquals("9787302000000", book.isbn)
        assertEquals("45.00", book.price)
        assertEquals("已选", book.selected)
    }

    @Test fun textbookOptionsComeFromTheSelectBoxes() {
        val html = """
            <select name="xnm"><option value="2025">2025-2026</option></select>
            <select name="xqm"><option value="3">第一学期</option><option value="12">第二学期</option></select>
        """.trimIndent()
        val options = JwxtAcademicParsing.textbookOptions(html)
        assertEquals(listOf("2025"), options.years.map { it.value })
        assertEquals(listOf("3", "12"), options.terms.map { it.value })
    }

    @Test fun textbookOrderOptionsPreferTheOrderPageSelects() {
        val html = """
            <select name="xkxnm"><option value="2025">2025-2026学年</option></select>
            <select name="xkxqm"><option value="3">第一学期</option></select>
        """.trimIndent()
        val options = JwxtAcademicParsing.textbookOrderOptions(html)
        assertEquals(listOf("2025"), options.years.map { it.value })
        assertEquals(listOf("3"), options.terms.map { it.value })
        // 旧页面用 xnm/xqm 时同样能读出来。
        val legacy = JwxtAcademicParsing.textbookOrderOptions(
            """<select name="xnm"><option value="2024">2024</option></select>""" +
                """<select name="xqm"><option value="12">第二学期</option></select>""",
        )
        assertEquals(listOf("2024"), legacy.years.map { it.value })
        assertEquals(listOf("12"), legacy.terms.map { it.value })
    }

    // ── 个人信息 ────────────────────────────────

    @Test fun studentProfileGroupsFieldsAndMasksStudentId() {
        val json = JSONObject(
            """{"info":{"学号":"202312345678","姓名":"张三","性别":"男","学院":"管理学院",
                       "专业":"信息管理与信息系统","年级":"2023","班级":"信管2301","联系电话":"13800000000",
                       "xnm":"2025","xqm":"3"}}""",
        )
        val profile = JwxtAcademicParsing.studentProfile(json)
        val titles = profile.groups.map { it.title }
        assertTrue(titles.contains("学籍信息"))
        assertTrue(titles.contains("院系专业"))
        assertTrue(titles.contains("联系方式"))
        val all = profile.groups.flatMap { it.fields }
        assertEquals("2023****5678", all.single { it.label == "学号" }.value)
        // 隐藏域里的学年学期代码不展示。
        assertTrue(all.none { it.label == "xnm" || it.label == "xqm" })
    }

    @Test fun studentProfileFromHtmlFollowsLabels() {
        val html = """
            <div class="form-group">
              <label class="control-label">学号：</label>
              <p class="form-control-static">202312345678</p>
            </div>
            <div class="form-group">
              <label class="control-label">姓名：</label>
              <p class="form-control-static">李四</p>
            </div>
            <div class="form-group">
              <label class="control-label">学院：</label>
              <select name="jg_id"><option>请选择</option></select>
            </div>
        """.trimIndent()
        val profile = JwxtAcademicParsing.studentProfileFromHtml(html)
        val all = profile.groups.flatMap { it.fields }
        assertEquals("李四", all.single { it.label == "姓名" }.value)
        assertTrue(all.none { it.label == "学院" })
    }

    @Test fun maskIdLeavesShortValuesAlone() {
        assertEquals("1234", JwxtAcademicParsing.maskId("1234"))
        assertEquals("2023****5678", JwxtAcademicParsing.maskId("202312345678"))
    }
}
