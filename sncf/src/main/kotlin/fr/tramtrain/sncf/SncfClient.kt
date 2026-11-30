package fr.tramtrain.sncf

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/**
 * Accès aux flux publics de la SNCF publiés sur transport.data.gouv.fr (jeu « horaires-sncf »).
 * Aucune clé n'est nécessaire.
 */
class SncfClient(private val http: OkHttpClient = defaultHttpClient()) {

    /** Télécharge le GTFS théorique (≈ 5 Mo) dans [target]. */
    suspend fun downloadTimetable(target: File) = withContext(Dispatchers.IO) {
        val tmp = File(target.parentFile, target.name + ".part")
        call(GTFS_URL) { body -> tmp.outputStream().use { body.byteStream().copyTo(it) } }
        if (!tmp.renameTo(target)) { target.delete(); tmp.renameTo(target) }
    }

    /** Messages de perturbation SNCF (≈ 130 Ko compressés : à ne pas appeler trop souvent). */
    suspend fun alerts(): List<Alert> = withContext(Dispatchers.IO) {
        GtfsRealtime.parse(ByteArray(0), call(ALERTS_URL) { it.bytes() }).alerts
    }

    /** Retards et suppressions de tous les trains SNCF (≈ 210 Ko compressés). */
    suspend fun sncfTripUpdates(): Map<String, TripUpdate> = withContext(Dispatchers.IO) {
        GtfsRealtime.parse(call(TRIP_UPDATES_URL) { it.bytes() }).tripUpdates
    }

    /** Passages aux gares [uics] selon Train Nomade (≈ 1,5 Ko). */
    suspend fun nomadeBoard(uics: Collection<String>): TrainNomade.Board = withContext(Dispatchers.IO) {
        TrainNomade.parse(call(TrainNomade.url(uics)) { it.string() })
    }

    enum class Source { TRAIN_NOMADE, SNCF }

    /**
     * Temps réel pour nos arrêts : Train Nomade d'abord (léger, avec les voies),
     * sinon le flux GTFS-RT complet de la SNCF.
     */
    suspend fun realtime(
        timetable: Timetable,
        uics: Collection<String>,
        now: LocalDateTime,
        alerts: List<Alert>,
    ): Pair<RealtimeFeed, Source> {
        val nomade = try {
            nomadeBoard(uics).takeUnless { it.expired(now) }
        } catch (e: SncfException) {
            null
        } catch (e: kotlinx.serialization.SerializationException) {
            null
        }
        if (nomade != null) {
            return RealtimeFeed(0, TrainNomade.toTripUpdates(nomade, timetable), alerts) to Source.TRAIN_NOMADE
        }
        return RealtimeFeed(0, sncfTripUpdates(), alerts) to Source.SNCF
    }

    private fun <T> call(url: String, read: (okhttp3.ResponseBody) -> T): T {
        val request = Request.Builder().url(url).header("User-Agent", "TramTrain-Android (appli perso tram-train Nantes-Chateaubriant)").build()
        try {
            http.newCall(request).execute().use { r ->
                if (!r.isSuccessful) throw SncfException("Flux SNCF indisponible (${r.code})")
                return read(r.body ?: throw SncfException("Réponse vide"))
            }
        } catch (e: IOException) {
            throw SncfException("Pas de connexion réseau", e)
        }
    }

    companion object {
        const val GTFS_URL = "https://eu.ftp.opendatasoft.com/sncf/plandata/Export_OpenData_SNCF_GTFS_NewTripId.zip"
        const val TRIP_UPDATES_URL = "https://proxy.transport.data.gouv.fr/resource/sncf-gtfs-rt-trip-updates"
        const val ALERTS_URL = "https://proxy.transport.data.gouv.fr/resource/sncf-gtfs-rt-service-alerts"

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}
