package fr.tramtrain.navitia

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.time.LocalDateTime

class NavitiaClientTest {
    private val server = MockWebServer()
    private val requests = mutableListOf<RecordedRequest>()

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(requests) { requests += request }
                val path = request.path.orEmpty()
                return when {
                    request.getHeader("Authorization") != "Basic dGVzdGtleTo=" -> MockResponse().setResponseCode(401)
                    path.contains("/places") -> MockResponse().setBody(fixture("places.json"))
                    path.contains("data_freshness=realtime") -> MockResponse().setBody(fixture("journeys_realtime.json"))
                    path.contains("data_freshness=base_schedule") -> MockResponse().setBody(fixture("journeys_base.json"))
                    else -> MockResponse().setResponseCode(500)
                }
            }
        }
        server.start()
    }

    @After fun stop() = server.shutdown()

    private fun client(key: String = "testkey") = NavitiaClient(key, server.url("/v1/coverage/sncf/").toString())

    @Test
    fun `trouve une gare`() = runBlocking {
        val station = client().findStation("Châteaubriant")
        assertEquals(Station("stop_area:SNCF:87471300", "Châteaubriant (Châteaubriant)"), station)
        val url = requests.single().requestUrl!!
        assertEquals("/v1/coverage/sncf/places", url.encodedPath)
        assertEquals("stop_area", url.queryParameter("type[]"))
    }

    @Test
    fun `combine temps reel et theorique`() = runBlocking {
        val deps = client().nextDepartures("A", "B", LocalDateTime.of(2026, 11, 29, 7, 15))
        assertEquals(4, deps.size)
        assertEquals(DepartureStatus.CANCELLED, deps[2].status)
        val url = requests.first().requestUrl!!
        assertEquals("20261129T071500", url.queryParameter("datetime"))
        assertEquals("0", url.queryParameter("max_nb_transfers"))
        assertEquals(2, requests.size)
    }

    @Test
    fun `cle refusee`() = runBlocking {
        try {
            client("mauvaise").nextDepartures("A", "B")
            fail("exception attendue")
        } catch (e: NavitiaException) {
            assertTrue(e.message!!.contains("Clé"))
        }
    }
}
