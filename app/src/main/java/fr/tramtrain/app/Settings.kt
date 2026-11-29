package fr.tramtrain.app

import android.content.Context

/** Préférences locales : clé API, gares choisies et identifiants Navitia déjà résolus. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("tramtrain", Context.MODE_PRIVATE)

    var apiKey: String
        get() = prefs.getString("api_key", null)?.takeIf { it.isNotBlank() } ?: BuildConfig.NAVITIA_KEY
        set(value) = prefs.edit().putString("api_key", value.trim()).apply()

    var stationA: String
        get() = prefs.getString("station_a", null) ?: "Nantes"
        set(value) = prefs.edit().putString("station_a", value).apply()

    var stationB: String
        get() = prefs.getString("station_b", null) ?: "Châteaubriant"
        set(value) = prefs.edit().putString("station_b", value).apply()

    fun cachedStationId(name: String): String? = prefs.getString("id_$name", null)
    fun cacheStationId(name: String, id: String) = prefs.edit().putString("id_$name", id).apply()
}
