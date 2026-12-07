package com.digitalwardrobe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AiStatusNotificationTest {
    @Test fun okToDownNotifiesWithReason() {
        assertEquals(AiStatusNotification("AI pictures stopped", "Renderer offline"), aiStatusNotification("ok", "down", "Renderer offline"))
    }

    @Test fun downToDownDoesNotNotifyAgain() {
        assertNull(aiStatusNotification("down", "down", "Still offline"))
    }

    @Test fun downToOkNotifiesWorkingAgain() {
        assertEquals(AiStatusNotification("AI pictures are working again", "AI pictures are working again"), aiStatusNotification("down", "ok", null))
    }

    @Test fun unknownToOkDoesNotNotify() {
        assertNull(aiStatusNotification(null, "ok", null))
    }

    @Test fun anyToOffDoesNotNotify() {
        assertNull(aiStatusNotification("down", "off", null))
    }

    @Test fun rawAutomationErrorsBecomePlainWords() {
        val raw = "Last pictures failed: locator.getAttribute: Timeout 30000ms exceeded.\nCall log:"
        assertEquals("The last pictures failed on the laptop. It keeps retrying, and new pieces still save.", friendlyAiReason(raw))
        assertEquals(friendlyAiReason(raw), aiStatusNotification("ok", "down", raw)?.text)
        assertEquals("The Flow app is not running", friendlyAiReason("The Flow app is not running"))
    }

    @Test fun unreachableIsTreatedAsDown() {
        assertEquals(AiStatusNotification("AI pictures stopped", "Clean pictures are not being drawn right now."), aiStatusNotification("ok", "unreachable", null))
        assertEquals(AiStatusNotification("AI pictures are working again", "AI pictures are working again"), aiStatusNotification("unreachable", "ok", null))
    }
}
