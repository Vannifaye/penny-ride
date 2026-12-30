package inc.`fun`.joyride

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties.*
import android.util.Base64
import org.json.JSONObject
import java.net.*
import java.security.*
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.HttpsURLConnection

/** Public-client PKCE. Only the system browser sees the login page. */
class ChatLogin(context: Context) {
    companion object {
        // Expire abandoned browser sessions even without an Activity result.
        private const val CALLBACK_TIMEOUT_MS = 600_000L
        const val RETURN_SCHEME = "app.pennyride.android.signin"
    }

    private val returnMessage = context.getString(R.string.return_to_finish)
    private val declinedMessage = context.getString(R.string.login_cancelled)
    private val store = context.getSharedPreferences("account", Context.MODE_PRIVATE)
    private val client = "app_EMoamEEZ73f0CkXaXp7hrann"
    private val issuer = "https://auth.openai.com"
    private val callback = "http://127.0.0.1:1455/auth/callback"
    private val alias = "joyride.login"
    val signedIn get() = store.contains("session")

    private fun key(): Key {
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return keys.getKey(alias, null) ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, PURPOSE_ENCRYPT or PURPOSE_DECRYPT)
                .setBlockModes(BLOCK_MODE_GCM).setEncryptionPaddings(ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }

    fun signOut() {
        store.edit().clear().apply()
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(alias)
    }

    suspend fun login(
        switching: Boolean = false,
        openBrowser: suspend (Uri, cancel: () -> Unit) -> Boolean,
        awaitReturn: suspend () -> Unit
    ) {
        val attempt = LoginAttempt()
        val query = mapOf("response_type" to "code", "client_id" to client, "redirect_uri" to callback,
            "scope" to "openid profile email offline_access", "state" to attempt.state,
            "code_challenge" to attempt.challenge, "code_challenge_method" to "S256",
            "id_token_add_organizations" to "true", "codex_cli_simplified_flow" to "true",
            "originator" to "skydroid")
        val url = Uri.parse("$issuer/oauth/authorize").buildUpon()
        if (switching) {
            url.appendQueryParameter("prompt", "select_account")
            // Let the browser offer another workspace even with the same email.
            runCatching { ChatCredentials.stored(readSession()).accountId }.getOrNull()?.let {
                url.appendQueryParameter("current_workspace_id", it)
            }
        }
        query.forEach { (k,v) -> url.appendQueryParameter(k,v) }
        val code = attempt.receiveCode(returnMessage, declinedMessage, CALLBACK_TIMEOUT_MS,
            android.os.SystemClock::elapsedRealtime) { cancel -> openBrowser(url.build(), cancel) }
        // Android can block DNS for the whole time the browser is in front.
        // Close the listener first and hold the one-time code only in memory.
        android.util.Log.i("PennyAuth", "callback_valid")
        awaitReturn()
        android.util.Log.i("PennyAuth", "exchange_started")
        exchange(mapOf("grant_type" to "authorization_code", "code" to code,
            "redirect_uri" to callback, "code_verifier" to attempt.verifier))
    }

    class Denied : Exception()
    class ExchangeFailed(val status: Int) : Exception()

    internal val hasPendingDevice get() = store.contains("pending_device") && !signedIn

    internal fun clearDevice() {
        store.edit().remove("pending_device").commit()
    }

    private fun seal(auth: JSONObject): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(cipher.iv + cipher.doFinal(auth.toString().toByteArray()), Base64.NO_WRAP)
    }

    internal suspend fun deviceLogin(resume: Boolean, present: suspend (String) -> Unit,
                                     foreground: suspend () -> Unit, finishing: suspend () -> Unit) {
        val flow = DeviceFlow(client)
        try {
            val pending = if (resume) DeviceFlow.restore(readSession("pending_device"))
                else flow.begin().also {
                    check(store.edit().putString("pending_device", seal(it.save())).commit())
                }
            if (pending.expires - System.currentTimeMillis() !in 1..DeviceFlow.LIFETIME)
                throw DeviceFlow.Expired()
            present(pending.code)
            flow.complete(pending, foreground) { fields ->
                finishing()
                exchange(fields)
            }
        } finally { clearDevice() }
    }

    private fun readSession(name: String = "session"): JSONObject {
        val data = Base64.decode(store.getString(name, ""), Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data.copyOf(12)))
        return JSONObject(String(cipher.doFinal(data, 12, data.size - 12)))
    }

    internal fun access(refresh: Boolean): ChatCredentials {
        val auth = readSession()
        val credentials = ChatCredentials.stored(auth)
        if (!refresh && auth.getLong("expires") > System.currentTimeMillis() + 60_000)
            return credentials
        return exchange(mapOf("grant_type" to "refresh_token", "refresh_token" to auth.getString("refresh_token")), credentials)
    }

    private fun exchange(fields: Map<String, String>, refreshing: ChatCredentials? = null): ChatCredentials {
        val request = URL("$issuer/oauth/token").openConnection() as HttpsURLConnection
        try {
            request.instanceFollowRedirects = false
            request.connectTimeout = 10000
            request.readTimeout = 15000
            request.requestMethod = "POST"
            request.doOutput = true
            request.setRequestProperty("Content-Type","application/x-www-form-urlencoded")
            val body = (fields + ("client_id" to client)).entries.joinToString("&") { (k,v) -> "$k=${Uri.encode(v)}" }
            request.outputStream.use { it.write(body.toByteArray()) }
            val status = request.responseCode
            if (status != 200) throw ExchangeFailed(status)
            val result = request.inputStream.use { JSONObject(String(it.readNBytes(131072))) }
            val access = ChatCredentials.exchanged(result, refreshing)
            val auth = JSONObject().put("access_token", access.token)
                .put("account_id", access.accountId)
                .put("refresh_token", result.optString("refresh_token").ifEmpty { fields["refresh_token"] })
                .put("expires", System.currentTimeMillis() + result.optLong("expires_in", 3600) * 1000)
            check(store.edit().putString("session", seal(auth)).remove("pending_device").commit())
            return access
        } finally { request.disconnect() }
    }
}
