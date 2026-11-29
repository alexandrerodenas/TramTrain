package fr.tramtrain.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import fr.tramtrain.sncf.Departure
import fr.tramtrain.sncf.DepartureFinder
import fr.tramtrain.sncf.DepartureStatus
import fr.tramtrain.sncf.SncfException
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * Vérifie toutes les 15 minutes (minimum imposé par Android) les trains des deux trajets
 * qui partent dans les 2 heures, et envoie une notification par train supprimé ou en retard.
 */
class AlertWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val settings = Settings(applicationContext)
        if (!settings.alertsEnabled) return Result.success()
        val repository = DepartureRepository(applicationContext)
        val result = try {
            // La nuit, aucun train : on n'interroge pas le temps réel (économise données et batterie).
            if (!repository.hasDepartureWithin(FAVORITE_WINDOW)) return Result.success()
            repository.load()
        } catch (e: SncfException) {
            return Result.success() // on réessaiera dans 15 minutes
        }
        if (result.realtimeError != null) return Result.success()
        val now = LocalDateTime.now(DepartureFinder.ZONE)
        val favorites = settings.favorites
        val trips = listOf(
            Triple(result.toCity, true, "${settings.home.name} → ${settings.city.name}"),
            Triple(result.toHome, false, "${settings.city.name} → ${settings.home.name}"),
        )
        val fresh = mutableListOf<String>()
        for ((departures, toCity, label) in trips) {
            for (d in departures) {
                val favorite = favorites.isFavorite(d, toCity)
                if (!(if (favorite) favoriteAlert(d, now) else alertable(d, now))) continue
                val key = alertKey(d, favorite)
                if (settings.alreadyNotified(key)) continue
                Alerts.notify(applicationContext, d, label, favorite)
                fresh += key
            }
        }
        settings.markNotified(fresh)
        return Result.success()
    }

    companion object {
        private val WINDOW: Duration = Duration.ofHours(2)
        /** Les favoris sont surveillés plus tôt, dès que la SNCF publie une information. */
        private val FAVORITE_WINDOW: Duration = Duration.ofHours(4)
        private const val MIN_DELAY_MINUTES = 5

        private fun upcoming(d: Departure, now: LocalDateTime, window: Duration) =
            d.scheduledDeparture.isBefore(now.plus(window)) &&
                (d.expectedDeparture.isAfter(now) || d.scheduledDeparture.isAfter(now))

        /** Trains ordinaires : suppression ou retard d'au moins 5 min. */
        fun alertable(d: Departure, now: LocalDateTime) = upcoming(d, now, WINDOW) &&
            (d.status == DepartureStatus.CANCELLED || d.delayMinutes >= MIN_DELAY_MINUTES)

        /** Favoris : toute alerte (suppression, retard même d'1 min, message de perturbation). */
        fun favoriteAlert(d: Departure, now: LocalDateTime) = upcoming(d, now, FAVORITE_WINDOW) &&
            (d.status != DepartureStatus.ON_TIME || d.delayMinutes > 0 || d.messages.isNotEmpty())

        /**
         * Une nouvelle alerte part quand la situation change : statut, retard (par paliers de 5 min,
         * à la minute pour un favori) ou nouveau message.
         */
        fun alertKey(d: Departure, favorite: Boolean) =
            if (favorite) "${d.tripId}|${d.status}|${d.delayMinutes}|${d.messages.hashCode()}"
            else "${d.tripId}|${d.status}|${d.delayMinutes / 5}"
    }
}

object Alerts {
    private const val CHANNEL = "perturbations"
    private const val WORK = "alertes-trains"
    private val HOUR = DateTimeFormatter.ofPattern("HH:mm")

    fun schedule(context: Context, enabled: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!enabled) {
            wm.cancelUniqueWork(WORK)
            return
        }
        val request = PeriodicWorkRequestBuilder<AlertWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(CHANNEL, "Retards et suppressions", NotificationManager.IMPORTANCE_HIGH)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun notify(context: Context, d: Departure, tripLabel: String, favorite: Boolean = false) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return
        val star = if (favorite) "★ " else ""
        val title = star + when {
            d.status == DepartureStatus.CANCELLED -> "Supprimé : ${d.scheduledDeparture.format(HOUR)}"
            d.delayMinutes > 0 -> "+${d.delayMinutes} min : ${d.scheduledDeparture.format(HOUR)} → ${d.expectedDeparture.format(HOUR)}"
            else -> "Info trafic : ${d.scheduledDeparture.format(HOUR)}"
        }
        val text = listOf(tripLabel, d.messages.firstOrNull()).filterNotNull().joinToString("\n")
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(tripLabel)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(d.tripId.hashCode(), notification)
    }
}
