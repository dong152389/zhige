package com.zhige.app.feature.ai

import com.zhige.app.core.network.AiMessageVo
import com.zhige.app.core.network.AiSseEvent
import com.zhige.app.core.network.AiSseFrameParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AI SSE 帧解析器与流式消息状态机归约单元测试。
 */
class AiSseAndReducerTest {

    /**
     * 验证 SSE 解析器忽略心跳注释行并完整解码 7 类事件后由状态机精准归约。
     */
    @Test
    fun `SSE全链路事件解析与流式状态机归约应保持准确`() {
        val rawLines = listOf(
            ":stream-open",
            "event: session",
            """data: {"id":"1001","title":"Spring Boot 4 排查","scopeType":"ALL","strictKbOnly":false}""",
            "",
            ":keepalive",
            "event: step",
            """data: {"stepId":"s1","toolName":"search_knowledge_base","label":"检索知识库","status":"RUNNING"}""",
            "",
            "event: step",
            """data: {"stepId":"s1","toolName":"search_knowledge_base","label":"检索知识库","summary":"命中 3 个分块","status":"DONE"}""",
            "",
            "event: reasoning",
            """data: {"delta":"先核对配置项，"}""",
            "",
            "event: reasoning",
            """data: {"delta":"再总结步骤。"}""",
            "",
            "event: delta",
            """data: {"delta":"建议使用 "}""",
            "",
            "event: delta",
            """data: {"delta":"**Spring Boot 4**。"}""",
            "",
            "event: citations",
            """data: [{"sourceType":"NOTE","docId":"2001","docSlug":"sb4-guide","docTitle":"Spring Boot 4 指南","headingId":"快速上手","headingPath":"指南 / 快速上手"}]""",
            "",
            "event: done",
            """data: {"sessionId":"1001","userMessageId":"u1","assistantMessageId":"a1","modelName":"deepseek-r1","promptTokens":120,"completionTokens":80,"totalTokens":200,"status":"COMPLETED"}""",
            "",
        )

        val parser = AiSseFrameParser()
        var message = AiMessageVo(id = "temp", role = "ASSISTANT", status = "STREAMING")

        for (line in rawLines) {
            val event = parser.feedLine(line)
            if (event != null) {
                message = AiStreamReducer.applyEvent(message, event)
            }
        }
        assertNull(parser.finish())

        assertEquals("a1", message.id)
        assertEquals("1001", message.sessionId)
        assertEquals("先核对配置项，再总结步骤。", message.reasoningContent)
        assertEquals("建议使用 **Spring Boot 4**。", message.content)
        assertEquals(1, message.toolSteps.size)
        assertEquals("DONE", message.toolSteps[0].status)
        assertEquals("命中 3 个分块", message.toolSteps[0].summary)
        assertEquals(1, message.citations.size)
        assertEquals("sb4-guide", message.citations[0].docSlug)
        assertEquals("快速上手", message.citations[0].headingId)
        assertEquals(200, message.totalTokens)
        assertEquals("COMPLETED", message.status)
    }

    /**
     * 验证流式错误事件正确将消息状态置为 FAILED 并保留中文提示。
     */
    @Test
    fun `收到SSE错误事件时应安全中止并附带中文错误信息`() {
        val parser = AiSseFrameParser()
        assertNull(parser.feedLine("event: error"))
        assertNull(parser.feedLine("""data: {"code":42904,"message":"too many ai requests"}"""))
        val event = parser.feedLine("") as AiSseEvent.Error

        val initial = AiMessageVo(id = "temp", role = "ASSISTANT", status = "STREAMING")
        val failed = AiStreamReducer.applyEvent(initial, event)
        assertEquals("FAILED", failed.status)
        assertTrue(failed.content.contains("频繁"))
    }
}
