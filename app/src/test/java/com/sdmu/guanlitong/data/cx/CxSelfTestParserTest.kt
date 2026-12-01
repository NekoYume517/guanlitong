package com.sdmu.guanlitong.data.cx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 自测列表、抽题选项、题量与创建表单（结构取自真实泛雅页面）。 */
class CxSelfTestParserTest {

    /** 取自真机抓到的自测列表，已去掉 userId / enc_task。 */
    private val listHtml = """
        <ul class="infoList draft_tabel">
          <li onclick="goTask(this);" data="https://mooc1-2.chaoxing.com/exam-ans/android/mtaskmsgspecial?taskrefId=11512438&msgId=0&courseId=244905125&userId=REDACTED&clazzId=152351671&type=exam&enc_task=REDACTED">
            <div class="content">
              <span class="iconPic"><img width="100%" height="100%" src="//mooc1-2.chaoxing.com/exam-ans/images/exam/phone/zc_0-phone.png" /><i class="readRund"></i></span>
              <div class="listright"><div class="RightCon">
                <p class="name">
                  <span>456</span>
                  <b>  待做  </b>
                </p>
              </div></div>
            </div>
            <div class="manage"><a class="delete" href="javascript:;" relationid="11512438" clazzid="152351671">删除</a></div>
          </li>
          <li onclick="goTask(this);" data="https://mooc1-2.chaoxing.com/exam-ans/android/mtaskmsgspecial?taskrefId=11510301&msgId=0&courseId=244905125&userId=REDACTED&clazzId=152351671&type=exam&enc_task=REDACTED">
            <div class="content">
              <span class="iconPic"><img width="100%" height="100%" src="//mooc1-2.chaoxing.com/exam-ans/images/exam/phone/zc_0-phone.png" /></span>
              <div class="listright"><div class="RightCon">
                <p class="name">
                  <span>123</span>
                  <b>  已完成  </b>
                </p>
              </div></div>
            </div>
            <div class="manage"><a class="delete" href="javascript:;" relationid="11510301" clazzid="152351671">删除</a></div>
          </li>
        </ul>
    """.trimIndent()

    @Test
    fun parsesRealSelfTestListFixture() {
        val items = CxSelfTestParser.parseList(listHtml)
        assertEquals(2, items.size)
        assertEquals(listOf("456", "123"), items.map { it.title })
        assertEquals(listOf("11512438", "11510301"), items.map { it.taskrefId })
        assertEquals(CxSelfTestStatus.PENDING, items[0].status)
        assertEquals(CxSelfTestStatus.DONE, items[1].status)
        assertTrue(items[0].enterUrl.contains("taskrefId=11512438"))
    }

    @Test
    fun parsesCountJson() {
        val ok = CxSelfTestParser.parseCount("""{"count":949,"status":true}""")
        assertTrue(ok.ok)
        assertEquals(949, ok.count)

        val fail = CxSelfTestParser.parseCount("""{"msg":"不支持自测","status":false}""")
        assertFalse(fail.ok)
        assertEquals("不支持自测", fail.message)
    }

    @Test
    fun parsesFoldersWithDepth() {
        val html = """
            <div class="selectlione fileDiv">
              <ul>
                <li class="noChild"><div class="marbom16">
                  <p class="fl">根目录</p>
                  <div class="file-input fr">抽题数量<input class="dirCheckNum" dirids="[0]" value="0">/ <span>24</span></div>
                </div></li>
                <li><div class="marbom16">
                  <p class="fl">第一章</p>
                  <div class="file-input fr">抽题数量<input class="dirCheckNum" dirids="[253747194]" value="0">/ <span>48</span></div>
                </div>
                <ul>
                  <li class="noChild"><div class="marbom16">
                    <p class="fl">1.1 小节</p>
                    <div class="file-input fr">抽题数量<input class="dirCheckNum" dirids="[253747195]" value="0">/ <span>3</span></div>
                  </div></li>
                </ul>
                </li>
              </ul>
            </div>
        """.trimIndent()
        val folders = CxSelfTestParser.parseFolders(html)
        assertEquals(listOf("根目录", "第一章", "1.1 小节"), folders.map { it.name })
        assertEquals(listOf("[0]", "[253747194]", "[253747195]"), folders.map { it.id })
        assertEquals(listOf(24, 48, 3), folders.map { it.total })
        assertTrue(folders[2].depth > folders[1].depth)
    }

