package fr.tramtrain.sncf

/**
 * Lecteur protobuf minimal (format binaire « wire »), suffisant pour GTFS-RT.
 * Évite d'embarquer protobuf-java pour quelques champs.
 */
internal class ProtoReader(private val buf: ByteArray, private var pos: Int = 0, private val end: Int = buf.size) {

    fun hasMore() = pos < end

    /** Lit l'en-tête du champ suivant : (numéro, type). */
    fun tag(): Pair<Int, Int> {
        val t = varint()
        return (t ushr 3).toInt() to (t and 7).toInt()
    }

    fun varint(): Long {
        var result = 0L
        var shift = 0
        while (true) {
            if (pos >= end) throw SncfException("Flux temps réel tronqué")
            val b = buf[pos++].toInt()
            result = result or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) return result
            shift += 7
            if (shift > 63) throw SncfException("Flux temps réel invalide")
        }
    }

    fun string(): String {
        val len = varint().toInt()
        check(len)
        return String(buf, pos, len, Charsets.UTF_8).also { pos += len }
    }

    fun message(): ProtoReader {
        val len = varint().toInt()
        check(len)
        return ProtoReader(buf, pos, pos + len).also { pos += len }
    }

    fun skip(wireType: Int) {
        when (wireType) {
            0 -> varint()
            1 -> pos += 8
            2 -> { val len = varint().toInt(); check(len); pos += len }
            5 -> pos += 4
            else -> throw SncfException("Type protobuf inconnu : $wireType")
        }
    }

    private fun check(len: Int) {
        if (len < 0 || pos + len > end) throw SncfException("Flux temps réel tronqué")
    }
}
