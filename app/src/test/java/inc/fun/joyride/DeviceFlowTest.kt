package inc.`fun`.joyride

import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class DeviceFlowTest {
    private val attempt = LoginAttempt()
    private var time = 0L
    private val grant = DeviceFlow.Pending("local-id", "ABCD-EFGH", 5000L, 900000L)
    private fun ok() = DeviceFlow.Reply(200, JSONObject().put("authorization_code","local-code")
        .put("code_challenge", attempt.challenge).put("code_verifier", attempt.verifier))
    private fun flow(post: (String, JSONObject) -> DeviceFlow.Reply) =
        DeviceFlow("test-client", post, { time }, { time += it })

    @Test fun processRestartResumesSameGrantAndExchangesOnce() = runBlocking {
        var polls = 0
        var exchanges = 0
        val first = flow { path, json ->
            assertEquals("usercode",path)
            assertEquals("test-client", json.getString("client_id"))
            DeviceFlow.Reply(200, JSONObject().put("usercode",grant.code).put("interval","6")
                .put("device_auth_id",grant.id))
        }.begin()
        val restored = DeviceFlow.restore(JSONObject(first.save().toString()))
        val second = flow { path, json ->
            assertEquals("token", path)
            assertEquals(grant.code, json.getString("user_code"))
            assertEquals(grant.id, json.getString("device_auth_id"))
            when (++polls) {
                1 -> DeviceFlow.Reply(403)
                2 -> DeviceFlow.Reply(404)
                else -> ok()
            }
        }
        second.complete(restored, {}) {
            exchanges++
            assertEquals("https://auth.openai.com/deviceauth/callback", it["redirect_uri"])
            assertEquals("local-code",it["code"])
            assertEquals(attempt.verifier,it["code_verifier"])
        }
        assertEquals(18000L,time)
        assertEquals(1,exchanges)
    }

    @Test fun temporaryFailuresBackOffWithoutAnotherUserCode() = runBlocking {
        var count = 0
        val auth = flow { _,_ ->
            when (++count) {
                1 -> throw IOException()
                2 -> DeviceFlow.Reply(429)
                3 -> DeviceFlow.Reply(502)
                else -> ok()
            }
        }
        auth.complete(grant, {}) {}
        assertEquals(75000L, time)
        assertEquals(4, count)
    }

    @Test fun expiredWhileAwayNeverPolls() = runBlocking {
        val auth = flow { _,_ -> error("expired session polled") }
        val failure = runCatching { auth.complete(grant, { time = grant.expires }) { fail() } }
        assertTrue(failure.exceptionOrNull() is DeviceFlow.Expired)
    }

    @Test fun mismatchedProofIsRejected() = runBlocking {
        val auth = flow { _,_ -> ok().also { it.json.put("code_challenge","wrong") } }
        val failure = runCatching { auth.complete(grant, {}) { fail() } }
        assertTrue(failure.exceptionOrNull() is DeviceFlow.InvalidProof)
    }

    @Test fun cancellationDuringRequestPreventsExchange() = runBlocking {
        val response = CompletableDeferred<Unit>()
        val child = launch(start = CoroutineStart.LAZY) {
            val job = currentCoroutineContext().job
            flow { _,_ -> job.cancel(); ok() }.complete(grant, {}) { response.complete(Unit) }
        }
        child.start()
        child.join()
        assertTrue(child.isCancelled)
        assertFalse(response.isCompleted)
    }

    @Test fun disabledAndRedirectAreNotSilentlyRetried() {
        for (status in listOf(302,400,401,403,404)) {
            val failure = runCatching { flow { _,_ -> DeviceFlow.Reply(status) }.begin() }
            assertEquals(status,(failure.exceptionOrNull() as DeviceFlow.Failed).status)
        }
    }

    @Test fun badTokenResponseCannotCreateSession() = runBlocking {
        val auth = flow { _,_ -> DeviceFlow.Reply(200,JSONObject()) }
        val failure = runCatching { auth.complete(grant, {}) { fail() } }
        assertTrue(failure.exceptionOrNull() is org.json.JSONException)
    }

    @Test fun waitingForAuthorizationHasHardLimit() = runBlocking {
        var count = 0
        val auth = flow { _,_ -> count++; DeviceFlow.Reply(403) }
        val failure = runCatching { auth.complete(grant, {}) { fail() } }
        assertTrue(failure.exceptionOrNull() is DeviceFlow.Expired)
        assertEquals(179,count)
    }
}
