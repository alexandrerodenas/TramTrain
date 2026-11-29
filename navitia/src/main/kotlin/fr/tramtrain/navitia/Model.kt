package fr.tramtrain.navitia

import java.time.Duration
import java.time.LocalDateTime

/** Une gare de la ligne, telle que connue par Navitia (stop_area). */
data class Station(val id: String, val name: String)

enum class DepartureStatus { ON_TIME, DELAYED, CANCELLED }

/** Un départ direct d'une gare vers une autre. Les heures sont en heure locale (Europe/Paris). */
data class Departure(
    val tripId: String,
    val scheduledDeparture: LocalDateTime,
    val expectedDeparture: LocalDateTime,
    val scheduledArrival: LocalDateTime,
    val expectedArrival: LocalDateTime,
    val direction: String,
    val trainNumber: String?,
    val mode: String?,
    val status: DepartureStatus,
    val messages: List<String> = emptyList(),
) {
    /** Retard au départ en minutes (0 si à l'heure ou supprimé). */
    val delayMinutes: Long
        get() = if (status == DepartureStatus.CANCELLED) 0
        else Duration.between(scheduledDeparture, expectedDeparture).toMinutes().coerceAtLeast(0)
}

class NavitiaException(message: String, cause: Throwable? = null) : Exception(message, cause)
