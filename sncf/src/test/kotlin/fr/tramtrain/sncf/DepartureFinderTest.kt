package fr.tramtrain.sncf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class DepartureFinderTest {
    private val tt = GtfsImporter.import(sampleGtfs())
    private val chapelle = TramTrainLine.LA_CHAPELLE_CENTRE.uic
    private val nantes = TramTrainLine.NANTES.uic
    private val sunday8h = LocalDateTime.of(2026, 11, 29, 8, 0)

    private val day = java.time.Duration.ofHours(30)

    @Test
    fun `l'horizon par defaut limite aux 20 prochaines heures`() {
        val deps = DepartureFinder.next(tt, RealtimeFeed.EMPTY, nantes, chapelle, sunday8h)
        assertEquals(2, deps.size)
    }

    private fun epoch(t: LocalDateTime) = t.atZone(DepartureFinder.ZONE).toEpochSecond()

    @Test
    fun `horaires theoriques sans temps reel`() {
        val deps = DepartureFinder.next(tt, RealtimeFeed.EMPTY, nantes, chapelle, sunday8h, horizon = day)
        assertEquals(listOf(LocalDateTime.of(2026, 11, 29, 9, 10), LocalDateTime.of(2026, 11, 30, 0, 30),
            LocalDateTime.of(2026, 11, 30, 9, 10)), deps.map { it.scheduledDeparture })
        val first = deps.first()
        assertEquals(LocalDateTime.of(2026, 11, 29, 9, 25), first.scheduledArrival)
        assertEquals("Châteaubriant", first.direction)
        assertEquals("859640", first.trainNumber)
        assertEquals(DepartureStatus.ON_TIME, first.status)
        assertFalse(first.realtime)
    }

    @Test
    fun `le sens inverse ne propose pas les trains aller`() {
        // TRIP_B ne circule que le lundi 30.
        val deps = DepartureFinder.next(tt, RealtimeFeed.EMPTY, chapelle, nantes, sunday8h, horizon = day)
        assertEquals(listOf(LocalDateTime.of(2026, 11, 30, 7, 59)), deps.map { it.scheduledDeparture })
    }

    @Test
    fun `retard donne par l'heure absolue`() {
        val rt = GtfsRealtime.parse(tripUpdateFeed(tripUpdate(TRIP_A, "20261129", false,
            stopUpdate(sp(nantes), depDelay = 0, depTime = epoch(LocalDateTime.of(2026, 11, 29, 9, 22))))))
        val d = DepartureFinder.next(tt, rt, nantes, chapelle, sunday8h).first()
        assertEquals(DepartureStatus.DELAYED, d.status)
        assertEquals(12, d.delayMinutes)
        assertEquals(LocalDateTime.of(2026, 11, 29, 9, 37), d.expectedArrival) // retard propagé
        assertTrue(d.realtime)
    }

    @Test
    fun `retard propage depuis un arret en amont`() {
        val rt = GtfsRealtime.parse(tripUpdateFeed(tripUpdate(TRIP_A, "20261129", false,
            stopUpdate(sp(nantes), depDelay = 300))))
        val d = DepartureFinder.next(tt, rt, "87590331", chapelle, sunday8h).first()
        assertEquals(5, d.delayMinutes)
    }

    @Test
    fun `le temps reel d'un autre jour ne s'applique pas`() {
        val rt = GtfsRealtime.parse(tripUpdateFeed(tripUpdate(TRIP_A, "20261130", true)))
        val deps = DepartureFinder.next(tt, rt, nantes, chapelle, sunday8h, horizon = day)
        assertEquals(DepartureStatus.ON_TIME, deps.first().status)
        assertEquals(DepartureStatus.CANCELLED, deps.last().status)
    }

    @Test
    fun `train supprime ou arret saute`() {
        val cancelled = GtfsRealtime.parse(tripUpdateFeed(tripUpdate(TRIP_A, "20261129", true)))
        assertEquals(DepartureStatus.CANCELLED, DepartureFinder.next(tt, cancelled, nantes, chapelle, sunday8h).first().status)
        val skipped = GtfsRealtime.parse(tripUpdateFeed(tripUpdate(TRIP_A, "20261129", false,
            stopUpdate(sp(chapelle), skipped = true))))
        val d = DepartureFinder.next(tt, skipped, nantes, chapelle, sunday8h).first()
        assertEquals(DepartureStatus.CANCELLED, d.status)
        assertEquals(0, d.delayMinutes)
    }

    @Test
    fun `un train parti n'est plus affiche, sauf s'il est en retard`() {
        val at920 = LocalDateTime.of(2026, 11, 29, 9, 20)
        assertTrue(DepartureFinder.next(tt, RealtimeFeed.EMPTY, nantes, chapelle, at920)
            .none { it.scheduledDeparture == LocalDateTime.of(2026, 11, 29, 9, 10) })
        val rt = GtfsRealtime.parse(tripUpdateFeed(tripUpdate(TRIP_A, "20261129", false,
            stopUpdate(sp(nantes), depDelay = 900))))
        assertEquals(LocalDateTime.of(2026, 11, 29, 9, 25),
            DepartureFinder.next(tt, rt, nantes, chapelle, at920).first().expectedDeparture)
    }

    @Test
    fun `message de perturbation rattache au train`() {
        val feed = proto { msg(2, proto { str(1, "a1"); msg(5, proto {
            msg(5, proto { msg(4, proto { str(1, "OCELO859640F") }) })
            msg(10, proto { msg(1, proto { str(1, "Incident"); str(2, "fr") }) })
            msg(11, proto { msg(1, proto { str(1, "Panne de signalisation"); str(2, "fr") }) })
        }) }) }.toBytes()
        val rt = GtfsRealtime.parse(ByteArray(0), feed)
        assertEquals(1, rt.alerts.size)
        val d = DepartureFinder.next(tt, rt, nantes, chapelle, sunday8h).first()
        assertEquals(listOf("Incident : Panne de signalisation"), d.messages)
        // Le train de nuit (autre numéro) n'est pas concerné.
        assertTrue(DepartureFinder.next(tt, rt, nantes, chapelle, sunday8h)[1].messages.isEmpty())
    }
}