    @Test
    fun parsesTypeAndDifficultyOptions() {
        val types = CxSelfTestParser.parseNumberedChoices(
            """<ul><li><p class="fl">单选题</p><div><input type="text" class="typeQueNum" data="0" typeId="0" value=""> / <span>477</span></div></li>
               <li><p class="fl">多选题</p><div><input type="text" class="typeQueNum" data="1" typeId="0" value=""> / <span>464</span></div></li></ul>""",
            "typeQueNum",
            "data",
        )
        assertEquals(listOf("单选题", "多选题"), types.map { it.name })
        assertEquals(listOf("0", "1"), types.map { it.id })
        assertEquals(listOf(477, 464), types.map { it.total })

        val easy = CxSelfTestParser.parseNumberedChoices(
            """<li><p class="fl">易 </p><div><input class="easyNum" data="0" value=""> / <span>949</span></div></li>
               <li><p class="fl">中</p><div><input class="easyNum" data="1" value=""> / <span>0</span></div></li>""",
            "easyNum",
            "data",
        )
        assertEquals(listOf("易", "中"), easy.map { it.name })
        assertEquals(949, easy[0].total)
    }

    @Test
    fun choiceIdsAreUniqueAndNonBlank() {
        val types = CxSelfTestParser.parseNumberedChoices(
            """<li><p class="fl">单选题</p><div><input class="typeQueNum" data="0"> / <span>10</span></div></li>
               <li><p class="fl">重复单选</p><div><input class="typeQueNum" data="0"> / <span>5</span></div></li>
               <li><p class="fl">空标识</p><div><input class="typeQueNum"> / <span>1</span></div></li>""",
            "typeQueNum",
            "data",
        )
        assertEquals(listOf("0"), types.map { it.id })
        assertTrue(types.none { it.id.isBlank() })

        val topics = CxSelfTestParser.parseTopicChoices(
            """<li><p class="fl">知识点A</p><div><input class="topicNum" name="11">/ <span class="topicTotalSum">2</span></div></li>
               <li><p class="fl">重复知识点</p><div><input class="topicNum" name="11">/ <span class="topicTotalSum">2</span></div></li>
               <li><p class="fl">空知识点</p><div><input class="topicNum">/ <span class="topicTotalSum">1</span></div></li>""",
        )
        assertEquals(listOf("11"), topics.map { it.id })

        val folders = CxSelfTestParser.parseFolders(
            """<li><div class="marbom16"><p class="fl">根目录</p><div><input class="dirCheckNum" dirids="[0]">/ <span>3</span></div></div></li>
               <li><div class="marbom16"><p class="fl">重复根</p><div><input class="dirCheckNum" dirids="[0]">/ <span>3</span></div></div></li>
               <li><div class="marbom16"><p class="fl">空目录</p><div><input class="dirCheckNum" dirids="">/ <span>1</span></div></div></li>""",
        )
        assertEquals(listOf("[0]"), folders.map { it.id })
    }

    @Test
    fun parsesTopicOptions() {
        val topics = CxSelfTestParser.parseTopicChoices(
            """<li><p class="fl">实现中华民族伟大复兴的中国梦</p><div>
                 <input type="text" class="topicNum" name="81666770">/
                 <span class="topicTotalSum" name="81666770_topicQuestionSum">3</span></div></li>""",
        )
        assertEquals(1, topics.size)
        assertEquals("81666770", topics[0].id)
        assertEquals(3, topics[0].total)
    }

