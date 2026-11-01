package de.heimdash.assistant.ai

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OpenAiProtocolTest {
    @Test fun toolHistoryPreservesCallIdsAndErrors() {
        val output = JSONArray("""[{"type":"function_call","call_id":"call_1","name":"timer","arguments":"{}"}]""")
        val request = openAiRequest("model", AiRequest("system", listOf(
            AiTurn.User("Stelle einen Timer"), AiTurn.Reply(output),
            AiTurn.ToolResults(listOf(AiToolResult("call_1", "Abgelehnt", true))),
        ), tools = listOf(AiTool("timer", "Timer")), webSearch = true))
        val input = request.getJSONArray("input")
        assertEquals("call_1", input.getJSONObject(1).getString("call_id"))
        assertEquals("call_1", input.getJSONObject(2).getString("call_id"))
        assertEquals("Fehler: Abgelehnt", input.getJSONObject(2).getString("output"))
        assertFalse(request.getBoolean("store"))
        assertEquals("web_search", request.getJSONArray("tools").getJSONObject(1).getString("type"))
    }

    @Test fun toolCallsSourcesAndUsageAreExtractedFromCompletedResponse() {
        val result = JSONObject("""{"status":"completed","output":[
            {"type":"function_call","call_id":"one","name":"set_covers","arguments":"{\"action\":\"close\"}"},
            {"type":"message","content":[{"type":"output_text","text":"Antwort","annotations":[
                {"type":"url_citation","title":"Quelle","url":"https://example.com/info"},
                {"type":"url_citation","title":"Ungültig","url":"javascript:alert(1)"}]}]}
            ],"usage":{"input_tokens":100,"input_tokens_details":{"cached_tokens":40},"output_tokens":20}}""")
        val events = openAiResultEvents(result)
        assertEquals("one", events.filterIsInstance<AiEvent.ToolCall>().single().id)
        assertEquals("close", events.filterIsInstance<AiEvent.ToolCall>().single().input.getString("action"))
        assertEquals(listOf(AiEvent.Source(AiSource("Quelle", "https://example.com/info"))), events.filterIsInstance<AiEvent.Source>())
        val done = events.last() as AiEvent.Finished
        assertEquals(AiStop.ToolUse, done.stop)
        assertEquals(AiUsage(input = 60, cacheRead = 40, output = 20), done.usage)
    }

    @Test fun disabledWebSearchIsOmittedAndAnthropicCitationsAreSanitized() {
        val request = openAiRequest("model", AiRequest("system", emptyList()))
        assertEquals(0, request.getJSONArray("tools").length())
        val sources = anthropicSources(JSONObject("""{"content":[{"type":"text","citations":[
            {"type":"web_search_result_location","title":"Wetter","url":"https://example.org"},
            {"type":"web_search_result_location","title":"Unsafe","url":"file:///secret"}]}]}"""))
        assertEquals(listOf(AiSource("Wetter", "https://example.org")), sources)
    }
}
