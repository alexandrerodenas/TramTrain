package fr.tramtrain.sncf

import kotlinx.coroutines.runBlocking
import java.io.File
import java.time.LocalDateTime

/** Vérification de bout en bout sur les vrais flux (lancée en CI) : ./gradlew :sncf:smoke */
fun main() = runBlocking {
    val client = SncfClient()
    val zip = File.createTempFile("gtfs", ".zip")
    val t0 = System.currentTimeMillis()
    client.downloadTimetable(zip)
    val timetable = GtfsImporter.import(zip)
    println("GTFS ${timetable.feedVersion} : ${timetable.trips.size} trains de la ligne, " +
        "import en ${System.currentTimeMillis() - t0} ms, taille JSON ${TimetableStore.encode(timetable).length} car.")
    val now = LocalDateTime.now(DepartureFinder.ZONE)
    val alerts = client.alerts()
    val sncf = client.sncfTripUpdates()
    val board = client.nomadeBoard(listOf(TramTrainLine.LA_CHAPELLE_CENTRE.uic, TramTrainLine.NANTES.uic))
    val nomade = TrainNomade.toTripUpdates(board, timetable)
    println("Alertes SNCF : ${alerts.size} ; GTFS-RT SNCF : ${sncf.values.count { u -> u.stops.any { it.uic != null } }} trains de la ligne")
    println("Train Nomade : ${board.passages.size} passages, ${board.passages.count { it.pr == "tramTrain" }} tram-train, " +
        "${nomade.size} rattachés à un train du GTFS, périmé=${board.expired(now)}")
    // Les deux sources doivent donner les mêmes retards pour les trains présents dans les deux.
    for ((k, u) in nomade) {
        val other = sncf[k] ?: continue
        val a = u.stops.associate { it.uic to it.departureDelay }
        val b = other.stops.associate { it.uic to (it.departureDelay ?: it.arrivalDelay) }
        println("  comparaison $k : Train Nomade $a / SNCF ${b.filterKeys { it in a }} / annulé SNCF=${other.cancelled}")
    }
    val (rt, source) = client.realtime(timetable,
        listOf(TramTrainLine.LA_CHAPELLE_CENTRE.uic, TramTrainLine.NANTES.uic), now, alerts)
    println("Source temps réel retenue : $source")
    for ((from, to) in listOf(TramTrainLine.LA_CHAPELLE_CENTRE to TramTrainLine.NANTES,
        TramTrainLine.NANTES to TramTrainLine.LA_CHAPELLE_CENTRE)) {
        println("== ${from.name} -> ${to.name} (à $now)")
        val deps = DepartureFinder.next(timetable, rt, from.uic, to.uic, now)
        deps.forEach {
            println("  ${it.scheduledDeparture} -> ${it.expectedDeparture} arr ${it.expectedArrival} " +
                "n°${it.trainNumber} vers ${it.direction} ${it.status} rt=${it.realtime} voie=${it.platform} ${it.messages}")
        }
        check(deps.isNotEmpty()) { "aucun départ trouvé" }
    }
    // Journée type de semaine : tous les départs du prochain lundi.
    val monday = now.toLocalDate().with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.MONDAY)).atStartOfDay()
    for ((from, to) in listOf(TramTrainLine.LA_CHAPELLE_CENTRE to TramTrainLine.NANTES,
        TramTrainLine.NANTES to TramTrainLine.LA_CHAPELLE_CENTRE)) {
        val day = DepartureFinder.next(timetable, RealtimeFeed.EMPTY, from.uic, to.uic, monday, limit = 100,
            horizon = java.time.Duration.ofHours(24))
        println("== Lundi ${monday.toLocalDate()} ${from.name} -> ${to.name} : " +
            day.joinToString(" ") { it.scheduledDeparture.toLocalTime().toString() })
    }
}
