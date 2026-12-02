package com.digitalwardrobe.app.data

import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/** Validates and consumes a one-time app-auth callback. */
object AuthCallback {
    const val INTERRUPTED_MESSAGE = "Sign-in was interrupted. Please try again."

    fun consume(
        savedState: String?,
        returnedState: String?,
        tokenHash: String?,
        clearSavedState: () -> Unit,
    ): String? {
        try {
            if (savedState.isNullOrBlank() || returnedState.isNullOrBlank() || tokenHash.isNullOrBlank()) return null
            val expected = savedState.toByteArray(StandardCharsets.UTF_8)
            val actual = returnedState.toByteArray(StandardCharsets.UTF_8)
            return tokenHash.takeIf { MessageDigest.isEqual(expected, actual) }
        } finally {
            clearSavedState()
        }
    }
}
