package fr.tramtrain.sncf

import kotlinx.serialization.Serializable
import java.time.Duration
import java.time.LocalDateTime

/** Horaires théoriques de la ligne, extraits du GTFS SNCF. */
@Serializable
data class Timetable(
    val feedVersion: String,
    /** Date de création locale (epoch millis), pour savoir quand recharger. */
    val importedAt: Long,
    val trips: List<Trip>,
)

@Serializable
data class Trip(
    val tripId: String,
    val number: String,
    val routeId: String,
    /** Jours de circulation, au format yyyyMMdd. */
    val dates: List<String>,
    val stops: List<TripStop>,
)

/** Passage à un arrêt. Les heures sont en secondes depuis minuit du jour de circulation (peuvent dépasser 24 h). */
@Serializable
data class TripStop(val uic: String, val arrival: Int, val departure: Int)

enum class DepartureStatus { ON_TIME, DELAYED, CANCELLED }

data class Departure(
    val tripId: String,
    val scheduledDeparture: LocalDateTime,
    val expectedDeparture: LocalDateTime,
    val scheduledArrival: LocalDateTime,
    val expectedArrival: LocalDateTime,
    val direction: String,
    val trainNumber: String,
    val status: DepartureStatus,
    /** Vrai si le temps réel SNCF a des informations sur ce train. */
    val realtime: Boolean,
    val messages: List<String> = emptyList(),
    /** Voie de départ, si connue. */
    val platform: String? = null,
) {
    val delayMinutes: Long
        get() = if (status == DepartureStatus.CANCELLED) 0
        else Duration.between(scheduledDeparture, expectedDeparture).toMinutes().coerceAtLeast(0)
}

class SncfException(message: String, cause: Throwable? = null) : Exception(message, cause)
