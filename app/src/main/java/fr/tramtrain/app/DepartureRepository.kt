package fr.tramtrain.app

import fr.tramtrain.navitia.Departure
import fr.tramtrain.navitia.NavitiaClient
import fr.tramtrain.navitia.NavitiaException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** Prochains départs des deux trajets suivis. Utilisé par l'écran et par les alertes. */
class DepartureRepository(private val settings: Settings) {

    data class Result(val toCity: Outcome, val toHome: Outcome)

    sealed interface Outcome {
        data class Ok(val departures: List<Departure>) : Outcome
        data class Failed(val message: String) : Outcome
    }

    suspend fun load(): Result {
        val key = settings.apiKey
        if (key.isBlank()) return Result(Outcome.Failed("Clé API manquante"), Outcome.Failed("Clé API manquante"))
        val client = NavitiaClient(key)
        return try {
            val home = resolve(client, settings.homeStation)
            val city = resolve(client, settings.cityStation)
            coroutineScope {
                val toCity = async { attempt { client.nextDepartures(home, city) } }
                val toHome = async { attempt { client.nextDepartures(city, home) } }
                Result(toCity.await(), toHome.await())
            }
        } catch (e: NavitiaException) {
            val failed = Outcome.Failed(e.message ?: "Erreur")
            Result(failed, failed)
        }
    }

    private suspend fun attempt(block: suspend () -> List<Departure>): Outcome = try {
        Outcome.Ok(block())
    } catch (e: NavitiaException) {
        Outcome.Failed(e.message ?: "Erreur")
    }

    private suspend fun resolve(client: NavitiaClient, name: String): String {
        settings.cachedStationId(name)?.let { return it }
        val station = client.findStation(name) ?: throw NavitiaException("Arrêt introuvable : $name")
        settings.cacheStationId(name, station.id)
        return station.id
    }
}
