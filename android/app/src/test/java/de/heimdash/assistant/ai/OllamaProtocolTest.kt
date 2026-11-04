package de.heimdash.assistant.ai

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OllamaProtocolTest {
    private val tool = AiTool("set_lights", "Lichter schalten", mapOf("on" to mapOf("type" to "boolean")), listOf("on"))

    @Test fun requestCarriesSystemToolsAndHistory() {
        val reply = JSONObject().put("role", "assistant").put("content", "")
        val r = ollamaRequest(
            "qwen3:8b",
            AiRequest(
                "Du bist HeimDash.",
                listOf(AiTurn.User("Licht an"), AiTurn.Reply(reply), AiTurn.ToolResults(listOf(AiToolResult("0:set_lights", "ok")))),
                tools = listOf(tool), catalog = "Räume: Bad",
            ),
        )
        assertEquals("qwen3:8b", r.getString("model"))
        val m = r.getJSONArray("messages")
        assertEquals("system", m.getJSONObject(0).getString("role"))
        assertTrue(m.getJSONObject(0).getString("content").contains("Räume: Bad"))
        assertEquals("Licht an", m.getJSONObject(1).getString("content"))
        assertEquals("tool", m.getJSONObject(3).getString("role"))
        assertEquals("set_lights", m.getJSONObject(3).getString("tool_name"))
        val fn = r.getJSONArray("tools").getJSONObject(0).getJSONObject("function")
        assertEquals("set_lights", fn.getString("name"))
        assertEquals("on", fn.getJSONObject("parameters").getJSONArray("required").getString(0))
    }

    @Test fun streamYieldsTextAndHidesThinking() {
        val s = OllamaStream()
        val events = listOf(
            """{"message":{"role":"assistant","content":"<thi"},"done":false}""",
            """{"message":{"role":"assistant","content":"nk>hmm</think>\n\nEs ist "},"done":false}""",
            """{"message":{"role":"assistant","content":"sonnig."},"done":false}""",
            """{"message":{"role":"assistant","content":""},"done":true,"done_reason":"stop","prompt_eval_count":120,"eval_count":9}""",
        ).flatMap { s.accept(JSONObject(it)) }
        assertEquals("Es ist sonnig.", events.filterIsInstance<AiEvent.Text>().joinToString("") { it.delta })
        val done = events.last() as AiEvent.Finished
        assertEquals(AiStop.Done, done.stop)
        assertEquals(AiUsage(input = 120, output = 9), done.usage)
        assertEquals("Es ist sonnig.", (done.reply as JSONObject).getString("content"))
    }

    @Test fun toolCallsGetIdsAndGoBackIntoHistory() {
        val s = OllamaStream()
        val events = s.accept(JSONObject("""{"message":{"role":"assistant","content":"","tool_calls":[{"function":{"name":"set_lights","arguments":{"on":true}}}]},"done":true,"done_reason":"stop"}"""))
        val call = events.filterIsInstance<AiEvent.ToolCall>().single()
        assertEquals("set_lights", call.name)
        assertEquals(true, call.input.getBoolean("on"))
        assertEquals("set_lights", toolNameOf(call.id))
        val done = events.last() as AiEvent.Finished
        assertEquals(AiStop.ToolUse, done.stop)
        assertEquals(1, (done.reply as JSONObject).getJSONArray("tool_calls").length())
    }
}
