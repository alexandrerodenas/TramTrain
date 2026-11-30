package fr.tramtrain.sncf

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime

/**
 * API Train Nomade (https://trainnomade.fr/api/) : retards, suppressions et voies des trains SNCF,
 * gare par gare, sans clé. Données SNCF (SIRI Lite, ODbL) compilées par Train Nomade.
 * Un appel pour nos deux arrêts pèse ~1,5 Ko, contre ~340 Ko pour les flux GTFS-RT SNCF complets.
 */
object TrainNomade {
    const val ATTRIBUTION = "Données SNCF compilées par Train Nomade"

    fun url(uics: Collection<String>) = "https://api.trainnomade.fr/gare/${uics.distinct().joinToString(",")}.json"

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    @Serializable
    data class Board(
        val jour: String,
        @SerialName("perime_apres") val perimeApres: String? = null,
        val passages: List<Passage> = emptyList(),
    ) {
        val date: LocalDate get() = LocalDate.parse(jour)

        /** Vrai si les données ne doivent plus être affichées comme temps réel. */
        fun expired(now: LocalDateTime): Boolean = perimeApres?.let {
            runCatching { OffsetDateTime.parse(it).atZoneSameInstant(DepartureFinder.ZONE).toLocalDateTime().isBefore(now) }
                .getOrDefault(false)
        } ?: false
    }

    /** Passage d'un train à une gare. Heures en secondes depuis minuit (heure de Paris), retards en secondes. */
    @Serializable
    data class Passage(
        val n: String,
        val s: String,
        val a: Int? = null,
        val d: Int? = null,
        val ra: Int? = null,
        val rd: Int? = null,
        val v: String? = null,
        val x: Int? = null,
        val pr: String? = null,
    )

    fun parse(body: String): Board = json.decodeFromString(Board.serializer(), body)

    /**
     * Transforme le tableau des passages en mises à jour par train du GTFS, pour réutiliser
     * le calcul des départs. Un passage est rattaché à un train par son numéro et son heure prévue.
     */
    fun toTripUpdates(board: Board, timetable: Timetable): Map<String, TripUpdate> {
        val day = board.date
        val key = day.format(GtfsImporter.DATE)
        val previousKey = day.minusDays(1).format(GtfsImporter.DATE)
        val byNumber = timetable.trips.groupBy { it.number }
        val stopsByTrip = LinkedHashMap<Pair<Trip, String>, MutableList<StopUpdate>>()
        for (p in board.passages) {
            val candidates = byNumber[p.n] ?: continue
            match@ for (trip in candidates) {
                val stop = trip.stops.firstOrNull { it.uic == p.s } ?: continue
                // Jour de circulation : le jour même, ou la veille pour un train après minuit.
                for ((serviceDate, offset) in listOf(key to 0, previousKey to 86_400)) {
                    if (trip.dates.binarySearch(serviceDate) < 0) continue
                    val matches = (p.d != null && p.d + offset == stop.departure) ||
                        (p.a != null && p.a + offset == stop.arrival)
                    if (!matches) continue
                    stopsByTrip.getOrPut(trip to serviceDate) { ArrayList() } += StopUpdate(
                        stopId = "StopPoint:OCETramTrain-${p.s}",
                        arrivalDelay = p.ra ?: p.rd ?: 0,
                        arrivalTime = null,
                        departureDelay = p.rd ?: p.ra ?: 0,
                        departureTime = null,
                        skipped = p.x == 1,
                        platform = p.v,
                    )
                    break@match
                }
            }
        }
        return stopsByTrip.entries.associate { (k, stops) ->
            val (trip, date) = k
            "${trip.tripId}|$date" to TripUpdate(trip.tripId, date, cancelled = false, stops = stops)
        }
    }
}
