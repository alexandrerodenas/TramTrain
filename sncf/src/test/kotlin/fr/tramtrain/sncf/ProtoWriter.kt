package fr.tramtrain.sncf

import java.io.ByteArrayOutputStream

/** Encodeur protobuf de test, pour fabriquer des flux GTFS-RT. */
internal class ProtoWriter {
    private val out = ByteArrayOutputStream()
    private fun varint(v: Long) {
        var x = v
        while (true) {
            if (x and 0x7FL.inv() == 0L) { out.write(x.toInt()); return }
            out.write(((x and 0x7F) or 0x80).toInt()); x = x ushr 7
        }
    }
    fun int(field: Int, v: Long) = apply { varint((field shl 3).toLong()); varint(v) }
    fun str(field: Int, s: String) = bytes(field, s.toByteArray())
    fun msg(field: Int, m: ProtoWriter) = bytes(field, m.toBytes())
    fun bytes(field: Int, b: ByteArray) = apply { varint(((field shl 3) or 2).toLong()); varint(b.size.toLong()); out.write(b) }
    fun toBytes(): ByteArray = out.toByteArray()
}

internal fun proto(block: ProtoWriter.() -> Unit) = ProtoWriter().apply(block)

internal fun tripUpdateFeed(vararg entities: ProtoWriter) = proto {
    msg(1, proto { str(1, "2.0"); int(3, 1_795_936_193) })
    entities.forEachIndexed { i, e -> msg(2, proto { str(1, "e$i"); msg(3, e) }) }
}.toBytes()

internal fun tripUpdate(tripId: String, startDate: String, cancelled: Boolean = false, vararg stops: ProtoWriter) = proto {
    msg(1, proto { str(1, tripId); str(3, startDate); if (cancelled) int(4, 3) })
    stops.forEach { msg(2, it) }
}

internal fun stopUpdate(stopId: String, depDelay: Int? = null, depTime: Long? = null, skipped: Boolean = false) = proto {
    if (depDelay != null || depTime != null) msg(3, proto {
        depDelay?.let { int(1, it.toLong()) }; depTime?.let { int(2, it) }
    })
    str(4, stopId)
    if (skipped) int(5, 1)
}
