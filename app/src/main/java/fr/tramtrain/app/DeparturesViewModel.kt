package fr.tramtrain.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fr.tramtrain.navitia.Departure
import kotlinx.coroutines.Job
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
    val homeStation: String,
    val cityStation: String,
    val alertsEnabled: Boolean,
    val toCity: DirectionState = DirectionState.Loading,
    val toHome: DirectionState = DirectionState.Loading,
    val updatedAt: LocalDateTime? = null,
    val refreshing: Boolean = false,
)

class DeparturesViewModel(private val app: Application) : AndroidViewModel(app) {
    private val settings = Settings(app)
    private val repository = DepartureRepository(settings)
    private val _state = MutableStateFlow(
        UiState(
            hasKey = settings.apiKey.isNotBlank(),
            homeStation = settings.homeStation,
            cityStation = settings.cityStation,
            alertsEnabled = settings.alertsEnabled,
        )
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

    fun saveStations(home: String, city: String) {
        if (home == city) return
        settings.homeStation = home
        settings.cityStation = city
        _state.update {
            it.copy(homeStation = home, cityStation = city,
                toCity = DirectionState.Loading, toHome = DirectionState.Loading)
        }
        refreshNow()
    }

    fun setAlerts(enabled: Boolean) {
        settings.alertsEnabled = enabled
        Alerts.schedule(app, enabled)
        _state.update { it.copy(alertsEnabled = enabled) }
    }

    /** Relance un chargement, en annulant celui en cours (par ex. après un changement d'arrêt). */
    fun refreshNow() {
        if (settings.apiKey.isBlank()) return
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _state.update { it.copy(refreshing = true) }
            try {
                val result = repository.load()
                _state.update {
                    it.copy(toCity = result.toCity.toState(), toHome = result.toHome.toState(),
                        updatedAt = LocalDateTime.now())
                }
            } finally {
                _state.update { it.copy(refreshing = false) }
            }
        }
    }

    private fun DepartureRepository.Outcome.toState(): DirectionState = when (this) {
        is DepartureRepository.Outcome.Ok -> DirectionState.Loaded(departures)
        is DepartureRepository.Outcome.Failed -> DirectionState.Error(message)
    }
}
