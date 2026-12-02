package com.digitalwardrobe.app.data

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SupabaseAuthTest {
    private lateinit var server: MockWebServer
    private lateinit var auth: SupabaseAuth

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
        auth = SupabaseAuth(server.url("/").toString(), "publishable-test-key", OkHttpClient())
    }
    @After fun tearDown() { server.shutdown() }

    @Test fun signInParsesSessionAndSendsCredentials() = runTest {
        server.enqueue(MockResponse().setBody("""{"access_token":"access-1","refresh_token":"refresh-1","expires_in":3600,"user":{"id":"user-1","email":"me@example.com"}}"""))
        val session = auth.signIn("me@example.com", "secret")
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/auth/v1/token?grant_type=password", request.path)
        assertEquals("publishable-test-key", request.getHeader("apikey"))
        assertTrue(request.body.readUtf8().contains("\"email\":\"me@example.com\""))
        assertEquals("access-1", session.accessToken)
        assertEquals("me@example.com", session.user.email)
    }

    @Test fun signInSurfacesSupabaseErrorDescription() = runTest {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"invalid_grant","error_description":"Invalid login credentials"}"""))
        val failure = runCatching { auth.signIn("no@example.com", "wrong") }.exceptionOrNull()
        assertTrue(failure is ApiException)
        assertEquals("Invalid login credentials", failure?.message)
    }

    @Test fun verifyMagicLinkPostsTokenAndParsesSession() = runTest {
        server.enqueue(MockResponse().setBody("""{"access_token":"magic-access","refresh_token":"magic-refresh","expires_in":3600,"user":{"id":"magic-user","email":"me@example.com"}}"""))
        val session = auth.verifyMagicLink("one-time-hash")
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/auth/v1/verify", request.path)
        assertEquals("publishable-test-key", request.getHeader("apikey"))
        assertEquals("""{"type":"magiclink","token_hash":"one-time-hash"}""", request.body.readUtf8())
        assertEquals("magic-access", session.accessToken)
        assertEquals("magic-refresh", session.refreshToken)
        assertEquals("me@example.com", session.user.email)
    }

    @Test fun verifyMagicLinkSurfacesSupabaseErrorMessage() = runTest {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"msg":"Token has expired"}"""))
        val failure = runCatching { auth.verifyMagicLink("expired-hash") }.exceptionOrNull()
        assertTrue(failure is ApiException)
        assertEquals("Token has expired", failure?.message)
    }

    @Test fun changePasswordUsesPutUserWithCurrentAndNewPasswordAndBearer() = runTest {
        server.enqueue(MockResponse().setBody("""{"id":"u"}"""))
        val session = Session("access-token", "refresh", 3600, User("u"))
        auth.changePassword(session, "new-password-123", "old-password")
        val request = server.takeRequest()
        assertEquals("PUT", request.method)
        assertEquals("/auth/v1/user", request.path)
        assertEquals("Bearer access-token", request.getHeader("Authorization"))
        assertEquals("publishable-test-key", request.getHeader("apikey"))
        assertEquals("{\"password\":\"new-password-123\",\"current_password\":\"old-password\"}", request.body.readUtf8())
    }

    @Test fun changePasswordSurfacesSupabaseFourHundredErrorText() = runTest {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"msg":"Current password is incorrect"}"""))
        val session = Session("access-token", "refresh", 3600, User("u"))
        val failure = runCatching { auth.changePassword(session, "new-password-123", "wrong") }.exceptionOrNull()
        assertTrue(failure is ApiException)
        assertEquals("Current password is incorrect", failure?.message)
    }
}
