package fr.tramtrain.sncf

import kotlinx.serialization.json.Json
import java.io.File

/** Sauvegarde locale des horaires extraits (quelques centaines de Ko). */
object TimetableStore {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(t: Timetable): String = json.encodeToString(Timetable.serializer(), t)
    fun decode(s: String): Timetable = json.decodeFromString(Timetable.serializer(), s)

    fun save(file: File, t: Timetable) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(encode(t))
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    fun load(file: File): Timetable? =
        if (!file.exists()) null else try { decode(file.readText()) } catch (e: Exception) { null }
}
