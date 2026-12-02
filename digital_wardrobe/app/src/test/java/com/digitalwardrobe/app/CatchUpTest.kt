package com.digitalwardrobe.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatchUpTest {
    @Test fun firstVisitCatchesUp() = assertTrue(catchUpDue(0L, 1_000_000_000L))
    @Test fun withinTenMinutesWaits() = assertFalse(catchUpDue(1_000_000L, 1_000_000L + 9 * 60_000L))
    @Test fun afterTenMinutesCatchesUpAgain() = assertTrue(catchUpDue(1_000_000L, 1_000_000L + 10 * 60_000L))
}
