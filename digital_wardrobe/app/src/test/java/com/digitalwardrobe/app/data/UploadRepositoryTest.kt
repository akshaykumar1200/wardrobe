package com.digitalwardrobe.app.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Base64

class UploadRepositoryTest {
    private lateinit var site: MockWebServer
    private lateinit var laptop: MockWebServer
    private lateinit var storageServer: MockWebServer
    private lateinit var authServer: MockWebServer
    private val session = Session("access", "refresh", 3600, User("user-7"))

    @Before fun setUp() {
        site = MockWebServer().apply { start() }
        laptop = MockWebServer().apply { start() }
        storageServer = MockWebServer().apply { start() }
        authServer = MockWebServer().apply { start() }
    }
    @After fun tearDown() { site.shutdown(); laptop.shutdown(); storageServer.shutdown(); authServer.shutdown() }

    private fun repository() : UploadRepository {
        val auth = SupabaseAuth(authServer.url("/").toString(), "key")
        val app = AppApi(site.url("/").toString(), auth)
        val laptopApi = LaptopApi(app, auth, { session }, versionName = "1.0")
        val storage = Storage(storageServer.url("/").toString(), "key", auth = auth)
        var id = 0
        return UploadRepository(laptopApi, app, storage, { "user-7" }, { session }) { "id-${++id}" }
    }

    private fun laptopUrl() = """{"result":{"url":"${laptop.url("/").toString().trimEnd('/')}"}}"""

    @Test fun nonDuplicateUploadsPhotoCutoutsAndDeliversFlatlay() = runTest {
        storageServer.enqueue(MockResponse())
        storageServer.enqueue(MockResponse())
        site.enqueue(MockResponse().setBody("""{"result":{"uploadId":"up-1","photoPath":"user-7/originals/id-1.jpg","duplicate":false,"candidates":[]}}"""))
        site.enqueue(MockResponse().setBody(laptopUrl()))
        laptop.enqueue(MockResponse().setBody("""{"items":[{"name":"Jacket","category":"topwear","color":"#abcdef","png_base64":"${Base64.getEncoder().encodeToString(byteArrayOf(7,6))}","flatlay_id":"flat-1","is_flatlay":false}],"notice":"Looks good","seconds":2}"""))
        laptop.enqueue(MockResponse().setResponseCode(200))

        val draft = repository().prepare(byteArrayOf(1, 2, 3))
        val photo = storageServer.takeRequest()
        val cutout = storageServer.takeRequest()
        val begin = site.takeRequest()
        val cutoutRequest = laptop.takeRequest()
        val delivery = laptop.takeRequest()
        assertEquals("/storage/v1/object/garments/user-7/originals/id-1.jpg", photo.path)
        assertEquals("image/jpeg", photo.getHeader("Content-Type"))
        assertEquals("false", photo.getHeader("x-upsert"))
        assertEquals("/api/app/beginAppUpload", begin.path)
        assertEquals("Bearer access", begin.getHeader("Authorization"))
        assertEquals("/api/app/cutout", cutoutRequest.path)
        assertEquals("/storage/v1/object/garments/user-7/flats/id-2.png", cutout.path)
        assertEquals("image/png", cutout.getHeader("Content-Type"))
        assertEquals("/api/app/flatlay/flat-1/deliver", delivery.path)
        assertEquals("up-1", draft.uploadId)
        assertEquals("Looks good", draft.notice)
        val candidate = draft.candidates.single()
        assertEquals("Jacket", candidate["name"]?.toString()?.trim('"'))
        assertEquals("user-7/flats/id-2.png", candidate["cutoutPath"]?.toString()?.trim('"'))
        assertEquals("flat-1", candidate["flatlayId"]?.toString()?.trim('"'))
        assertTrue(candidate["colors"].toString().contains("\"share\":1"))
    }

    @Test fun duplicateNeverContactsLaptopAndPreservesCandidates() = runTest {
        storageServer.enqueue(MockResponse())
        site.enqueue(MockResponse().setBody("""{"result":{"uploadId":"up-dup","photoPath":"user-7/originals/id-1.jpg","duplicate":true,"candidates":[{"id":"existing","name":"Saved"}]}}"""))
        val draft = repository().prepare(byteArrayOf(1))
        assertEquals("existing", draft.candidates.single()["id"]?.toString()?.trim('"'))
        assertEquals(0, laptop.requestCount)
        assertEquals(1, site.requestCount)
    }

    @Test fun deliveryFailureDoesNotFailPrepare() = runTest {
        storageServer.enqueue(MockResponse())
        storageServer.enqueue(MockResponse())
        site.enqueue(MockResponse().setBody("""{"result":{"uploadId":"up-1","photoPath":"photo","duplicate":false,"candidates":[]}}"""))
        site.enqueue(MockResponse().setBody(laptopUrl()))
        laptop.enqueue(MockResponse().setBody("""{"items":[{"name":"Top","category":"topwear","color":"red","png_base64":"${Base64.getEncoder().encodeToString(byteArrayOf(2))}","flatlay_id":"flat-x","is_flatlay":false}],"notice":null,"seconds":1}"""))
        laptop.enqueue(MockResponse().setResponseCode(500).setBody("""{"error":"delivery unavailable"}"""))
        val draft = repository().prepare(byteArrayOf(1))
        assertFalse(draft.candidates.isEmpty())
        assertEquals(2, laptop.requestCount)
    }
}
