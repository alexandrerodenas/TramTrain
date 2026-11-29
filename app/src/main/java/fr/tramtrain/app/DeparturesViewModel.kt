package fr.tramtrain.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fr.tramtrain.navitia.Departure
import fr.tramtrain.navitia.NavitiaClient
import fr.tramtrain.navitia.NavitiaException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalDateTime

sealed interface DirectionState {
    data object Loading : DirectionState
    data class Loaded(val departures: List<Departure>) : DirectionState
    data class Error(val message: String) : DirectionState
}

data class UiState(
    val hasKey: Boolean,
    val stationA: String,
    val stationB: String,
    val outbound: DirectionState = DirectionState.Loading, // A -> B
    val inbound: DirectionState = DirectionState.Loading,  // B -> A
    val updatedAt: LocalDateTime? = null,
    val refreshing: Boolean = false,
)

class DeparturesViewModel(app: Application) : AndroidViewModel(app) {
    private val settings = Settings(app)
    private val _state = MutableStateFlow(
        UiState(settings.apiKey.isNotBlank(), settings.stationA, settings.stationB)
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var autoRefresh: Job? = null
    private var refreshJob: Job? = null

    /** Rafraîchit toutes les minutes tant que l'écran est visible. */
    fun startAutoRefresh() {
        if (autoRefresh?.isActive == true) return
        autoRefresh = viewModelScope.launch {
            while (isActive) {
                refreshNow()
                delay(60_000)
            }
        }
    }

    fun stopAutoRefresh() {
        autoRefresh?.cancel()
        autoRefresh = null
    }

    fun saveApiKey(key: String) {
        settings.apiKey = key
        _state.update { it.copy(hasKey = settings.apiKey.isNotBlank()) }
        refreshNow()
    }

    fun selectStations(a: String, b: String) {
        if (a == b) return
        settings.stationA = a
        settings.stationB = b
        _state.update {
            it.copy(stationA = a, stationB = b,
                outbound = DirectionState.Loading, inbound = DirectionState.Loading)
        }
        refreshNow()
    }

    /** Relance un chargement, en annulant celui en cours (par ex. après un changement de gare). */
    fun refreshNow() {
        if (settings.apiKey.isBlank()) return
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _state.update { it.copy(refreshing = true) }
            try {
                refresh()
            } finally {
                _state.update { it.copy(refreshing = false) }
            }
        }
    }

    private suspend fun refresh() {
        val key = settings.apiKey
        val client = NavitiaClient(key)
        val a = _state.value.stationA
        val b = _state.value.stationB
        try {
            val idA = resolve(client, a)
            val idB = resolve(client, b)
            val (outbound, inbound) = coroutineScope {
                val out = async { load { client.nextDepartures(idA, idB) } }
                val back = async { load { client.nextDepartures(idB, idA) } }
                out.await() to back.await()
            }
            _state.update {
                it.copy(outbound = outbound, inbound = inbound,
                    updatedAt = LocalDateTime.now())
            }
        } catch (e: NavitiaException) {
            val error = DirectionState.Error(e.message ?: "Erreur")
            _state.update { it.copy(outbound = error, inbound = error) }
        }
    }

    private suspend fun load(block: suspend () -> List<Departure>): DirectionState = try {
        DirectionState.Loaded(block())
    } catch (e: NavitiaException) {
        DirectionState.Error(e.message ?: "Erreur")
    }

    private suspend fun resolve(client: NavitiaClient, name: String): String {
        settings.cachedStationId(name)?.let { return it }
        val station = client.findStation(name) ?: throw NavitiaException("Gare introuvable : $name")
        settings.cacheStationId(name, station.id)
        return station.id
    }
}
