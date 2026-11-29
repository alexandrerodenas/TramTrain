package fr.tramtrain.navitia

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/**
 * Client minimal de l'API SNCF (Navitia). La clé se demande gratuitement sur
 * https://www.digital.sncf.com/startup/api et s'envoie en authentification Basic (clé comme identifiant).
 */
class NavitiaClient(
    private val apiKey: String,
    baseUrl: String = DEFAULT_BASE_URL,
    private val http: OkHttpClient = defaultHttpClient(),
) {
    private val base: HttpUrl = baseUrl.toHttpUrl()
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    /** Cherche une gare par son nom. */
    suspend fun findStation(query: String): Station? {
        val url = base.newBuilder()
            .addPathSegments("places")
            .addQueryParameter("q", query)
            .addQueryParameter("type[]", "stop_area")
            .addQueryParameter("count", "5")
            .build()
        val response = json.decodeFromString(PlacesResponse.serializer(), get(url))
        return response.places
            .firstOrNull { it.embeddedType == null || it.embeddedType == "stop_area" }
            ?.let { Station(it.id, it.name) }
    }

    /**
     * Prochains départs directs de [from] vers [to] à partir de [after],
     * avec retards et trains supprimés.
     */
    suspend fun nextDepartures(
        from: String,
        to: String,
        after: LocalDateTime = LocalDateTime.now(),
        count: Int = 6,
    ): List<Departure> = coroutineScope {
        val realtime = async { journeys(from, to, after, count, "realtime") }
        val base = async { journeys(from, to, after, count, "base_schedule") }
        DepartureMapper.merge(base.await(), realtime.await())
    }

    private suspend fun journeys(
        from: String, to: String, after: LocalDateTime, count: Int, freshness: String,
    ): List<Departure> {
        val url = base.newBuilder()
            .addPathSegments("journeys")
            .addQueryParameter("from", from)
            .addQueryParameter("to", to)
            .addQueryParameter("datetime", DepartureMapper.format(after))
            .addQueryParameter("datetime_represents", "departure")
            .addQueryParameter("data_freshness", freshness)
            .addQueryParameter("max_nb_transfers", "0")
            .addQueryParameter("direct_path", "none")
            .addQueryParameter("min_nb_journeys", count.toString())
            .addQueryParameter("count", count.toString())
            .build()
        val response = json.decodeFromString(JourneysResponse.serializer(), get(url))
        if (response.journeys.isEmpty() && response.error != null &&
            response.error.id != "no_solution") {
            throw NavitiaException(response.error.message ?: response.error.id ?: "Erreur Navitia")
        }
        return DepartureMapper.map(response)
    }

    private suspend fun get(url: HttpUrl): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", Credentials.basic(apiKey, ""))
            .build()
        try {
            http.newCall(request).execute().use { r ->
                val body = r.body?.string().orEmpty()
                when {
                    r.code == 401 || r.code == 403 -> throw NavitiaException("Clé API refusée")
                    r.code == 429 -> throw NavitiaException("Quota de l'API dépassé, réessaie plus tard")
                    // Navitia répond 404 avec un corps JSON quand aucun trajet n'existe.
                    r.code == 404 && body.contains("no_solution") -> body
                    !r.isSuccessful -> throw NavitiaException("Erreur API (${r.code})")
                    else -> body
                }
            }
        } catch (e: IOException) {
            throw NavitiaException("Pas de connexion réseau", e)
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://api.sncf.com/v1/coverage/sncf/"

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
