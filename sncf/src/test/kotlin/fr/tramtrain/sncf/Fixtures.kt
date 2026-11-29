package fr.tramtrain.sncf

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal const val TRIP_A = "OCELO859640F5270_F:TT:FR:Line::c1be::87481002:87590372:11:1015:20261206"
internal const val TRIP_B = "OCELO859641F5270_F:TT:FR:Line::c1be::87590372:87481002:11:1015:20261206"
internal const val TRIP_NIGHT = "OCELO859699F5270_F:TT:FR:Line::c1be::87481002:87590372:11:1015:20261206"
internal const val ROUTE = "FR:Line::c1be0e08:"

internal fun sp(uic: String) = "StopPoint:OCETramTrain-$uic"

/** Petit GTFS : 2 trains Nantes -> Châteaubriant, 1 retour, 1 train de nuit, et un TER hors ligne. */
internal fun sampleGtfs(): File {
    val files = mapOf(
        "stop_times.txt" to """
            trip_id,arrival_time,departure_time,stop_id,stop_sequence,stop_headsign,pickup_type,drop_off_type,shape_dist_traveled
            $TRIP_A,09:10:00,09:10:00,${sp("87481002")},0,,0,1,
            $TRIP_A,09:15:00,09:16:00,${sp("87590331")},1,,0,0,
            $TRIP_A,09:25:00,09:25:00,${sp("87481564")},4,,0,0,
            $TRIP_A,10:25:00,10:25:00,${sp("87590372")},10,,1,0,
            $TRIP_B,07:00:00,07:00:00,${sp("87590372")},0,,0,1,
            $TRIP_B,07:58:00,07:59:00,${sp("87481564")},6,,0,0,
            $TRIP_B,08:15:00,08:15:00,${sp("87481002")},10,,1,0,
            $TRIP_NIGHT,24:30:00,24:30:00,${sp("87481002")},0,,0,1,
            $TRIP_NIGHT,24:45:00,24:45:00,${sp("87481564")},4,,1,0,
            OTHER,09:00:00,09:00:00,StopPoint:OCETrain TER-87481002,0,,0,1,
            OTHER,10:00:00,10:00:00,StopPoint:OCETrain TER-87471003,1,,1,0,
        """,
        "trips.txt" to """
            route_id,service_id,trip_id,trip_headsign,direction_id,block_id,shape_id
            $ROUTE,S1,$TRIP_A,859640,0,1,
            $ROUTE,S2,$TRIP_B,859641,1,2,
            $ROUTE,S1,$TRIP_NIGHT,859699,0,3,
            R2,S1,OTHER,123,0,4,
        """,
        "calendar_dates.txt" to """
            service_id,date,exception_type
            S1,20261129,1
            S1,20261130,1
            S2,20261130,1
            S1,20261201,1
            S1,20261201,2
        """,
        "feed_info.txt" to """
            feed_id,feed_publisher_name,feed_publisher_url,feed_lang,feed_start_date,feed_end_date,feed_version
            0,SNCF,http://www.sncf.com,fr,20261128,20270430,2026-11-28
        """,
    )
    val f = File.createTempFile("gtfs", ".zip")
    ZipOutputStream(f.outputStream()).use { z ->
        files.forEach { (name, content) ->
            z.putNextEntry(ZipEntry(name))
            z.write(("﻿" + content.trimIndent() + "\n").toByteArray())
            z.closeEntry()
        }
    }
    return f
}
