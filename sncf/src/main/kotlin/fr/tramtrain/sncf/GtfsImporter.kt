package fr.tramtrain.sncf

import java.io.File
import java.util.zip.ZipFile

/**
 * Extrait les trains de la ligne du GTFS SNCF (≈ 5 Mo zippé, 80 Mo de stop_times).
 * Tout est lu en flux pour rester léger en mémoire sur le téléphone.
 */
object GtfsImporter {

    fun import(zip: File, now: Long = System.currentTimeMillis()): Timetable = ZipFile(zip).use { z ->
        fun reader(name: String): CsvReader {
            val entry = z.getEntry(name) ?: throw SncfException("Fichier $name absent du GTFS")
            return CsvReader(z.getInputStream(entry).bufferedReader(Charsets.UTF_8))
        }

        // 1. Passages aux arrêts tram-train de la ligne.
        val stopsByTrip = HashMap<String, MutableList<Pair<Int, TripStop>>>()
        reader("stop_times.txt").let { csv ->
            val trip = csv.column("trip_id"); val stop = csv.column("stop_id"); val seq = csv.column("stop_sequence")
            val arr = csv.column("arrival_time"); val dep = csv.column("departure_time")
            csv.forEach { r ->
                val uic = TramTrainLine.uicOf(r[stop]) ?: return@forEach
                val a = parseGtfsTime(r[arr]) ?: parseGtfsTime(r[dep]) ?: return@forEach
                val d = parseGtfsTime(r[dep]) ?: a
                stopsByTrip.getOrPut(r[trip]) { ArrayList() } += (r[seq].toIntOrNull() ?: 0) to TripStop(uic, a, d)
            }
        }

        // 2. Numéro de train et service.
        data class TripInfo(val service: String, val number: String, val route: String)
        val infos = HashMap<String, TripInfo>()
        reader("trips.txt").let { csv ->
            val trip = csv.column("trip_id"); val service = csv.column("service_id")
            val headsign = csv.column("trip_headsign"); val shortName = csv.column("trip_short_name")
            val route = csv.column("route_id")
            csv.forEach { r ->
                if (r[trip] !in stopsByTrip) return@forEach
                val number = r.getOrNull(shortName)?.takeIf { it.isNotBlank() } ?: r.getOrNull(headsign).orEmpty()
                infos[r[trip]] = TripInfo(r[service], number, r.getOrNull(route).orEmpty())
            }
        }

        // 3. Jours de circulation (la SNCF n'utilise que calendar_dates, calendar.txt est géré au cas où).
        val services = infos.values.mapTo(HashSet()) { it.service }
        val dates = HashMap<String, MutableSet<String>>()
        z.getEntry("calendar.txt")?.let {
            val csv = reader("calendar.txt")
            val service = csv.column("service_id"); val start = csv.column("start_date"); val end = csv.column("end_date")
            val days = listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday").map(csv::column)
            csv.forEach { r ->
                if (r[service] !in services) return@forEach
                var d = java.time.LocalDate.parse(r[start], DATE)
                val last = java.time.LocalDate.parse(r[end], DATE)
                while (!d.isAfter(last)) {
                    if (r[days[d.dayOfWeek.value - 1]] == "1") dates.getOrPut(r[service]) { HashSet() } += d.format(DATE)
                    d = d.plusDays(1)
                }
            }
        }
        z.getEntry("calendar_dates.txt")?.let {
            val csv = reader("calendar_dates.txt")
            val service = csv.column("service_id"); val date = csv.column("date"); val type = csv.column("exception_type")
            csv.forEach { r ->
                if (r[service] !in services) return@forEach
                val set = dates.getOrPut(r[service]) { HashSet() }
                if (r[type] == "2") set -= r[date] else set += r[date]
            }
        }

        val version = z.getEntry("feed_info.txt")?.let {
            val csv = reader("feed_info.txt")
            var v = ""
            val col = csv.column("feed_version")
            csv.forEach { r -> if (col >= 0) v = r[col] }
            v
        }.orEmpty()

        val trips = stopsByTrip.mapNotNull { (id, stops) ->
            val info = infos[id] ?: return@mapNotNull null
            val days = dates[info.service]?.sorted().orEmpty()
            if (days.isEmpty() || stops.size < 2) return@mapNotNull null
            Trip(id, info.number, info.route, days, stops.sortedBy { it.first }.map { it.second })
        }.sortedBy { it.stops.first().departure }
        if (trips.isEmpty()) throw SncfException("Aucun train de la ligne trouvé dans le GTFS")
        Timetable(version, now, trips)
    }

    internal val DATE: java.time.format.DateTimeFormatter =
        java.time.format.DateTimeFormatter.BASIC_ISO_DATE
}
