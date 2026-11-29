package fr.tramtrain.sncf

import org.junit.Assert.assertEquals
import org.junit.Test

class GtfsImporterTest {
    private val tt = GtfsImporter.import(sampleGtfs(), now = 42)

    @Test
    fun `ne garde que les trains tram-train de la ligne`() {
        assertEquals(setOf(TRIP_A, TRIP_B, TRIP_NIGHT), tt.trips.map { it.tripId }.toSet())
        assertEquals("2026-11-28", tt.feedVersion)
        assertEquals(42, tt.importedAt)
    }

    @Test
    fun `numero, arrets dans l'ordre et jours de circulation`() {
        val a = tt.trips.single { it.tripId == TRIP_A }
        assertEquals("859640", a.number)
        assertEquals(ROUTE, a.routeId)
        assertEquals(listOf("87481002", "87590331", "87481564", "87590372"), a.stops.map { it.uic })
        assertEquals(9 * 3600 + 16 * 60, a.stops[1].departure)
        // Le 1er décembre est ajouté puis retiré (exception_type 2).
        assertEquals(listOf("20261129", "20261130"), a.dates)
    }

    @Test
    fun `heures apres minuit`() {
        val night = tt.trips.single { it.tripId == TRIP_NIGHT }
        assertEquals(24 * 3600 + 30 * 60, night.stops[0].departure)
    }

    @Test
    fun `aller-retour JSON`() {
        assertEquals(tt, TimetableStore.decode(TimetableStore.encode(tt)))
    }

    @Test
    fun `csv avec guillemets`() {
        val csv = CsvReader("a,b\n\"x, y\",\"il dit \"\"oui\"\"\"\n".reader().buffered())
        val rows = mutableListOf<List<String>>()
        csv.forEach { rows += it }
        assertEquals(listOf(listOf("x, y", "il dit \"oui\"")), rows)
    }
}
