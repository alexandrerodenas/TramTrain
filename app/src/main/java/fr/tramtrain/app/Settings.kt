package fr.tramtrain.app

import android.content.Context

/**
 * Préférences locales. L'appli suit deux trajets :
 * [homeStation] -> [cityStation] (vers Nantes) et [cityStation] -> [homeStation] (retour).
 */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("tramtrain", Context.MODE_PRIVATE)

    var apiKey: String
        get() = prefs.getString("api_key", null)?.takeIf { it.isNotBlank() } ?: BuildConfig.NAVITIA_KEY
        set(value) = prefs.edit().putString("api_key", value.trim()).apply()

    /** Arrêt de départ du matin (par défaut La Chapelle-sur-Erdre Centre). */
    var homeStation: String
        get() = prefs.getString("home_station", null) ?: DEFAULT_HOME
        set(value) = prefs.edit().putString("home_station", value).apply()

    /** Arrêt de départ du retour (par défaut Nantes, côté Jardin des Plantes). */
    var cityStation: String
        get() = prefs.getString("city_station", null) ?: DEFAULT_CITY
        set(value) = prefs.edit().putString("city_station", value).apply()

    var alertsEnabled: Boolean
        get() = prefs.getBoolean("alerts", true)
        set(value) = prefs.edit().putBoolean("alerts", value).apply()

    fun cachedStationId(name: String): String? = prefs.getString("id_$name", null)
    fun cacheStationId(name: String, id: String) = prefs.edit().putString("id_$name", id).apply()

    /** Alertes déjà envoyées (clé = train + statut), pour ne pas notifier deux fois. */
    fun alreadyNotified(key: String): Boolean = key in prefs.getStringSet("notified", emptySet())!!
    fun markNotified(keys: Collection<String>) {
        // On ne garde que les 200 dernières clés.
        val all = (prefs.getStringSet("notified", emptySet())!! + keys).toList().takeLast(200).toSet()
        prefs.edit().putStringSet("notified", all).apply()
    }

    companion object {
        const val DEFAULT_HOME = "La Chapelle-sur-Erdre Centre"
        const val DEFAULT_CITY = "Nantes"
    }
}