    @Test
    fun buildRandomDraftForm() {
        val draft = CxSelfTestDraft(
            title = "自测1",
            minutes = 10,
            source = CxSelfTestSource.QUESTION_BANK,
            method = CxSelfTestMethod.RANDOM,
            randomCount = 5,
            doNoRepeat = true,
        )
        val form = CxSelfTestParser.createForm("c1", "k1", "cpi1", draft)
        assertEquals("0", form["createType"])
        assertEquals("0", form["selectType"])
        assertEquals("5", form["questionNum"])
        assertEquals("10", form["limitTime"])
        assertEquals("true", form["doNoRepeat"])
        assertEquals("0", form["selftestMode"])
        assertEquals("[]", form["selectTypes"])
    }

    @Test
    fun buildTypeDraftFormSumsQuantities() {
        val draft = CxSelfTestDraft(
            title = "自测2",
            minutes = 20,
            source = CxSelfTestSource.WRONG_BOOK,
            method = CxSelfTestMethod.TYPE,
            quantities = mapOf("0" to 2, "1" to 3),
        )
        val form = CxSelfTestParser.createForm("c1", "k1", "cpi1", draft)
        assertEquals("1", form["createType"])
        assertEquals("2", form["selectType"])
        assertEquals("5", form["questionNum"])
        val selectedTypes = org.json.JSONArray(form["selectTypes"])
        assertEquals(2, selectedTypes.length())
        assertEquals(2, selectedTypes.getJSONObject(0).getInt("selectNum"))
        assertEquals(0, selectedTypes.getJSONObject(0).getInt("type"))
        assertEquals(3, selectedTypes.getJSONObject(1).getInt("selectNum"))
        assertEquals(1, selectedTypes.getJSONObject(1).getInt("type"))
        assertEquals("[]", form["selectDirs"])
    }

    @Test
    fun parsesEntryPage() {
        val entry = CxSelfTestParser.parseEntry(
            """
            <input type="hidden" id="examId" value="11513963"/>
            <input type="hidden" id="answerId" value="171756647"/>
            <input type="hidden" id="captchaCaptchaId" value="cap123"/>
            <input type="hidden" id="captchaCheck" value="1"/>
            <input type="hidden" id="needCode" value="0"/>
            <input type="hidden" id="limitTime" value="10"/>
            <input type="hidden" id="selftestMode" value="0"/>
            """.trimIndent(),
        )
        assertEquals("11513963", entry.examId)
        assertEquals("171756647", entry.answerId)
        assertEquals("cap123", entry.captchaId)
        assertTrue(entry.captchaCheck)
        assertFalse(entry.needCode)
        assertEquals(10, entry.limitTime)
        assertEquals(0, entry.selftestMode)
    }

    @Test
    fun parsesMobileSinglePageMulti() {
        val html = """
            <form id="submitTest" action="/exam-ans/exam/test/reVersionSubmitTestNew?x=1"></form>
            <div class="answerMain questionWrap singleQuesId ans-cc-exam paddBot100" data="890384149">
              <input type="hidden" name="type890384149" value="1"/>
              <input type="hidden" name="questionId" id="questionId" value="890384149"/>
              <input type="hidden" name="typeName890384149" value="多选题"/>
              <input type="hidden" id="answers890384149" name="answers890384149" value=""/>
              <input type="hidden" id="start" value="0"/>
              <div class="answerCon"><div class="pad30">
                <div class="tit"><h3>多选题</h3> 1.深入学习贯彻习近平新时代中国特色社会主义思想，要坚持( )。</div>
                <div class="mulChoice answerList radioList" name="A"><span class="No">A</span><div class="answerInfo"><cc>读原著</cc></div></div>
                <div class="mulChoice answerList radioList" name="B"><span class="No">B</span><div class="answerInfo"><cc>学原文</cc></div></div>
                <div class="mulChoice answerList radioList" name="C"><span class="No">C</span><div class="answerInfo"><cc>悟原理</cc></div></div>
                <div class="mulChoice answerList radioList" name="D"><span class="No">D</span><div class="answerInfo"><cc>做实事</cc></div></div>
              </div></div>
            </div>
            <div aria-label="当前第1 题; 共4题">1/4</div>
        """.trimIndent()

        val page = CxSelfTestParser.parseAnswerPage(html, "c1", "k1", "p1", "11515064")
        assertEquals(1, page.questions.size)
        assertEquals(4, page.total)
        assertEquals(1, page.currentIndex)
        val q = page.questions[0]
        assertEquals("890384149", q.id)
        assertEquals(CxSelfTestQType.MULTI, q.type)
        assertTrue(q.title.contains("深入学习贯彻"))
        assertFalse(q.title.contains("多选题"))
        assertFalse(q.title.contains("<"))
        assertEquals(listOf("A", "B", "C", "D"), q.options.map { it.key })
        assertEquals("读原著", q.options[0].text)
        assertTrue(page.formInputs.containsKey("answers890384149"))
        assertTrue(page.saveUrl.startsWith("https://mooc1-2.chaoxing.com/exam-ans/"))
    }

