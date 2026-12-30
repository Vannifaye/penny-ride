package inc.`fun`.joyride

import inc.`fun`.joyride.ControlsWait.Result.*
import org.junit.Assert.assertEquals
import org.junit.Test

class ControlsWaitTest {
    private val wait = ControlsWait().apply { begin(100) }

    @Test fun connectedServiceStartsImmediatelyAndOnlyOnce() {
        assertEquals(READY, wait.advance(100, connected = true, enabled = true))
        assertEquals(IDLE, wait.advance(101, connected = true, enabled = true))
    }

    @Test fun enabledServiceResumesAfterRebindEvenAcrossRecreation() {
        assertEquals(WAIT, wait.advance(100, connected = false, enabled = true))
        val restored = ControlsWait(wait.deadline)
        assertEquals(WAIT, restored.advance(350, connected = false, enabled = true))
        assertEquals(READY, restored.advance(400, connected = true, enabled = true))
        assertEquals(IDLE, restored.advance(500, connected = true, enabled = true))
    }

    @Test fun disabledServiceNeedsSetupEvenIfItWasPreviouslyEnabled() {
        assertEquals(WAIT, wait.advance(100, connected = false, enabled = true))
        assertEquals(WAIT, wait.advance(110, connected = false, enabled = false))
        assertEquals(ENABLE, wait.advance(wait.nextCheck, connected = false, enabled = false))
        assertEquals(IDLE, wait.advance(1700, connected = true, enabled = true))
    }

    @Test fun missingSettingsDuringColdStartNeverForcesSetupIfServiceBinds() {
        assertEquals(WAIT, wait.advance(100, false, false))
        val restored = ControlsWait(wait.deadline)
        assertEquals(WAIT, restored.advance(restored.nextCheck - 1, false, false))
        assertEquals(READY, restored.advance(restored.nextCheck, true, false))
        assertEquals(IDLE, restored.advance(2000, true, true))
    }

    @Test fun delayedSystemSettingKeepsWaitingForRealConnection() {
        assertEquals(WAIT, wait.advance(100, false, false))
        assertEquals(WAIT, wait.advance(wait.nextCheck, false, true))
        assertEquals(TIMEOUT, wait.advance(wait.deadline, false, true))
    }

    @Test fun nextSessionReusesConnectedService() {
        assertEquals(READY, wait.advance(100, true, true))
        wait.begin(5000)
        assertEquals(READY, wait.advance(5000, true, true))
        assertEquals(IDLE, wait.advance(5001, true, true))
    }

    @Test fun repeatedCallbacksDoNotExtendWaitOrStartAfterTimeout() {
        val deadline = wait.deadline
        assertEquals(WAIT, wait.advance(deadline - 1, connected = false, enabled = true))
        assertEquals(TIMEOUT, wait.advance(deadline, connected = false, enabled = true))
        assertEquals(IDLE, wait.advance(deadline + 1, connected = true, enabled = true))
        wait.begin(deadline + 2)
        assertEquals(READY, wait.advance(deadline + 2, connected = true, enabled = true))
    }
}
