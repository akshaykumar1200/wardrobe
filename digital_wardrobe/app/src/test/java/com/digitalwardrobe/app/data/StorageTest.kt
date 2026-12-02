package com.digitalwardrobe.app.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Test

class StorageTest {
    @Test fun buildsAbsoluteSignedUrlFromStorageResponse() = runTest {
        val server = MockWebServer().apply { start() }
        try {
            server.enqueue(MockResponse().setBody("""{"signedURL":"/object/sign/garments/item%2Fshirt.jpg?token=abc"}"""))
            val storage = Storage(server.url("/").toString().trimEnd('/'), "public-key")
            val result = storage.signedUrl("item/shirt.jpg", "access-token")
            val request = server.takeRequest()
            assertEquals("/storage/v1/object/sign/garments/item/shirt.jpg", request.path)
            assertEquals("public-key", request.getHeader("apikey"))
            assertEquals("Bearer access-token", request.getHeader("Authorization"))
            assertEquals(server.url("/storage/v1/object/sign/garments/item%2Fshirt.jpg?token=abc").toString(), result)
        } finally { server.shutdown() }
    }

    @Test fun uploadsBytesToGarmentsPathWithRequiredHeaders() = runTest {
        val server = MockWebServer().apply { start() }
        try {
            server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
            val storage = Storage(server.url("/").toString().trimEnd('/'), "public-key")
            storage.upload("user-1/flats/piece.png", byteArrayOf(1, 2, 3), "image/png", Session("token", "refresh", 3600, User("user-1")))
            val request = server.takeRequest()
            assertEquals("/storage/v1/object/garments/user-1/flats/piece.png", request.path)
            assertEquals("public-key", request.getHeader("apikey"))
            assertEquals("Bearer token", request.getHeader("Authorization"))
            assertEquals("image/png", request.getHeader("Content-Type"))
            assertEquals("false", request.getHeader("x-upsert"))
            assertArrayEquals(byteArrayOf(1, 2, 3), request.body.readByteArray())
        } finally { server.shutdown() }
    }
}