    @Test
    fun parsesMobileSinglePageFill() {
        val html = """
            <div class="answerMain questionWrap singleQuesId" data="890384152">
              <input type="hidden" name="type890384152" value="2"/>
              <input type="hidden" name="questionId" value="890384152"/>
              <input type="hidden" name="typeName890384152" value="填空题"/>
              <div class="answerCon"><div class="pad30">
                <div class="tit"><h3>填空题</h3> 2021 年 11 月，党的十九届六中全会通过了____。</div>
                <div class="Answer sub_que_div"><span class="tiankong">第1空</span>
                  <div class="divText"><textarea name="answerEditor8903841521"></textarea></div>
                </div>
              </div></div>
            </div>
        """.trimIndent()

        val page = CxSelfTestParser.parseAnswerPage(html, "c1", "k1", "p1", "11515064")
        assertEquals(1, page.questions.size)
        val q = page.questions[0]
        assertEquals(CxSelfTestQType.FILL, q.type)
        assertEquals(1, q.fillCount)
        assertTrue(q.title.contains("党的十九届六中全会"))
        assertTrue(page.formInputs.containsKey("answerEditor8903841521"))
    }

    @Test
    fun parsesRealWholePreviewAllAnswerListBlocks() {
        val blocks = (0..3).joinToString("") { i ->
            val qid = 890386964 + i
            """
            <div class="allAnswerList questionWrap singleQuesId ans-cc-exam" data="$qid">
              <form>
                <input type="hidden" name="type$qid" value="0"/>
                <input type="hidden" name="questionId" value="$qid"/>
                <input type="hidden" name="start" value="$i"/>
                <input type="hidden" name="typeName$qid" value="单选题"/>
                <input type="hidden" name="answer$qid" value="" id="answer$qid"/>
                <div class="tit"><h3>单选题</h3> 第${i + 1}题题干，以下说法正确的是( )。</div>
                <div class="singleChoice answerList radioList" name="A"><span class="No">A</span><div class="answerInfo"><cc>选项A$i</cc></div></div>
                <div class="singleChoice answerList radioList" name="B"><span class="No">B</span><div class="answerInfo"><cc>选项B$i</cc></div></div>
                <div class="singleChoice answerList radioList" name="C"><span class="No">C</span><div class="answerInfo"><cc>选项C$i</cc></div></div>
                <div class="singleChoice answerList radioList" name="D"><span class="No">D</span><div class="answerInfo"><cc>选项D$i</cc></div></div>
              </form>
            </div>
            """.trimIndent()
        }
        val html = """<div class="answerMain previewPage"><div class="answerCon"><div class="pad30">$blocks</div></div></div>"""

        val page = CxSelfTestParser.parseWholePaper(html, "c1", "k1", "p1", "11515522")
        assertEquals(4, page.questions.size)
        assertEquals((0..3).map { (890386964 + it).toString() }, page.questions.map { it.id })
        page.questions.forEachIndexed { i, q ->
            assertTrue(q.title.contains("第${i + 1}题题干"))
            assertFalse(q.title.contains("<h3>"))
            assertFalse(q.title.contains("单选题"))
            assertEquals(listOf("A", "B", "C", "D"), q.options.map { it.key })
            assertEquals("选项A$i", q.options[0].text)
        }
    }

