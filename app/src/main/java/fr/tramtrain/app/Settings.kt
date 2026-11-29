package fr.tramtrain.app

import android.content.Context
import fr.tramtrain.sncf.Station
import fr.tramtrain.sncf.TramTrainLine

/**
 * Préférences locales. L'appli suit deux trajets :
 * [home] -> [city] (vers Nantes le matin) et [city] -> [home] (retour).
 */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("tramtrain", Context.MODE_PRIVATE)

    /** Arrêt de départ du matin (par défaut La Chapelle Centre). */
    var home: Station
        get() = station("home_uic") ?: TramTrainLine.LA_CHAPELLE_CENTRE
        set(value) = prefs.edit().putString("home_uic", value.uic).apply()

    /** Arrêt de départ du retour (par défaut Nantes, côté Jardin des Plantes). */
    var city: Station
        get() = station("city_uic") ?: TramTrainLine.NANTES
        set(value) = prefs.edit().putString("city_uic", value.uic).apply()

    var alertsEnabled: Boolean
        get() = prefs.getBoolean("alerts", true)
        set(value) = prefs.edit().putBoolean("alerts", value).apply()

    /** Trains favoris (préréglés au premier lancement). */
    var favorites: Set<Favorite>
        get() = prefs.getStringSet("favorites", null)?.mapNotNull(Favorite::decode)?.toSet() ?: Favorite.DEFAULTS
        set(value) = prefs.edit().putStringSet("favorites", value.map { it.encode() }.toSet()).apply()

    private fun station(key: String) = prefs.getString(key, null)?.let(TramTrainLine::station)

    /** Alertes déjà envoyées (clé = train + statut), pour ne pas notifier deux fois. */
    fun alreadyNotified(key: String): Boolean = key in prefs.getStringSet("notified", emptySet())!!
    fun markNotified(keys: Collection<String>) {
        if (keys.isEmpty()) return
        val all = (prefs.getStringSet("notified", emptySet())!! + keys).toList().takeLast(200).toSet()
        prefs.edit().putStringSet("notified", all).apply()
    }
}
