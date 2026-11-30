package fr.tramtrain.sncf

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Calcule les prochains départs directs entre deux arrêts, horaires théoriques + temps réel. */
object DepartureFinder {
    val ZONE: ZoneId = ZoneId.of("Europe/Paris")

    fun next(
        timetable: Timetable,
        realtime: RealtimeFeed,
        fromUic: String,
        toUic: String,
        now: LocalDateTime,
        limit: Int = 8,
        horizon: Duration = Duration.ofHours(20),
    ): List<Departure> {
        val today = now.toLocalDate()
        val nowEpoch = now.atZone(ZONE).toEpochSecond()
        val result = ArrayList<Departure>()
        for (trip in timetable.trips) {
            val i = trip.stops.indexOfFirst { it.uic == fromUic }
            val j = trip.stops.indexOfLast { it.uic == toUic }
            if (i < 0 || j <= i) continue
            for (date in listOf(today.minusDays(1), today, today.plusDays(1))) {
                val key = date.format(GtfsImporter.DATE)
                if (trip.dates.binarySearch(key) < 0) continue
                val d = build(trip, date, key, i, j, realtime, nowEpoch) ?: continue
                val reference = if (d.status == DepartureStatus.CANCELLED) d.scheduledDeparture else d.expectedDeparture
                if (reference.isBefore(now) || d.scheduledDeparture.isAfter(now.plus(horizon))) continue
                result += d
            }
        }
        return result.sortedBy { it.scheduledDeparture }.take(limit)
    }

    private fun build(
        trip: Trip, date: LocalDate, key: String, i: Int, j: Int, rt: RealtimeFeed, nowEpoch: Long,
    ): Departure? {
        val midnight = date.atStartOfDay()
        fun at(seconds: Int): LocalDateTime = midnight.plusSeconds(seconds.toLong())
        val from = trip.stops[i]
        val to = trip.stops[j]
        val update = rt.update(trip.tripId, key)

        val depDelay = update?.let { delayAt(trip, date, it, i, departure = true) } ?: 0
        val arrDelay = update?.let { delayAt(trip, date, it, j, departure = false) } ?: depDelay
        val stopUpdates = update?.stops.orEmpty().associateBy { it.uic }
        val cancelled = update != null && (update.cancelled ||
            stopUpdates[from.uic]?.skipped == true || stopUpdates[to.uic]?.skipped == true)

        val scheduledDep = at(from.departure)
        val expectedDep = scheduledDep.plusSeconds(depDelay.toLong())
        val messages = rt.alerts.filter { a ->
            (a.activeFrom == null || a.activeFrom <= nowEpoch) && (a.activeTo == null || a.activeTo == 0L || a.activeTo >= nowEpoch) &&
                (a.tripIds.any { trip.tripId.startsWith(it) } ||
                    (trip.routeId.isNotEmpty() && trip.routeId in a.routeIds) ||
                    a.stopIds.any { TramTrainLine.uicOf(it) == from.uic })
        }.map { it.text }.distinct()

        return Departure(
            tripId = "${trip.tripId}|$key",
            scheduledDeparture = scheduledDep,
            expectedDeparture = expectedDep,
            scheduledArrival = at(to.arrival),
            expectedArrival = at(to.arrival).plusSeconds(arrDelay.toLong()),
            direction = TramTrainLine.station(trip.stops.last().uic)?.name.orEmpty(),
            trainNumber = trip.number,
            status = when {
                cancelled -> DepartureStatus.CANCELLED
                depDelay >= 60 -> DepartureStatus.DELAYED
                else -> DepartureStatus.ON_TIME
            },
            realtime = update != null,
            messages = messages,
            platform = stopUpdates[from.uic]?.platform,
        )
    }

    /**
     * Retard (secondes) à l'arrêt d'indice [index]. Sans information pour cet arrêt,
     * on reprend le dernier retard connu en amont (règle de propagation GTFS-RT).
     */
    private fun delayAt(trip: Trip, date: LocalDate, update: TripUpdate, index: Int, departure: Boolean): Int? {
        val byUic = update.stops.associateBy { it.uic }
        val midnightEpoch = date.atStartOfDay(ZONE).toEpochSecond()
        var last: Int? = null
        for (k in 0..index) {
            val stop = trip.stops[k]
            val u = byUic[stop.uic] ?: continue
            val useDeparture = departure || k < index
            val (delay, time, scheduled) = if (useDeparture && (u.departureDelay != null || u.departureTime != null))
                Triple(u.departureDelay, u.departureTime, stop.departure)
            else Triple(u.arrivalDelay, u.arrivalTime, stop.arrival)
            last = when {
                time != null && time > 0 -> (time - (midnightEpoch + scheduled)).toInt()
                delay != null -> delay
                else -> last
            }
        }
        return last
    }

    fun toLocal(epochSeconds: Long): LocalDateTime =
        LocalDateTime.ofInstant(Instant.ofEpochSecond(epochSeconds), ZONE)
}
