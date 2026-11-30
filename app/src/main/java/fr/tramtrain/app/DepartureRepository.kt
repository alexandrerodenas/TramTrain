package fr.tramtrain.app

import android.content.Context
import fr.tramtrain.sncf.Alert
import fr.tramtrain.sncf.Departure
import fr.tramtrain.sncf.DepartureFinder
import fr.tramtrain.sncf.GtfsImporter
import fr.tramtrain.sncf.RealtimeFeed
import fr.tramtrain.sncf.SncfClient
import fr.tramtrain.sncf.SncfException
import fr.tramtrain.sncf.Timetable
import fr.tramtrain.sncf.TimetableStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Duration
import java.time.LocalDateTime

/**
 * Horaires théoriques (GTFS SNCF, gardés sur le téléphone et rechargés tous les 3 jours)
 * + temps réel (GTFS-RT), pour les deux trajets suivis. Utilisé par l'écran et par les alertes.
 */
class DepartureRepository(context: Context) {
    private val appContext = context.applicationContext
    private val settings = Settings(appContext)
    private val client = SncfClient()
    private val timetableFile = File(appContext.filesDir, "timetable.json")

    data class Result(
        val toCity: List<Departure>,
        val toHome: List<Departure>,
        /** Null si le temps réel est à jour, sinon la raison (les horaires restent théoriques). */
        val realtimeError: String?,
        /** Source du temps réel, pour la citer. */
        val source: SncfClient.Source?,
    )

    /** [onDownload] est appelé quand il faut (re)télécharger les horaires, pour l'afficher. */
    suspend fun load(
        now: LocalDateTime = LocalDateTime.now(DepartureFinder.ZONE),
        onDownload: () -> Unit = {},
    ): Result {
        val timetable = timetable(onDownload)
        val home = settings.home.uic
        val city = settings.city.uic
        var realtimeError: String? = null
        var source: SncfClient.Source? = null
        val rt = try {
            client.realtime(timetable, listOf(home, city), now, alerts()).also { source = it.second }.first
        } catch (e: SncfException) {
            realtimeError = e.message
            RealtimeFeed.EMPTY
        }
        return Result(
            toCity = DepartureFinder.next(timetable, rt, home, city, now),
            toHome = DepartureFinder.next(timetable, rt, city, home, now),
            realtimeError = realtimeError,
            source = source,
        )
    }

    /** Messages SNCF, rechargés au plus toutes les 10 minutes (le flux pèse ~130 Ko). */
    private suspend fun alerts(): List<Alert> {
        val now = System.currentTimeMillis()
        alertsCache?.let { (at, list) -> if (now - at < ALERTS_TTL_MS) return list }
        return try {
            client.alerts().also { alertsCache = now to it }
        } catch (e: SncfException) {
            alertsCache?.second ?: emptyList()
        }
    }

    /** Vrai si un train des deux trajets part dans [window] : sinon inutile d'interroger le temps réel. */
    suspend fun hasDepartureWithin(window: Duration, now: LocalDateTime = LocalDateTime.now(DepartureFinder.ZONE)): Boolean {
        val tt = timetable {}
        val home = settings.home.uic
        val city = settings.city.uic
        return listOf(home to city, city to home).any { (a, b) ->
            DepartureFinder.next(tt, RealtimeFeed.EMPTY, a, b, now.minusMinutes(30), limit = 1, horizon = window).isNotEmpty()
        }
    }

    private suspend fun timetable(onDownload: () -> Unit): Timetable = lock.withLock {
        cached?.let { if (fresh(it)) return it }
        val stored = withContext(Dispatchers.IO) { TimetableStore.load(timetableFile) }
        if (stored != null && fresh(stored)) return stored.also { cached = it }
        onDownload()
        try {
            val imported = withContext(Dispatchers.IO) {
                val zip = File(appContext.cacheDir, "gtfs.zip")
                client.downloadTimetable(zip)
                try {
                    GtfsImporter.import(zip).also { TimetableStore.save(timetableFile, it) }
                } finally {
                    zip.delete()
                }
            }
            imported.also { cached = it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Pas de réseau ou fichier illisible : on garde les anciens horaires s'il y en a.
            stored?.also { cached = it }
                ?: throw (e as? SncfException ?: SncfException("Impossible de charger les horaires", e))
        }
    }

    private fun fresh(t: Timetable) =
        System.currentTimeMillis() - t.importedAt < Duration.ofDays(3).toMillis()

    companion object {
        private val lock = Mutex()
        @Volatile private var cached: Timetable? = null
        @Volatile private var alertsCache: Pair<Long, List<Alert>>? = null
        private const val ALERTS_TTL_MS = 10 * 60 * 1000L
    }
}
