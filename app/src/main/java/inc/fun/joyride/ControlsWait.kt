package inc.`fun`.joyride

/** One Start tap can resume once, even if Android sends several service callbacks. */
internal class ControlsWait(var deadline: Long = 0L) {
    enum class Result { IDLE, ENABLE, WAIT, READY, TIMEOUT }

    fun begin(now: Long) {
        deadline = now + RECONNECT_MS
    }

    // A cold service may be absent from both system queries during rebinding.
    val nextCheck get() = deadline - RECONNECT_MS + 1500L

    fun advance(now: Long, connected: Boolean, enabled: Boolean): Result {
        val result = when {
            deadline == 0L -> Result.IDLE
            !connected && !enabled && now < nextCheck -> Result.WAIT
            !connected && !enabled -> Result.ENABLE
            now >= deadline -> Result.TIMEOUT
            connected -> Result.READY
            else -> Result.WAIT
        }
        if (result != Result.WAIT) deadline = 0L
        return result
    }

    private companion object {
        const val RECONNECT_MS = 5_000L
    }
}
