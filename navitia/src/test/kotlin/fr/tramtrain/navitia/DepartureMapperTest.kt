package fr.tramtrain.navitia

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class DepartureMapperTest {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private fun load(name: String) =
        DepartureMapper.map(json.decodeFromString(JourneysResponse.serializer(), fixture(name)))

    @Test
    fun `garde uniquement les trajets directs`() {
        val deps = load("journeys_realtime.json")
        assertEquals(listOf("858401", "858403", "858407"), deps.map { it.trainNumber })
    }

    @Test
    fun `calcule le retard a partir de l'horaire theorique`() {
        val delayed = load("journeys_realtime.json")[1]
        assertEquals(DepartureStatus.DELAYED, delayed.status)
        assertEquals(12, delayed.delayMinutes)
        assertEquals(LocalDateTime.of(2026, 11, 29, 8, 20), delayed.scheduledDeparture)
        assertEquals(LocalDateTime.of(2026, 11, 29, 8, 32), delayed.expectedDeparture)
        assertEquals(listOf("Retard dû à un incident de signalisation"), delayed.messages)
    }

    @Test
    fun `train a l'heure`() {
        val first = load("journeys_realtime.json")[0]
        assertEquals(DepartureStatus.ON_TIME, first.status)
        assertEquals(0, first.delayMinutes)
        assertEquals("Châteaubriant", first.direction)
        assertEquals("Tram-train", first.mode)
    }

    @Test
    fun `un train theorique absent du temps reel est supprime`() {
        val merged = DepartureMapper.merge(load("journeys_base.json"), load("journeys_realtime.json"))
        val byNumber = merged.associateBy { it.trainNumber }
        assertEquals(DepartureStatus.CANCELLED, byNumber.getValue("858405").status)
        assertEquals(0, byNumber.getValue("858405").delayMinutes)
        assertEquals(DepartureStatus.DELAYED, byNumber.getValue("858403").status)
        // 12h20 est après le dernier départ temps réel : on ne peut pas conclure, on l'ignore.
        assertEquals(false, "858409" in byNumber)
        assertEquals(listOf("858401", "858403", "858405", "858407"), merged.map { it.trainNumber })
    }

    @Test
    fun `suppression signalee par une perturbation NO_SERVICE`() {
        val body = """
            {"journeys":[{"sections":[{"type":"public_transport",
              "departure_date_time":"20261129T072000","arrival_date_time":"20261129T083500",
              "display_informations":{"trip_short_name":"1","links":[{"type":"disruption","id":"x"}]}}]}],
             "disruptions":[{"id":"x","status":"active","severity":{"effect":"NO_SERVICE"},"messages":[{"text":"Train supprimé"}]}]}
        """.trimIndent()
        val dep = DepartureMapper.map(json.decodeFromString(JourneysResponse.serializer(), body)).single()
        assertEquals(DepartureStatus.CANCELLED, dep.status)
        assertEquals(listOf("Train supprimé"), dep.messages)
    }

    @Test
    fun `nettoie la direction`() {
        assertEquals("Nantes", DepartureMapper.cleanDirection("Nantes (Nantes)"))
        assertEquals("Babinière (La Chapelle-sur-Erdre)", DepartureMapper.cleanDirection("Babinière (La Chapelle-sur-Erdre)"))
        assertEquals("", DepartureMapper.cleanDirection(null))
    }
}