    @Test
    fun parsesWholePaperFromSigleBlocks() {
        val html = """
            <form id="submitTest" action="/exam-ans/exam/test/reVersionSubmitTestNew?x=1">
              <input type="hidden" name="courseId" value="c1"/>
              <input type="hidden" name="classId" value="k1"/>
              <input type="hidden" name="cpi" value="p1"/>
              <input type="hidden" name="testPaperId" value="900"/>
              <input type="hidden" name="testUserRelationId" value="777"/>
              <input type="hidden" name="enc" value="encX"/>
              <input type="hidden" name="type101" value="1"/>
              <input type="hidden" name="typeName101" value="多选题"/>
              <input type="hidden" name="answers101" value=""/>
              <input type="hidden" name="type102" value="0"/>
              <input type="hidden" name="typeName102" value="单选题"/>
              <input type="hidden" name="answers102" value=""/>
            </form>
            <div id="sigleQuestionDiv_101"><h3 class="mark_name"><span>（1分）</span>第一题多选？</h3>
              <span data="A" qid="101" class="num_option_dx">A</span><div class="fl answer_p">甲</div>
              <span data="B" qid="101" class="num_option_dx">B</span><div class="fl answer_p">乙</div>
            </div>
            <div id="sigleQuestionDiv_102"><h3 class="mark_name"><span>（1分）</span>第二题单选？</h3>
              <span data="A" qid="102" class="num_option">A</span><div class="fl answer_p">甲</div>
            </div>
        """.trimIndent()

        val page = CxSelfTestParser.parseWholePaper(html, "c1", "k1", "p1", "11515064")
        assertEquals(2, page.questions.size)
        assertEquals(CxSelfTestQType.MULTI, page.questions[0].type)
        assertEquals(CxSelfTestQType.SINGLE, page.questions[1].type)
        assertEquals("第一题多选？", page.questions[0].title)
        assertTrue(page.saveUrl.startsWith("https://mooc1-2.chaoxing.com/exam-ans/"))
    }

    @Test
    fun parsesSubmitResponse() {
        val saved = CxSelfTestParser.parseSubmit(
            """{"status":"true","data":"111|222|newEnc"}""",
        )
        assertTrue(saved.ok)
        assertEquals("111", saved.lastUpdateTime)
        assertEquals("222", saved.remainTimeParam)
        assertEquals("newEnc", saved.enc)

        val submitted = CxSelfTestParser.parseSubmit("""{"status":"submitted"}""")
        assertFalse(submitted.ok)

        val failed = CxSelfTestParser.parseSubmit("""{"status":"false","msg":"时间到"}""")
        assertFalse(failed.ok)
        assertEquals("时间到", failed.message)
    }

    @Test
    fun parsesDeleteResponse() {
        assertTrue(CxSelfTestParser.parseDelete("""{"msg":"操作成功","status":true}""").ok)
        val failed = CxSelfTestParser.parseDelete("""{"msg":"无权删除","status":false}""")
        assertFalse(failed.ok)
        assertEquals("无权删除", failed.message)
    }

    @Test
    fun taskWithoutStatusFieldStillCompletes() {
        val task = CxSelfTestParser.parseTask("""{"paperId":588088575,"status":true}""")
        assertTrue(task.done)
    }

    @Test
    fun parseCreateAndTask() {
        val created = CxSelfTestParser.parseCreate("""{"taskId":3270998,"status":true}""")
        assertTrue(created.ok)
        assertEquals("3270998", created.taskId)

        val failed = CxSelfTestParser.parseCreate("""{"msg":"请输入自测的题目数量","status":false}""")
        assertFalse(failed.ok)
        assertEquals("请输入自测的题目数量", failed.message)

        val task = CxSelfTestParser.parseTask(
            """{"reId":0,"templateId":0,"paperId":588088575,"taskStatus":"ok","status":true}""",
        )
        assertTrue(task.ok)
        assertTrue(task.done)
        assertEquals("588088575", task.paperId)

        val pending = CxSelfTestParser.parseTask(
            """{"paperId":0,"taskStatus":"doing","status":true}""",
        )
        assertFalse(pending.done)
    }
}