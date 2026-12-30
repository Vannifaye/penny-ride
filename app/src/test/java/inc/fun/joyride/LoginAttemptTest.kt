package inc.`fun`.joyride

import org.junit.Assert.*
import org.junit.Test
import java.security.MessageDigest
import java.util.Base64

class LoginAttemptTest {
    private fun LoginAttempt.request(q: String) = parse("GET /auth/callback?$q HTTP/1.1")

    @Test fun retryReplacesBothSecretsAndRejectsLateResponses() {
        val old = LoginAttempt()
        val fresh = LoginAttempt()
        assertNotEquals(old.state, fresh.state)
        assertNotEquals(old.verifier, fresh.verifier)
        assertNotEquals(old.challenge, fresh.challenge)
        assertSame(LoginAttempt.Result.Ignore, fresh.request("state=${old.state}&code=old"))
        assertSame(LoginAttempt.Result.Ignore, fresh.request("state=${old.state}&error=invalid_state"))
        val result = fresh.request("code=new%2Bcode%3D&state=${fresh.state}")
        assertEquals("new+code=", (result as LoginAttempt.Result.Authorized).code)
    }

    @Test fun challengeUsesS256WithoutPadding() {
        val attempt = LoginAttempt()
        assertEquals(43, attempt.verifier.length)
        val digest = MessageDigest.getInstance("SHA-256").digest(attempt.verifier.toByteArray())
        assertEquals(Base64.getUrlEncoder().withoutPadding().encodeToString(digest), attempt.challenge)
    }

    @Test fun ambiguousOrMalformedCallbacksDoNotCompleteLogin() {
        val attempt = LoginAttempt()
        val s = "state=${attempt.state}"
        for (query in listOf("code=x", "$s&code=", "$s&code=x&code=y", "$s&code=x&%73tate=bad",
            "$s&code=%ZZ", "$s&code=x&$s", "state=wrong&code=x")) {
            assertSame(LoginAttempt.Result.Ignore, attempt.request(query))
        }
        assertSame(LoginAttempt.Result.Ignore, attempt.parse("GET /other?$s&code=x HTTP/1.1"))
    }

    @Test fun errorAlwaysOverridesCode() {
        val attempt = LoginAttempt()
        assertSame(LoginAttempt.Result.Denied, attempt.request("state=${attempt.state}&error=invalid_state&code=x"))
    }
}
