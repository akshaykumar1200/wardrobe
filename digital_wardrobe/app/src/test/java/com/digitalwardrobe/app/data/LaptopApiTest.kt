package com.digitalwardrobe.app.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Base64

class LaptopApiTest {
    private lateinit var site: MockWebServer
    private lateinit var laptop: MockWebServer
    private lateinit var authServer: MockWebServer
    private val session = Session("access", "refresh", 3600, User("u"))

    @Before fun setUp() {
        site = MockWebServer().apply { start() }
        laptop = MockWebServer().apply { start() }
        authServer = MockWebServer().apply { start() }
    }
    @After fun tearDown() { site.shutdown(); laptop.shutdown(); authServer.shutdown() }

    private fun api(provider: suspend () -> Session = { session }) = LaptopApi(
        AppApi(site.url("/").toString(), SupabaseAuth(authServer.url("/").toString(), "key")),
        SupabaseAuth(authServer.url("/").toString(), "key"), provider, versionName = "9.8",
    )

    private fun laptopUrl(server: MockWebServer = laptop) = """{"result":{"url":"${server.url("/").toString().trimEnd('/')}"}}"""

    @Test fun cutoutSendsHeadersMultipartAndDecodesCutoutData() = runTest {
        site.enqueue(MockResponse().setBody(laptopUrl()))
        laptop.enqueue(MockResponse().setBody("""{"items":[{"name":"Shirt","category":"topwear","color":"#123456","confidence":0.9,"width":10,"height":20,"png_base64":"${Base64.getEncoder().encodeToString(byteArrayOf(1,2,3))}","flatlay_id":"f1","is_flatlay":false}],"notice":"ok","seconds":1.2}"""))
        val result = api().cutout(byteArrayOf(9, 8))
        val request = laptop.takeRequest()
        assertEquals("Bearer access", request.getHeader("Authorization"))
        assertEquals("1", request.getHeader("ngrok-skip-browser-warning"))
        assertEquals("DigitalWardrobe-Android/9.8", request.getHeader("User-Agent"))
        assertTrue(request.body.readUtf8().contains("name=\"image\""))
        assertEquals("Shirt", result.items.single().name)
        assertArrayEquals(byteArrayOf(1, 2, 3), Base64.getDecoder().decode(result.items.single().pngBase64))
        assertEquals("ok", result.notice)
    }

    @Test fun refreshesLaptopUrlAfter530AndRetriesOnNewAddress() = runTest {
        val newLaptop = MockWebServer().apply { start() }
        try {
            site.enqueue(MockResponse().setBody(laptopUrl()))
            laptop.enqueue(MockResponse().setResponseCode(530).setBody("cloudflare"))
            site.enqueue(MockResponse().setBody(laptopUrl(newLaptop)))
            newLaptop.enqueue(MockResponse().setBody("""{"items":[],"notice":null,"seconds":0}"""))
            assertTrue(api().cutout(byteArrayOf(1)).items.isEmpty())
            assertEquals("/api/app/laptopUrl", site.takeRequest().path)
            assertEquals("/api/app/laptopUrl", site.takeRequest().path)
            assertEquals(1, newLaptop.requestCount)
        } finally { newLaptop.shutdown() }
    }

    @Test fun refreshesTokenOnceAfterLaptop401() = runTest {
        site.enqueue(MockResponse().setBody(laptopUrl()))
        laptop.enqueue(MockResponse().setResponseCode(401).setBody("{}"))
        laptop.enqueue(MockResponse().setBody("""{"items":[],"notice":null,"seconds":0}"""))
        authServer.enqueue(MockResponse().setBody("""{"access_token":"new","refresh_token":"new-refresh","expires_in":3600,"user":{"id":"u"}}"""))
        api().cutout(byteArrayOf(1))
        assertEquals("Bearer access", laptop.takeRequest().getHeader("Authorization"))
        assertEquals("/auth/v1/token?grant_type=refresh_token", authServer.takeRequest().path)
        assertEquals("Bearer new", laptop.takeRequest().getHeader("Authorization"))
    }

    @Test fun mapsPictureNotFoundToFailed() = runTest {
        site.enqueue(MockResponse().setBody(laptopUrl()))
        laptop.enqueue(MockResponse().setResponseCode(404).setBody("{}"))
        assertEquals(PictureStatus.Failed, api().pictureStatus("gone"))
    }
}
