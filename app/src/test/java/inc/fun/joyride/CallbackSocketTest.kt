package inc.`fun`.joyride

import java.net.Socket
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class CallbackSocketTest {
    private fun get(state: String, query: String): String = Socket("127.0.0.1", 1455).use {
        it.soTimeout = 3000
        it.getOutputStream().write("GET /auth/callback?state=$state&$query HTTP/1.1\r\nHost: 127.0.0.1:1455\r\n\r\n".toByteArray())
        it.getInputStream().bufferedReader().readText()
    }

    @Test fun repeatedRetryThenSuccessfulCallback() = runBlocking {
        val old = LoginAttempt()
        repeat(3) {
            val failed = runCatching {
                old.receiveCode("done", "denied", 4000, System::currentTimeMillis) { close -> close(); false }
            }
            assertTrue(failed.exceptionOrNull() is ChatLogin.Denied)
        }
        for (auto in listOf(true, false)) {
            val current = LoginAttempt()
            val ready = CompletableDeferred<Unit>()
            val code = async(Dispatchers.IO) {
                current.receiveCode("done", "denied", 5000, System::currentTimeMillis) { ready.complete(Unit); auto }
            }
            withTimeout(4000) { ready.await() }
            assertEquals("", get(old.state, "code=stale"))
            val response = get(current.state, "code=sample")
            assertTrue(response.contains("Cache-Control: no-store"))
            assertEquals(auto, response.contains("Location: ${ChatLogin.RETURN_SCHEME}://complete"))
            assertFalse(response.contains(current.state))
            assertFalse(response.contains("sample"))
            assertEquals("sample", code.await())
        }
    }
}
