package fr.tramtrain.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fr.tramtrain.sncf.Departure
import fr.tramtrain.sncf.DepartureFinder
import fr.tramtrain.sncf.SncfClient
import fr.tramtrain.sncf.SncfException
import fr.tramtrain.sncf.Station
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalDateTime

sealed interface ListState {
    data object Loading : ListState
    data object Downloading : ListState
    data class Loaded(val departures: List<Departure>) : ListState
    data class Error(val message: String) : ListState
}

data class UiState(
    val home: Station,
    val city: Station,
    val alertsEnabled: Boolean,
    val favorites: Set<Favorite>,
    val toCity: ListState = ListState.Loading,
    val toHome: ListState = ListState.Loading,
    val updatedAt: LocalDateTime? = null,
    /** Renseigné quand seuls les horaires théoriques sont affichés. */
    val realtimeWarning: String? = null,
    val source: SncfClient.Source? = null,
    val refreshing: Boolean = false,
)

class DeparturesViewModel(private val app: Application) : AndroidViewModel(app) {
    private val settings = Settings(app)
    private val repository = DepartureRepository(app)
    private val _state = MutableStateFlow(UiState(settings.home, settings.city, settings.alertsEnabled, settings.favorites))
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

    fun saveStations(home: Station, city: Station) {
        if (home == city) return
        settings.home = home
        settings.city = city
        _state.update { it.copy(home = home, city = city, toCity = ListState.Loading, toHome = ListState.Loading) }
        refreshNow()
    }

    /** Ajoute ou retire un train des favoris (même heure, même sens, en semaine). */
    fun toggleFavorite(d: Departure, toCity: Boolean) {
        val current = settings.favorites
        val existing = current.filter { it.matches(d, toCity) || (it.toCity == toCity && it.time == d.scheduledDeparture.toLocalTime().withSecond(0)) }
        val updated = if (existing.isNotEmpty()) current - existing.toSet()
        else current + Favorite(toCity, d.scheduledDeparture.toLocalTime().withSecond(0))
        settings.favorites = updated
        _state.update { it.copy(favorites = updated) }
    }

    fun removeFavorite(f: Favorite) {
        val updated = settings.favorites - f
        settings.favorites = updated
        _state.update { it.copy(favorites = updated) }
    }

    fun setAlerts(enabled: Boolean) {
        settings.alertsEnabled = enabled
        Alerts.schedule(app, enabled)
        _state.update { it.copy(alertsEnabled = enabled) }
    }

    /** Relance un chargement, en annulant celui en cours (par ex. après un changement d'arrêt). */
    fun refreshNow() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _state.update { it.copy(refreshing = true) }
            try {
                val r = repository.load(onDownload = {
                    _state.update { s ->
                        if (s.toCity is ListState.Loaded) s
                        else s.copy(toCity = ListState.Downloading, toHome = ListState.Downloading)
                    }
                })
                _state.update {
                    it.copy(
                        toCity = ListState.Loaded(r.toCity),
                        toHome = ListState.Loaded(r.toHome),
                        updatedAt = LocalDateTime.now(DepartureFinder.ZONE),
                        realtimeWarning = r.realtimeError?.let { e -> "Temps réel indisponible ($e) : horaires théoriques" },
                        source = r.source,
                    )
                }
            } catch (e: SncfException) {
                val error = ListState.Error(e.message ?: "Erreur")
                _state.update { it.copy(toCity = error, toHome = error) }
            } finally {
                _state.update { it.copy(refreshing = false) }
            }
        }
    }
}
