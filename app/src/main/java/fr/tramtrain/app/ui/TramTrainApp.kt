package fr.tramtrain.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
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
import fr.tramtrain.app.DirectionState
import fr.tramtrain.app.Settings
import fr.tramtrain.app.UiState
import fr.tramtrain.navitia.Departure
import fr.tramtrain.navitia.DepartureStatus
import fr.tramtrain.navitia.TramTrainLine
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val HOUR = DateTimeFormatter.ofPattern("HH:mm")

/** Nom affiché d'un arrêt : la gare de Nantes est indiquée côté Jardin des Plantes. */
fun displayName(station: String) =
    if (station == "Nantes") "Nantes (Jardin des Plantes)" else station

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

    if (!state.hasKey) {
        ApiKeyDialog(canDismiss = false, onSave = vm::saveApiKey, onDismiss = {})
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
                    text = { TabLabel(state.homeStation, state.cityStation) })
                Tab(selected = tab == 1, onClick = { tab = 1 },
                    text = { TabLabel(state.cityStation, state.homeStation) })
            }
            PullToRefreshBox(
                isRefreshing = state.refreshing,
                onRefresh = vm::refreshNow,
                modifier = Modifier.weight(1f),
            ) {
                DirectionList(if (tab == 0) state.toCity else state.toHome)
            }
            state.updatedAt?.let {
                Text(
                    "Mis à jour à ${it.format(HOUR)} · données SNCF",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun TabLabel(from: String, to: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(displayName(from), style = MaterialTheme.typography.labelMedium, maxLines = 1)
        Text("→ ${displayName(to)}", style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreen(state: UiState, vm: DeparturesViewModel, onClose: () -> Unit) {
    var showKeyDialog by rememberSaveable { mutableStateOf(false) }
    var showAdvanced by rememberSaveable { mutableStateOf(false) }
    if (showKeyDialog) {
        ApiKeyDialog(canDismiss = true,
            onSave = { vm.saveApiKey(it); showKeyDialog = false },
            onDismiss = { showKeyDialog = false })
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Options") },
                navigationIcon = { TextButton(onClick = onClose) { Text("←") } },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).padding(16.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Alertes", style = MaterialTheme.typography.titleMedium)
                    Text("Notification quand un train des 2 prochaines heures est supprimé ou a 5 min de retard ou plus.",
                        style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = state.alertsEnabled, onCheckedChange = vm::setAlerts)
            }
            OutlinedButton(onClick = { showKeyDialog = true }) { Text("Changer la clé API SNCF") }
            TextButton(onClick = { showAdvanced = !showAdvanced }) {
                Text(if (showAdvanced) "Masquer les options avancées" else "Options avancées")
            }
            if (showAdvanced) {
                StationDropdown("Arrêt de départ le matin", state.homeStation, Modifier.fillMaxWidth()) {
                    if (it != state.cityStation) vm.saveStations(it, state.cityStation)
                }
                StationDropdown("Arrêt de départ du retour", state.cityStation, Modifier.fillMaxWidth()) {
                    if (it != state.homeStation) vm.saveStations(state.homeStation, it)
                }
                TextButton(onClick = { vm.saveStations(Settings.DEFAULT_HOME, Settings.DEFAULT_CITY) }) {
                    Text("Revenir aux arrêts par défaut")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StationDropdown(label: String, value: String, modifier: Modifier, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        OutlinedTextField(
            value = displayName(value),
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
                    text = { Text(displayName(station)) },
                    onClick = { expanded = false; onSelect(station) },
                )
            }
        }
    }
}

@Composable
private fun DirectionList(state: DirectionState) {
    when (state) {
        DirectionState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        is DirectionState.Error -> CenteredMessage(state.message)
        is DirectionState.Loaded ->
            if (state.departures.isEmpty()) CenteredMessage("Aucun départ direct prochainement")
            else LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.departures, key = { it.tripId }) { DepartureCard(it) }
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
private fun DepartureCard(d: Departure) {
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
            }
            Text(
                "Arrivée ${d.expectedArrival.format(HOUR)} · ${d.direction}",
                style = MaterialTheme.typography.bodyMedium,
            )
            val details = listOfNotNull(d.mode, d.trainNumber?.let { "n° $it" }).joinToString(" · ")
            if (details.isNotEmpty()) {
                Text(details, style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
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

@Composable
private fun ApiKeyDialog(canDismiss: Boolean, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var key by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (canDismiss) onDismiss() },
        title = { Text("Clé API SNCF") },
        text = {
            Column {
                Text("Demande une clé gratuite sur digital.sncf.com/startup/api, puis colle-la ici.")
                Spacer(Modifier.padding(4.dp))
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    singleLine = true,
                    label = { Text("Clé") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                )
            }
        },
        confirmButton = { Button(onClick = { onSave(key) }, enabled = key.isNotBlank()) { Text("Enregistrer") } },
        dismissButton = if (canDismiss) ({ TextButton(onClick = onDismiss) { Text("Annuler") } }) else null,
    )
}
