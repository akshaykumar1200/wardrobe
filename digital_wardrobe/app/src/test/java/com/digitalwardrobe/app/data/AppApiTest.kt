package com.digitalwardrobe.app.data

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AppApiTest {
    private lateinit var site: MockWebServer
    private lateinit var authServer: MockWebServer

    @Before fun setUp() {
        site = MockWebServer().apply { start() }
        authServer = MockWebServer().apply { start() }
    }
    @After fun tearDown() { site.shutdown(); authServer.shutdown() }

    @Test fun sendsDataEnvelopeBearerAndParsesResult() = runTest {
        site.enqueue(MockResponse().setBody("""{"result":{"message":"ok"}}"""))
        val auth = SupabaseAuth(authServer.url("/").toString(), "key")
        val session = Session("access", "refresh", 3600, User("u"))
        val api = AppApi(site.url("/").toString(), auth)
        val (result, _) = api.call("echo", JsonPrimitive("hello"), session) { it.jsonObject["message"].toString().trim('"') }
        val request = site.takeRequest()
        assertEquals("/api/app/echo", request.path)
        assertEquals("Bearer access", request.getHeader("Authorization"))
        assertEquals("{\"data\":\"hello\"}", request.body.readUtf8())
        assertEquals("ok", result)
    }

    @Test fun refreshesOnceAfter401ThenRetriesWithNewBearer() = runTest {
        site.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"expired"}"""))
        site.enqueue(MockResponse().setBody("""{"result":[{"id":"1"}]}"""))
        authServer.enqueue(MockResponse().setBody("""{"access_token":"new-access","refresh_token":"new-refresh","expires_in":3600,"user":{"id":"u"}}"""))
        val auth = SupabaseAuth(authServer.url("/").toString(), "key")
        val api = AppApi(site.url("/").toString(), auth)
        val session = Session("old-access", "old-refresh", 3600, User("u"))
        val (result, updated) = api.call("listItems", appJson.parseToJsonElement("{}"), session) { it.jsonArray.size }
        val first = site.takeRequest()
        val refresh = authServer.takeRequest()
        val retry = site.takeRequest()
        assertEquals("Bearer old-access", first.getHeader("Authorization"))
        assertEquals("/auth/v1/token?grant_type=refresh_token", refresh.path)
        assertTrue(refresh.body.readUtf8().contains("old-refresh"))
        assertEquals("Bearer new-access", retry.getHeader("Authorization"))
        assertEquals(1, result)
        assertEquals("new-access", updated.accessToken)
    }

    @Test fun aiStatusPostsEmptyDataEnvelopeAndParsesStatus() = runTest {
        site.enqueue(MockResponse().setBody("""{"result":{"status":"down","reason":"Renderer offline","since":"2026-11-22T10:00:00Z"}}"""))
        val auth = SupabaseAuth(authServer.url("/").toString(), "key")
        val session = Session("access", "refresh", 3600, User("u"))
        val (status, _) = AppApi(site.url("/").toString(), auth).aiStatus(session)
        val request = site.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/app/aiStatus", request.path)
        assertEquals("Bearer access", request.getHeader("Authorization"))
        assertEquals("{\"data\":{}}", request.body.readUtf8())
        assertEquals("down", status.status)
        assertEquals("Renderer offline", status.reason)
        assertEquals("2026-11-22T10:00:00Z", status.since)
    }

    @Test fun analyzeSkinToneSendsBase64JpegAndParsesProfile() = runTest {
        site.enqueue(MockResponse().setBody("""{"result":{"skin_hex":"#c68642","tone_label":"Warm medium","depth":"medium","undertone":"warm","best":[{"hex":"#aabbcc","name":"Blue"}],"avoid":[],"neutrals":[],"summary":"Warm tones suit you.","analyzedAt":"2026-11-27T10:00:00Z"}}"""))
        val session = Session("access", "refresh", 3600, User("u"))
        val (profile, _) = AppApi(site.url("/").toString(), SupabaseAuth(authServer.url("/").toString(), "key"))
            .analyzeSkinTone(byteArrayOf(1, 2, 3), session)
        val request = site.takeRequest()
        assertEquals("/api/app/analyzeSkinTone", request.path)
        assertEquals("POST", request.method)
        assertEquals("{\"data\":{\"photoBase64\":\"AQID\",\"mime\":\"image/jpeg\"}}", request.body.readUtf8())
        assertEquals("#c68642", profile.skinHex)
        assertEquals("warm", profile.undertone)
        assertEquals("Blue", profile.best.single().name)
    }

    @Test fun shopSuggestionsPostsEmptyDataAndParsesReply() = runTest {
        site.enqueue(MockResponse().setBody("""{"result":{"suggestions":[{"id":"berry-top","label":"Berry top","category":"tops","hex":"#aabbcc","url":"https://www.myntra.com/item","isAffiliate":true,"reason":"A flattering colour for your undertone"}],"general":{"label":"Shop all colours","url":"https://www.myntra.com"},"disclosure":"We may earn a commission."}}"""))
        val session = Session("access", "refresh", 3600, User("u"))
        val (shop, _) = AppApi(site.url("/").toString(), SupabaseAuth(authServer.url("/").toString(), "key"))
            .shopSuggestions(session)
        val request = site.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/app/shopSuggestions", request.path)
        assertEquals("Bearer access", request.getHeader("Authorization"))
        assertEquals("{\"data\":{}}", request.body.readUtf8())
        assertEquals("Berry top", shop.suggestions.single().label)
        assertEquals("#aabbcc", shop.suggestions.single().hex)
        assertTrue(shop.suggestions.single().isAffiliate)
        assertEquals("Shop all colours", shop.general?.label)
        assertEquals("We may earn a commission.", shop.disclosure)
    }

    @Test fun listItemsParsesColourFit() = runTest {
        site.enqueue(MockResponse().setBody("""{"result":[{"id":"i1","name":"Jacket","category":"topwear","colourFit":"suits"}]}"""))
        val session = Session("access", "refresh", 3600, User("u"))
        val (items, _) = AppApi(site.url("/").toString(), SupabaseAuth(authServer.url("/").toString(), "key"))
            .listItems("all", null, session)
        assertEquals("suits", items.single().colourFit)
    }

    @Test fun updateItemPostsFieldsAndDecodesItem() = runTest {
        site.enqueue(MockResponse().setBody("""{"result":{"id":"i1","name":"Blue shirt","category":"topwear","color":"#123456"}}"""))
        val session = Session("access", "refresh", 3600, User("u"))
        val (item, _) = AppApi(site.url("/").toString(), SupabaseAuth(authServer.url("/").toString(), "key"))
            .updateItem("i1", "Blue shirt", "topwear", "#123456", session)
        val request = site.takeRequest()
        assertEquals("/api/app/updateItem", request.path)
        assertEquals("{\"data\":{\"id\":\"i1\",\"name\":\"Blue shirt\",\"category\":\"topwear\",\"color\":\"#123456\"}}", request.body.readUtf8())
        assertEquals("Blue shirt", item.name)
    }

    @Test fun deleteItemPostsIdAndReturnsServerResult() = runTest {
        site.enqueue(MockResponse().setBody("""{"result":{"deleted":"i1"}}"""))
        val session = Session("access", "refresh", 3600, User("u"))
        val (result, _) = AppApi(site.url("/").toString(), SupabaseAuth(authServer.url("/").toString(), "key")).deleteItem("i1", session)
        val request = site.takeRequest()
        assertEquals("/api/app/deleteItem", request.path)
        assertEquals("{\"data\":{\"id\":\"i1\"}}", request.body.readUtf8())
        assertEquals("i1", result.jsonObject["deleted"].toString().trim('"'))
    }

    @Test fun deleteAccountPostsExplicitConfirmationAndReturnsServerResult() = runTest {
        site.enqueue(MockResponse().setBody("""{"result":{"deleted":true,"files":3}}"""))
        val session = Session("access", "refresh", 3600, User("u"))
        val (result, _) = AppApi(site.url("/").toString(), SupabaseAuth(authServer.url("/").toString(), "key"))
            .deleteAccount(session)
        val request = site.takeRequest()
        assertEquals("/api/app/deleteAccount", request.path)
        assertEquals("{\"data\":{\"confirm\":\"DELETE\"}}", request.body.readUtf8())
        assertEquals("true", result.jsonObject["deleted"].toString())
        assertEquals("3", result.jsonObject["files"].toString())
    }

    @Test fun wearFunctionsSendWebsiteDataBodiesAndDecodeResults() = runTest {
        site.enqueue(MockResponse().setBody("""{"result":[{"id":"w1","wornOn":"2026-11-28","items":[{"itemId":"i1","name":"Coat","available":true}]}]}"""))
        site.enqueue(MockResponse().setBody("""{"result":{"id":"w2","wornOn":"2026-11-27","items":[{"itemId":"i1","name":"Coat","available":true}]}}"""))
        site.enqueue(MockResponse().setBody("""{"result":{"counts":{"i1":2},"lastWorn":{"i1":"2026-11-28"}}}"""))
        val session = Session("access", "refresh", 3600, User("u"))
        val api = AppApi(site.url("/").toString(), SupabaseAuth(authServer.url("/").toString(), "key"))
        val (events, _) = api.listWears(session)
        val listRequest = site.takeRequest()
        assertEquals("/api/app/listWears", listRequest.path)
        assertEquals("{\"data\":{}}", listRequest.body.readUtf8())
        assertEquals("Coat", events.single().items.single().name)
        api.logWear(listOf("i1", "i2"), "2026-11-27", session)
        val logRequest = site.takeRequest()
        assertEquals("/api/app/logWear", logRequest.path)
        assertEquals("{\"data\":{\"itemIds\":[\"i1\",\"i2\"],\"wornOn\":\"2026-11-27\"}}", logRequest.body.readUtf8())
        val (stats, _) = api.wearStats(session)
        val statsRequest = site.takeRequest()
        assertEquals("/api/app/wearStats", statsRequest.path)
        assertEquals("{\"data\":{}}", statsRequest.body.readUtf8())
        assertEquals(2, stats.counts["i1"])
        assertEquals("2026-11-28", stats.lastWorn["i1"])
    }

    @Test fun createManualItemPostsOptionalPhotoAndColorShare() = runTest {
        site.enqueue(MockResponse().setBody("""{"result":{"id":"i2","name":"Coat","category":"topwear","color":"#abcdef","imagePath":"u/manual/a.jpg","isManual":true}}"""))
        val session = Session("access", "refresh", 3600, User("u"))
        val (item, _) = AppApi(site.url("/").toString(), SupabaseAuth(authServer.url("/").toString(), "key"))
            .createManualItem(ManualItemInput("Coat", "topwear", "#abcdef", "u/manual/a.jpg"), session)
        val request = site.takeRequest()
        assertEquals("/api/app/createManualItem", request.path)
        assertEquals("{\"data\":{\"name\":\"Coat\",\"category\":\"topwear\",\"color\":\"#abcdef\",\"colors\":[{\"hex\":\"#abcdef\",\"share\":1}],\"imagePath\":\"u/manual/a.jpg\"}}", request.body.readUtf8())
        assertEquals("i2", item.id)
    }

    @Test fun getCalendarMonthPostsMonthAndMapsOutfitAndWearHistory() = runTest {
        site.enqueue(MockResponse().setBody("""{"result":{"month":"2026-11","days":[{"date":"2026-11-27","top":{"id":"t1","name":"Linen shirt","category":"topwear","color":"#fff","imagePath":"u/t.png","completedPath":null,"colourFit":"suits"},"bottom":null,"shoes":null,"accessory":null,"worn":false}],"lastWorn":{"t1":"2026-11-20"}}}"""))
        val session = Session("access", "refresh", 3600, User("u"))
        val (month, _) = AppApi(site.url("/").toString(), SupabaseAuth(authServer.url("/").toString(), "key")).getCalendarMonth("2026-11", session)
        val request = site.takeRequest()
        assertEquals("/api/app/getCalendarMonth", request.path)
        assertEquals("{\"data\":{\"month\":\"2026-11\"}}", request.body.readUtf8())
        assertEquals("Linen shirt", month.days.single().top?.name)
        assertEquals("2026-11-20", month.lastWorn["t1"])
    }

    @Test fun markWornPostsDateAndTodayAndReturnsWearId() = runTest {
        site.enqueue(MockResponse().setBody("""{"result":{"wearId":"wear-1","alreadyRecorded":false}}"""))
        val session = Session("access", "refresh", 3600, User("u"))
        val (wearId, _) = AppApi(site.url("/").toString(), SupabaseAuth(authServer.url("/").toString(), "key")).markWorn("2026-11-27", "2026-11-27", session)
        val request = site.takeRequest()
        assertEquals("/api/app/markWorn", request.path)
        assertEquals("{\"data\":{\"date\":\"2026-11-27\",\"today\":\"2026-11-27\"}}", request.body.readUtf8())
        assertEquals("wear-1", wearId)
    }

    @Test fun planWeekSendsModeAndDefaultsOlderWeekMetadata() = runTest {
        site.enqueue(MockResponse().setBody("""{"result":{"days":[{"date":"2026-11-30","top":null,"bottom":null,"shoes":null,"accessory":null}]}}"""))
        val session = Session("access", "refresh", 3600, User("u"))
        val (week, _) = AppApi(site.url("/").toString(), SupabaseAuth(authServer.url("/").toString(), "key"))
            .planWeek("2026-11-30", 13, "repeat", session)
        val request = site.takeRequest()
        assertEquals("/api/app/planWeek", request.path)
        assertEquals("{\"data\":{\"start\":\"2026-11-30\",\"seed\":13,\"mode\":\"repeat\"}}", request.body.readUtf8())
        assertEquals("new", week.days.single().from)
        assertNull(week.notice)
    }

    @Test fun listOutfitsPostsEmptyDataObject() = runTest {
        site.enqueue(MockResponse().setBody("""{"result":[{"id":"o1","name":"Blue day","createdAt":"today","items":[{"itemId":"i1","name":"Shirt","available":true,"imagePath":"u/i.png"}]}]}"""))
        val session = Session("access", "refresh", 3600, User("u"))
        val (outfits, _) = AppApi(site.url("/").toString(), SupabaseAuth(authServer.url("/").toString(), "key")).listOutfits(session)
        val request = site.takeRequest()
        assertEquals("/api/app/listOutfits", request.path)
        assertEquals("{\"data\":{}}", request.body.readUtf8())
        assertEquals("Blue day", outfits.single().name)
        assertEquals("i1", outfits.single().items.single().itemId)
    }

    @Test fun createOutfitPostsNameAndIds() = runTest {
        site.enqueue(MockResponse().setBody("""{"result":{"id":"o1","name":"Weekend","createdAt":"today"}}"""))
        val session = Session("access", "refresh", 3600, User("u"))
        val (outfit, _) = AppApi(site.url("/").toString(), SupabaseAuth(authServer.url("/").toString(), "key")).createOutfit("Weekend", listOf("i1", "i2"), session)
        val request = site.takeRequest()
        assertEquals("/api/app/createOutfit", request.path)
        assertEquals("{\"data\":{\"name\":\"Weekend\",\"itemIds\":[\"i1\",\"i2\"]}}", request.body.readUtf8())
        assertEquals("o1", outfit.id)
    }

    @Test fun deleteOutfitPostsId() = runTest {
        site.enqueue(MockResponse().setBody("""{"result":{"deleted":"o1"}}"""))
        val session = Session("access", "refresh", 3600, User("u"))
        AppApi(site.url("/").toString(), SupabaseAuth(authServer.url("/").toString(), "key")).deleteOutfit("o1", session)
        val request = site.takeRequest()
        assertEquals("/api/app/deleteOutfit", request.path)
        assertEquals("{\"data\":{\"id\":\"o1\"}}", request.body.readUtf8())
    }

    @Test fun scoreComboPostsItemIds() = runTest {
        site.enqueue(MockResponse().setBody("""{"result":{"score":82,"verdict":"strong","notes":["Good contrast"]}}"""))
        val session = Session("access", "refresh", 3600, User("u"))
        val (score, _) = AppApi(site.url("/").toString(), SupabaseAuth(authServer.url("/").toString(), "key")).scoreCombo(listOf("i1", "i2"), session)
        val request = site.takeRequest()
        assertEquals("/api/app/scoreCombo", request.path)
        assertEquals("{\"data\":{\"itemIds\":[\"i1\",\"i2\"]}}", request.body.readUtf8())
        assertEquals(82, score.score)
        assertEquals("strong", score.verdict)
    }

    @Test fun recommendOutfitsPostsLimit() = runTest {
        site.enqueue(MockResponse().setBody("""{"result":{"suggestions":[{"items":[{"id":"i1","name":"Shirt","category":"topwear"}],"score":71,"verdict":"solid","notes":[]}],"guidance":"Pick a bottom"}}"""))
        val session = Session("access", "refresh", 3600, User("u"))
        val (result, _) = AppApi(site.url("/").toString(), SupabaseAuth(authServer.url("/").toString(), "key")).recommendOutfits(5, session)
        val request = site.takeRequest()
        assertEquals("/api/app/recommendOutfits", request.path)
        assertEquals("{\"data\":{\"limit\":5}}", request.body.readUtf8())
        assertEquals("i1", result.suggestions.single().items.single().id)
        assertEquals("Pick a bottom", result.guidance)
    }

    @Test fun outfitResponseDefaultsMissingOptionalFields() = runTest {
        site.enqueue(MockResponse().setBody("""{"result":[{"id":"o2","name":"Old outfit"}]}"""))
        val session = Session("access", "refresh", 3600, User("u"))
        val (outfits, _) = AppApi(site.url("/").toString(), SupabaseAuth(authServer.url("/").toString(), "key")).listOutfits(session)
        assertTrue(outfits.single().items.isEmpty())
        assertEquals("", outfits.single().createdAt)
    }
}
