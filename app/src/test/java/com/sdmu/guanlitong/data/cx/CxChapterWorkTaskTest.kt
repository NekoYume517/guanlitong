package com.sdmu.guanlitong.data.cx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** cards 页：作业任务点的 enc / ktoken / knowledgeid 来自 attachments 与 defaults。 */
class CxChapterWorkTaskTest {

    private val html = """
        <html><body><script>
           mArg = {"defaults":{"reportUrl":"https://example.com/log","ktoken":"KT123","knowledgeid":"999"},"attachments":[
             {"jobid":"work-8801","type":"workid","isPassed":false,"enc":"ENC9","property":{"name":"第1章测验"}},
             {"jobid":"vid-1","type":"video","isPassed":true,"property":{"name":"视频"}}
           ]};catch(e){}
        </script></body></html>
    """.trimIndent()

    @Test
    fun workCardCarriesChapterDefaults() {
        val page = CxChapterParser.parseCards(html, chapterId = "ch-1")
        assertEquals(2, page.cards.size)
        val work = page.cards.first { it.jobid == "work-8801" }
        assertEquals("ENC9", work.enc)
        assertEquals("KT123", work.ktoken)
        assertEquals("999", work.knowledgeid)

        val pending = page.cards.pendingStudyTasks(includeWork = true)
        assertEquals(1, pending.size)
        assertEquals("work-8801", pending.single().jobid)
    }

    @Test
    fun withoutWorkAiOnlyVideoIsPending() {
        val page = CxChapterParser.parseCards(html, chapterId = "ch-1")
        assertFalse(page.cards.pendingStudyTasks(includeWork = false).any { it.isWorkTask })
    }
}
