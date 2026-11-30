package fr.tramtrain.sncf

/** Sous-ensemble de GTFS-RT utile à l'appli (https://gtfs.org/realtime/reference/). */
data class RealtimeFeed(
    val timestamp: Long,
    /** Mises à jour indexées par trip_id + jour de circulation (yyyyMMdd). */
    val tripUpdates: Map<String, TripUpdate>,
    val alerts: List<Alert>,
) {
    fun update(tripId: String, serviceDate: String): TripUpdate? =
        tripUpdates["$tripId|$serviceDate"] ?: tripUpdates["$tripId|"]

    companion object {
        val EMPTY = RealtimeFeed(0, emptyMap(), emptyList())
    }

    /** Remplace les mises à jour de trains en gardant les messages. */
    fun withTripUpdates(updates: Map<String, TripUpdate>) = copy(tripUpdates = updates)
}

data class TripUpdate(
    val tripId: String,
    val startDate: String,
    val cancelled: Boolean,
    val stops: List<StopUpdate>,
)

data class StopUpdate(
    val stopId: String,
    val arrivalDelay: Int?,
    val arrivalTime: Long?,
    val departureDelay: Int?,
    val departureTime: Long?,
    val skipped: Boolean,
    /** Voie, quand elle est publiée (source Train Nomade). */
    val platform: String? = null,
) {
    val uic: String? get() = TramTrainLine.uicOf(stopId)
}

data class Alert(
    val tripIds: List<String>,
    val routeIds: List<String>,
    val stopIds: List<String>,
    val activeFrom: Long?,
    val activeTo: Long?,
    val text: String,
)

object GtfsRealtime {
    private const val CANCELED = 3L
    private const val SKIPPED = 1L

    fun parse(bytes: ByteArray, vararg more: ByteArray): RealtimeFeed {
        val updates = HashMap<String, TripUpdate>()
        val alerts = ArrayList<Alert>()
        var timestamp = 0L
        for (feed in listOf(bytes) + more) {
            val r = ProtoReader(feed)
            while (r.hasMore()) {
                val (field, type) = r.tag()
                when (field) {
                    1 -> timestamp = maxOf(timestamp, header(r.message()))
                    2 -> entity(r.message(), updates, alerts)
                    else -> r.skip(type)
                }
            }
        }
        return RealtimeFeed(timestamp, updates, alerts)
    }

    private fun header(r: ProtoReader): Long {
        var ts = 0L
        while (r.hasMore()) {
            val (f, t) = r.tag()
            if (f == 3 && t == 0) ts = r.varint() else r.skip(t)
        }
        return ts
    }

    private fun entity(r: ProtoReader, updates: MutableMap<String, TripUpdate>, alerts: MutableList<Alert>) {
        while (r.hasMore()) {
            val (f, t) = r.tag()
            when {
                f == 3 && t == 2 -> tripUpdate(r.message())?.let { updates["${it.tripId}|${it.startDate}"] = it }
                f == 5 && t == 2 -> alert(r.message())?.let(alerts::add)
                else -> r.skip(t)
            }
        }
    }

    private class Descriptor(var tripId: String = "", var startDate: String = "", var relationship: Long = 0)

    private fun descriptor(r: ProtoReader): Descriptor {
        val d = Descriptor()
        while (r.hasMore()) {
            val (f, t) = r.tag()
            when {
                f == 1 && t == 2 -> d.tripId = r.string()
                f == 3 && t == 2 -> d.startDate = r.string()
                f == 4 && t == 0 -> d.relationship = r.varint()
                else -> r.skip(t)
            }
        }
        return d
    }

    private fun tripUpdate(r: ProtoReader): TripUpdate? {
        var d: Descriptor? = null
        val stops = ArrayList<StopUpdate>()
        while (r.hasMore()) {
            val (f, t) = r.tag()
            when {
                f == 1 && t == 2 -> d = descriptor(r.message())
                f == 2 && t == 2 -> stops += stopUpdate(r.message())
                else -> r.skip(t)
            }
        }
        val desc = d ?: return null
        if (desc.tripId.isEmpty()) return null
        return TripUpdate(desc.tripId, desc.startDate, desc.relationship == CANCELED, stops)
    }

    private fun stopUpdate(r: ProtoReader): StopUpdate {
        var stopId = ""
        var arrival: Pair<Int?, Long?> = null to null
        var departure: Pair<Int?, Long?> = null to null
        var skipped = false
        while (r.hasMore()) {
            val (f, t) = r.tag()
            when {
                f == 2 && t == 2 -> arrival = event(r.message())
                f == 3 && t == 2 -> departure = event(r.message())
                f == 4 && t == 2 -> stopId = r.string()
                f == 5 && t == 0 -> skipped = r.varint() == SKIPPED
                else -> r.skip(t)
            }
        }
        return StopUpdate(stopId, arrival.first, arrival.second, departure.first, departure.second, skipped)
    }

    private fun event(r: ProtoReader): Pair<Int?, Long?> {
        var delay: Int? = null
        var time: Long? = null
        while (r.hasMore()) {
            val (f, t) = r.tag()
            when {
                f == 1 && t == 0 -> delay = r.varint().toInt() // int32 : les négatifs tiennent sur 64 bits
                f == 2 && t == 0 -> time = r.varint()
                else -> r.skip(t)
            }
        }
        return delay to time
    }

    private fun alert(r: ProtoReader): Alert? {
        val trips = ArrayList<String>(); val routes = ArrayList<String>(); val stops = ArrayList<String>()
        var from: Long? = null; var to: Long? = null
        var header = ""; var description = ""
        while (r.hasMore()) {
            val (f, t) = r.tag()
            when {
                f == 1 && t == 2 -> {
                    val p = r.message()
                    while (p.hasMore()) {
                        val (pf, pt) = p.tag()
                        when {
                            pf == 1 && pt == 0 -> from = p.varint()
                            pf == 2 && pt == 0 -> to = p.varint()
                            else -> p.skip(pt)
                        }
                    }
                }
                f == 5 && t == 2 -> {
                    val e = r.message()
                    while (e.hasMore()) {
                        val (ef, et) = e.tag()
                        when {
                            ef == 2 && et == 2 -> routes += e.string()
                            ef == 4 && et == 2 -> descriptor(e.message()).tripId.takeIf { it.isNotEmpty() }?.let(trips::add)
                            ef == 5 && et == 2 -> stops += e.string()
                            else -> e.skip(et)
                        }
                    }
                }
                f == 10 && t == 2 -> header = translated(r.message())
                f == 11 && t == 2 -> description = translated(r.message())
                else -> r.skip(t)
            }
        }
        val text = listOf(header, description).map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(" : ")
        if (text.isEmpty()) return null
        return Alert(trips, routes, stops, from, to, text)
    }

    /** Prend la traduction française, sinon la première. */
    private fun translated(r: ProtoReader): String {
        var first: String? = null
        var french: String? = null
        while (r.hasMore()) {
            val (f, t) = r.tag()
            if (f == 1 && t == 2) {
                val tr = r.message()
                var text = ""; var lang = ""
                while (tr.hasMore()) {
                    val (tf, tt) = tr.tag()
                    when {
                        tf == 1 && tt == 2 -> text = tr.string()
                        tf == 2 && tt == 2 -> lang = tr.string()
                        else -> tr.skip(tt)
                    }
                }
                if (first == null) first = text
                if (lang.startsWith("fr")) french = text
            } else r.skip(t)
        }
        return french ?: first.orEmpty()
    }
}
