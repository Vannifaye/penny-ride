package inc.`fun`.joyride

import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import java.util.Base64
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject
import kotlinx.coroutines.*

/** Codex device authorization. Both endpoints are fixed. No browser callback or local socket. */
internal class DeviceFlow(
    private val client: String,
    private val post: (String, JSONObject) -> Reply = ::send,
    private val now: () -> Long = System::currentTimeMillis,
    private val pause: suspend (Long) -> Unit = { delay(it) }
) {
    class Reply(val status: Int, val json: JSONObject = JSONObject())
    class Pending(val id: String, val code: String, val interval: Long, val expires: Long) {
        init {
            require(id.isNotBlank() && id.length <= 2048)
            require(code.matches(Regex("[a-zA-Z0-9-]{4,32}")))
            require(interval in 1000L..LIFETIME)
        }
        fun save(): JSONObject = JSONObject().put("id", id).put("code", code)
            .put("interval", interval).put("expires", expires)
    }
    class Expired : Exception()
    class Failed(val status: Int) : Exception()
    class InvalidProof : Exception()

    companion object {
        const val VERIFY = "https://auth.openai.com/codex/device"
        const val CALLBACK = "https://auth.openai.com/deviceauth/callback"
        const val LIFETIME = 900_000L
        fun restore(json: JSONObject) = Pending(json.getString("id"), json.getString("code"),
            json.getLong("interval"), json.getLong("expires"))

        private fun send(path: String, payload: JSONObject): Reply {
            val connection = URL("https://auth.openai.com/api/accounts/deviceauth/$path").openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.connectTimeout = 10000
                connection.readTimeout = 15000
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(payload.toString().toByteArray()) }
                val status = connection.responseCode
                if (status !in 200..299) return Reply(status)
                return Reply(status, connection.inputStream.use { JSONObject(String(it.readNBytes(65536))) })
            } finally { connection.disconnect() }
        }
    }

    fun begin(): Pending {
        val started = now()
        val r = post("usercode", JSONObject().put("client_id", client))
        if (r.status !in 200..299) throw Failed(r.status)
        val j = r.json
        return Pending(j.getString("device_auth_id"), j.optString("user_code").ifEmpty { j.getString("usercode") },
            j.optLong("interval", 5).coerceIn(5, 900) * 1000,
            started + j.optLong("expires_in", 900).coerceIn(0,900) * 1000)
    }

    suspend fun complete(p: Pending, foreground: suspend () -> Unit, exchange: suspend (Map<String,String>) -> Unit) {
        fun remaining(): Long = (p.expires - now()).takeIf { it in 1..LIFETIME } ?: throw Expired()
        var wait = p.interval
        while (true) {
            pause(minOf(wait, remaining()))
            withTimeoutOrNull(remaining()) { foreground(); true } ?: throw Expired()
            remaining()
            currentCoroutineContext().ensureActive()
            val r = try {
                post("token", JSONObject().put("device_auth_id", p.id).put("user_code", p.code))
            } catch (_: IOException) {
                wait = maxOf(p.interval, (wait * 2).coerceAtMost(60_000))
                continue
            }
            currentCoroutineContext().ensureActive()
            remaining()
            when (r.status) {
                403, 404 -> { wait = p.interval; continue }
                429, in 500..599 -> { wait = maxOf(p.interval, (wait * 2).coerceAtMost(60_000)); continue }
                in 200..299 -> Unit
                else -> throw Failed(r.status)
            }
            val verifier = r.json.getString("code_verifier")
            val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray())
            val expected = Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
            val code = r.json.getString("authorization_code")
            if (code.isBlank() || verifier.isBlank() || expected != r.json.getString("code_challenge"))
                throw InvalidProof()
            exchange(mapOf("grant_type" to "authorization_code", "redirect_uri" to CALLBACK,
                "code" to code, "code_verifier" to verifier))
            return
        }
    }
}
