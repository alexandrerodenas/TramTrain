package fr.tramtrain.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import fr.tramtrain.app.DeparturesViewModel
import fr.tramtrain.app.ListState
import fr.tramtrain.app.isFavorite
import fr.tramtrain.app.UiState
import fr.tramtrain.sncf.Departure
import fr.tramtrain.sncf.DepartureStatus
import fr.tramtrain.sncf.SncfClient
import fr.tramtrain.sncf.Station
import fr.tramtrain.sncf.TrainNomade
import fr.tramtrain.sncf.TramTrainLine
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val HOUR = DateTimeFormatter.ofPattern("HH:mm")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TramTrainApp(vm: DeparturesViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    var showSettings by rememberSaveable { mutableStateOf(false) }
    // Le matin on part vers Nantes, l'après-midi on rentre.
    var tab by rememberSaveable { mutableIntStateOf(if (LocalTime.now().hour < 14) 0 else 1) }

    // Rafraîchissement automatique uniquement quand l'appli est au premier plan.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> vm.startAutoRefresh()
                Lifecycle.Event.ON_STOP -> vm.stopAutoRefresh()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (showSettings) {
        BackHandler { showSettings = false }
        SettingsScreen(state, vm, onClose = { showSettings = false })
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Tram-train") },
                actions = { TextButton(onClick = { showSettings = true }) { Text("Options") } },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 },
                    text = { TabLabel(state.home, state.city) })
                Tab(selected = tab == 1, onClick = { tab = 1 },
                    text = { TabLabel(state.city, state.home) })
                Tab(selected = tab == 2, onClick = { tab = 2 },
                    text = { Text("Infos X", style = MaterialTheme.typography.labelMedium) })
            }
            if (tab == 2) {
                Box(Modifier.weight(1f)) { XFeed() }
            } else {
                PullToRefreshBox(
                    isRefreshing = state.refreshing,
                    onRefresh = vm::refreshNow,
                    modifier = Modifier.weight(1f),
                ) {
                    val toCity = tab == 0
                    DirectionList(
                        state = if (toCity) state.toCity else state.toHome,
                        isFavorite = { state.favorites.isFavorite(it, toCity) },
                        onToggleFavorite = { vm.toggleFavorite(it, toCity) },
                    )
                }
                state.realtimeWarning?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = StatusColors.delayed,
                        modifier = Modifier.padding(horizontal = 16.dp))
                }
                state.updatedAt?.let {
                    Text(
                        "Mis à jour à ${it.format(HOUR)} · " + when (state.source) {
                            SncfClient.Source.TRAIN_NOMADE -> TrainNomade.ATTRIBUTION
                            else -> "données SNCF (transport.data.gouv.fr)"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TabLabel(from: Station, to: Station) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(from.name, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        Text("→ ${to.name}", style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreen(state: UiState, vm: DeparturesViewModel, onClose: () -> Unit) {
    var showAdvanced by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Options") },
                navigationIcon = { TextButton(onClick = onClose) { Text("←") } },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Alertes", style = MaterialTheme.typography.titleMedium)
                    Text("Notification quand un train des 2 prochaines heures est supprimé ou a 5 min de retard ou plus.",
                        style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = state.alertsEnabled, onCheckedChange = vm::setAlerts)
            }
            Text("Trains favoris (du lundi au vendredi)", style = MaterialTheme.typography.titleMedium)
            Text("Toute alerte sur un favori donne une notification : suppression, retard même d'1 min, info trafic. " +
                "Ajoute ou retire un favori avec l'étoile ☆ sur un train.", style = MaterialTheme.typography.bodySmall)
            if (state.favorites.isEmpty()) Text("Aucun favori", style = MaterialTheme.typography.bodyMedium)
            state.favorites.sortedWith(compareBy({ !it.toCity }, { it.time })).forEach { f ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val (from, to) = if (f.toCity) state.home to state.city else state.city to state.home
                    Text("★ ${f.time.format(HOUR)} · ${from.name} → ${to.name}", Modifier.weight(1f))
                    TextButton(onClick = { vm.removeFavorite(f) }) { Text("Retirer") }
                }
            }
            TextButton(onClick = { showAdvanced = !showAdvanced }) {
                Text(if (showAdvanced) "Masquer les options avancées" else "Options avancées")
            }
            if (showAdvanced) {
                StationDropdown("Arrêt de départ le matin", state.home, Modifier.fillMaxWidth()) {
                    if (it != state.city) vm.saveStations(it, state.city)
                }
                StationDropdown("Arrêt de départ du retour", state.city, Modifier.fillMaxWidth()) {
                    if (it != state.home) vm.saveStations(state.home, it)
                }
                TextButton(onClick = { vm.saveStations(TramTrainLine.LA_CHAPELLE_CENTRE, TramTrainLine.NANTES) }) {
                    Text("Revenir aux arrêts par défaut")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StationDropdown(label: String, value: Station, modifier: Modifier, onSelect: (Station) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        OutlinedTextField(
            value = value.name,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            TramTrainLine.stations.forEach { station ->
                DropdownMenuItem(
                    text = { Text(station.name) },
                    onClick = { expanded = false; onSelect(station) },
                )
            }
        }
    }
}

@Composable
private fun DirectionList(
    state: ListState,
    isFavorite: (Departure) -> Boolean,
    onToggleFavorite: (Departure) -> Unit,
) {
    when (state) {
        ListState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        ListState.Downloading -> Box(Modifier.fillMaxSize(), Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Text("Téléchargement des horaires SNCF (5 Mo)…", Modifier.padding(16.dp))
            }
        }
        is ListState.Error -> CenteredMessage(state.message)
        is ListState.Loaded ->
            if (state.departures.isEmpty()) CenteredMessage("Aucun départ direct prochainement")
            else LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.departures, key = { it.tripId }) {
                    DepartureCard(it, isFavorite(it), onToggleFavorite = { onToggleFavorite(it) })
                }
            }
    }
}

@Composable
private fun CenteredMessage(text: String) {
    // Dans une LazyColumn pour que le tirer-pour-rafraîchir fonctionne aussi ici.
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally) {
        item { Text(text, Modifier.padding(32.dp), style = MaterialTheme.typography.bodyLarge) }
    }
}

@Composable
private fun DepartureCard(d: Departure, favorite: Boolean, onToggleFavorite: () -> Unit) {
    val cancelled = d.status == DepartureStatus.CANCELLED
    Card(colors = CardDefaults.cardColors()) {
        Column(Modifier.padding(16.dp).fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    d.scheduledDeparture.format(HOUR),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textDecoration = if (cancelled || d.delayMinutes > 0) TextDecoration.LineThrough else null,
                )
                if (!cancelled && d.delayMinutes > 0) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        d.expectedDeparture.format(HOUR),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = StatusColors.delayed,
                    )
                }
                Spacer(Modifier.weight(1f))
                StatusLabel(d)
                val weekend = d.scheduledDeparture.dayOfWeek.value >= 6
                TextButton(onClick = onToggleFavorite, enabled = favorite || !weekend) {
                    Text(if (favorite) "★" else "☆", style = MaterialTheme.typography.titleLarge,
                        color = if (favorite) StatusColors.delayed else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(
                "Arrivée ${d.expectedArrival.format(HOUR)} · ${d.direction}" +
                    (d.platform?.let { " · voie $it" } ?: ""),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "Train n° ${d.trainNumber}" + if (d.realtime) "" else " · horaire théorique",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            d.messages.forEach {
                Text(it, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun StatusLabel(d: Departure) {
    val (text, color) = when (d.status) {
        DepartureStatus.ON_TIME -> "À l'heure" to StatusColors.onTime
        DepartureStatus.DELAYED -> "+${d.delayMinutes} min" to StatusColors.delayed
        DepartureStatus.CANCELLED -> "Supprimé" to StatusColors.cancelled
    }
    Text(text, color = color, fontWeight = FontWeight.SemiBold)
}
