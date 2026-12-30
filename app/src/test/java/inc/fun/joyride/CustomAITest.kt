package inc.`fun`.joyride

import org.junit.Assert.*
import org.junit.Test

class CustomAITest {
    @Test fun addresses(){
        for(m in listOf(AiMode.GLM,AiMode.QWEN)){
            assertEquals(m.base+"/chat/completions",endpoint(m.base+"/"))
            assertEquals(endpoint(m.base),endpoint(endpoint(m.base)))
        }
        for(s in listOf("http://a","https://user@a","https://a?token","https://a#test","https://a:99999","https://a b"))
            assertTrue(runCatching{endpoint(s)}.isFailure)
    }
    @Test fun request(){
        for(m in listOf(AiMode.GLM,AiMode.QWEN)){
            val p=Profile(m,m.base,m.model,"fake-test-value")
            val obj=p.body("找帮助","AA==")
            assertEquals(m.model,obj.getString("model"))
            val parts=obj.getJSONArray("messages").getJSONObject(0).getJSONArray("content")
            assertEquals("data:image/jpeg;base64,AA==",parts.getJSONObject(0).getJSONObject("image_url").getString("url"))
            assertTrue(parts.getJSONObject(1).getString("text").contains("找帮助"))
            assertFalse(obj.toString().contains(p.secret))
        }
    }
    @Test fun strictGesture(){
        assertEquals(53 to 892,suggestedTap("""do(action="Tap", element=[53, 892])"""))
        for(s in listOf("Tap","""do(action="Tap", element=[1001, 1])""","""do(action="Tap", element=[1, 1]);run()"""))
            assertNull(suggestedTap(s))
    }
    @Test fun responses(){
        assertEquals("向上滑动",answer("""{"choices":[{"message":{"content":"<think>test</think><answer>向上滑动</answer>"}}]}"""))
        assertTrue(runCatching{answer("""{"choices":[{"finish_reason":"length","message":{"content":"bad"}}]}""")}.isFailure)
    }
}
