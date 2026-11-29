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
            if (!repository.hasDepartureWithin(WINDOW)) return Result.success()
            repository.load()
        } catch (e: SncfException) {
            return Result.success() // on réessaiera dans 15 minutes
        }
        if (result.realtimeError != null) return Result.success()
        val now = LocalDateTime.now(DepartureFinder.ZONE)
        val trips = listOf(
            result.toCity to "${settings.home.name} → ${settings.city.name}",
            result.toHome to "${settings.city.name} → ${settings.home.name}",
        )
        val fresh = mutableListOf<String>()
        for ((departures, label) in trips) {
            for (d in alertable(departures, now)) {
                val key = alertKey(d)
                if (settings.alreadyNotified(key)) continue
                Alerts.notify(applicationContext, d, label)
                fresh += key
            }
        }
        settings.markNotified(fresh)
        return Result.success()
    }

    companion object {
        private val WINDOW: Duration = Duration.ofHours(2)
        private const val MIN_DELAY_MINUTES = 5

        fun alertable(departures: List<Departure>, now: LocalDateTime) = departures.filter {
            it.scheduledDeparture.isBefore(now.plus(WINDOW)) &&
                (it.expectedDeparture.isAfter(now) || it.scheduledDeparture.isAfter(now)) &&
                (it.status == DepartureStatus.CANCELLED || it.delayMinutes >= MIN_DELAY_MINUTES)
        }

        /** Une nouvelle alerte part si le statut change ou si le retard augmente d'au moins 5 min. */
        fun alertKey(d: Departure) = "${d.tripId}|${d.status}|${d.delayMinutes / 5}"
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

    fun notify(context: Context, d: Departure, tripLabel: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return
        val title = when (d.status) {
            DepartureStatus.CANCELLED -> "Supprimé : ${d.scheduledDeparture.format(HOUR)}"
            else -> "+${d.delayMinutes} min : ${d.scheduledDeparture.format(HOUR)} → ${d.expectedDeparture.format(HOUR)}"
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
