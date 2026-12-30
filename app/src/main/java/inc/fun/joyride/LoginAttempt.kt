package inc.`fun`.joyride

import java.net.*
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** One browser launch owns exactly one state and PKCE verifier. */
internal class LoginAttempt {
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val random = SecureRandom()
    private fun nonce() = encoder.encodeToString(ByteArray(32).also(random::nextBytes))
    val state = nonce()
    val verifier = nonce()
    val challenge: String = encoder.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))

    sealed interface Result {
        data object Ignore : Result
        data object Denied : Result
        class Authorized(val code: String) : Result
    }

    fun parse(line: String): Result {
        val prefix = "GET /auth/callback?"
        if (!line.startsWith(prefix) || !line.contains(" HTTP/1.")) return Result.Ignore
        val query = line.substringAfter(prefix).substringBefore(' ')
        fun decode(value: String) = URLDecoder.decode(value, "UTF-8")
        val params = try {
            query.split('&').groupBy({ decode(it.substringBefore('=')) }, { decode(it.substringAfter('=', "")) })
        } catch (_: IllegalArgumentException) { return Result.Ignore }
        if (params["state"]?.singleOrNull() != state) return Result.Ignore
        if ("error" in params) return Result.Denied
        val code = params["code"]?.singleOrNull()?.takeIf { it.isNotBlank() } ?: return Result.Ignore
        return Result.Authorized(code)
    }

    suspend fun receiveCode(
        returnMessage: String, declinedMessage: String, timeoutMs: Long, now: () -> Long,
        openBrowser: suspend (cancel: () -> Unit) -> Boolean
    ): String {
        ServerSocket().use { server ->
            server.reuseAddress = true
            server.bind(InetSocketAddress("127.0.0.1", 1455))
            val autoReturn = openBrowser(server::close)
            val until = now() + timeoutMs
            while (now() < until) {
                val connection = try {
                    server.soTimeout = (until - now()).coerceAtLeast(1).toInt()
                    server.accept()
                } catch (failure: SocketException) {
                    if (server.isClosed) throw ChatLogin.Denied()
                    throw failure
                }
                connection.use client@{ socket ->
                    socket.soTimeout = 3000
                    val line = runCatching {
                        val input = socket.getInputStream().buffered()
                        buildString {
                            while (length < 16384 && now() < until) {
                                val c = input.read()
                                if (c < 0 || c == 10) break
                                append(c.toChar())
                            }
                        }
                    }.getOrNull() ?: return@client
                    if (server.isClosed) throw ChatLogin.Denied()
                    if (now() >= until) throw SocketTimeoutException("Sign-in expired")
                    val code = when (val result = parse(line)) {
                        LoginAttempt.Result.Ignore -> return@client
                        LoginAttempt.Result.Denied -> null
                        is LoginAttempt.Result.Authorized -> result.code
                    }
                    val body = (if (code != null) returnMessage else declinedMessage).toByteArray(Charsets.UTF_8)
                    runCatching {
                        val output = socket.getOutputStream()
                        // The Auth Tab consumes this fixed redirect only to close itself.
                        // Never forward the callback parameters to another URI.
                        val status = if (autoReturn) "302 Found\r\nLocation: ${ChatLogin.RETURN_SCHEME}://complete" else "200 OK"
                        output.write(("HTTP/1.1 $status\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\n" +
                            "Content-Type: text/plain; charset=utf-8\r\nConnection: close\r\nContent-Length: ${body.size}\r\n\r\n").toByteArray())
                        output.write(body)
                    }
                    return code ?: throw ChatLogin.Denied()
                }
            }
            throw SocketTimeoutException("Sign-in expired")
        }
    }
}
