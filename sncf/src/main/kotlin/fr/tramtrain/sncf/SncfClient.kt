package fr.tramtrain.sncf

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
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

    /** Récupère les retards/suppressions et les messages de perturbation. */
    suspend fun realtime(): RealtimeFeed = coroutineScope {
        val updates = async(Dispatchers.IO) { call(TRIP_UPDATES_URL) { it.bytes() } }
        val alerts = async(Dispatchers.IO) {
            try { call(ALERTS_URL) { it.bytes() } } catch (e: SncfException) { ByteArray(0) }
        }
        GtfsRealtime.parse(updates.await(), alerts.await())
    }

    private fun <T> call(url: String, read: (okhttp3.ResponseBody) -> T): T {
        val request = Request.Builder().url(url).header("User-Agent", "TramTrain-Android").build()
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
