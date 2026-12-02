package com.digitalwardrobe.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AuthCallbackTest {
    private fun consume(saved: String?, returned: String?, token: String?): Pair<String?, Boolean> {
        var cleared = false
        val result = AuthCallback.consume(saved, returned, token) { cleared = true }
        return result to cleared
    }

    @Test fun acceptsMatchingStateAndTokenAndClearsSavedState() {
        assertEquals("one-time-token" to true, consume("same-state", "same-state", "one-time-token"))
    }

    @Test fun rejectsMismatchedStateAndClearsSavedState() {
        assertEquals(null to true, consume("expected", "other", "token"))
    }

    @Test fun rejectsMissingStateAndClearsSavedState() {
        assertEquals(null to true, consume("expected", null, "token"))
        assertEquals(null to true, consume(null, "returned", "token"))
    }

    @Test fun rejectsBlankTokenAndClearsSavedState() {
        assertEquals(null to true, consume("same", "same", "  "))
    }
}
