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
    val rt = client.realtime()
    val mine = rt.tripUpdates.values.count { u -> u.stops.any { it.uic != null } }
    println("Temps réel : ${rt.tripUpdates.size} trains, dont $mine sur la ligne ; ${rt.alerts.size} alertes")
    val now = LocalDateTime.now(DepartureFinder.ZONE)
    for ((from, to) in listOf(TramTrainLine.LA_CHAPELLE_CENTRE to TramTrainLine.NANTES,
        TramTrainLine.NANTES to TramTrainLine.LA_CHAPELLE_CENTRE)) {
        println("== ${from.name} -> ${to.name} (à $now)")
        val deps = DepartureFinder.next(timetable, rt, from.uic, to.uic, now)
        deps.forEach {
            println("  ${it.scheduledDeparture} -> ${it.expectedDeparture} arr ${it.expectedArrival} " +
                "n°${it.trainNumber} vers ${it.direction} ${it.status} rt=${it.realtime} ${it.messages}")
        }
        check(deps.isNotEmpty()) { "aucun départ trouvé" }
    }
}
