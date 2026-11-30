package fr.tramtrain.sncf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class TrainNomadeTest {
    private val tt = GtfsImporter.import(sampleGtfs())
    private val nantes = TramTrainLine.NANTES.uic
    private val chapelle = TramTrainLine.LA_CHAPELLE_CENTRE.uic

    // Format réel de https://api.trainnomade.fr/gare/{uic}.json (extrait réduit).
    private fun board(jour: String, passages: String) = TrainNomade.parse("""
        {"source":"SNCF, SIRI Lite estimated timetable (transport.data.gouv.fr, ODbL)",
         "jour":"$jour","perime_apres":"${jour}T08:58:45+01:00","maintenant_s":31440,
         "noms":{"87481002":"Nantes"},"passages":[$passages,
         {"n":"859765","d":29580,"rd":300,"v":"8","p":1,"pr":"regionalRail","o":"87481002","de":"87481440","s":"87481002"}]}
    """.trimIndent())

    @Test
    fun `retard et voie rattaches au bon train`() {
        val b = board("2026-11-29", """{"n":"859640","d":33000,"rd":420,"v":"55","pr":"tramTrain","o":"87481002","de":"87590372","s":"87481002"}""")
        val updates = TrainNomade.toTripUpdates(b, tt)
        assertEquals(setOf("$TRIP_A|20261129"), updates.keys)
        val rt = RealtimeFeed(0, updates, emptyList())
        val d = DepartureFinder.next(tt, rt, nantes, chapelle, LocalDateTime.of(2026, 11, 29, 8, 0)).first()
        assertEquals(7, d.delayMinutes)
        assertEquals(DepartureStatus.DELAYED, d.status)
        assertEquals("55", d.platform)
        assertTrue(d.realtime)
    }

    @Test
    fun `arret supprime`() {
        val b = board("2026-11-29", """{"n":"859640","a":33900,"d":33900,"x":1,"pr":"tramTrain","s":"87481564"}""")
        val rt = RealtimeFeed(0, TrainNomade.toTripUpdates(b, tt), emptyList())
        val d = DepartureFinder.next(tt, rt, nantes, chapelle, LocalDateTime.of(2026, 11, 29, 8, 0)).first()
        assertEquals(DepartureStatus.CANCELLED, d.status)
    }

    @Test
    fun `train apres minuit rattache au jour de circulation de la veille`() {
        // 24:30 le 29 = 00:30 (1800 s) dans le tableau du 30.
        val b = board("2026-11-30", """{"n":"859699","d":1800,"rd":120,"pr":"tramTrain","s":"87481002"}""")
        assertEquals(setOf("$TRIP_NIGHT|20261129"), TrainNomade.toTripUpdates(b, tt).keys)
    }

    @Test
    fun `heure differente ou jour sans circulation ignores`() {
        assertTrue(TrainNomade.toTripUpdates(board("2026-11-29", """{"n":"859640","d":33060,"s":"87481002"}"""), tt).isEmpty())
        assertTrue(TrainNomade.toTripUpdates(board("2026-12-05", """{"n":"859640","d":33000,"s":"87481002"}"""), tt).isEmpty())
    }

    @Test
    fun `peremption`() {
        val b = board("2026-11-29", """{"n":"1","s":"1"}""")
        assertFalse(b.expired(LocalDateTime.of(2026, 11, 29, 8, 50)))
        assertTrue(b.expired(LocalDateTime.of(2026, 11, 29, 9, 0)))
    }
}
