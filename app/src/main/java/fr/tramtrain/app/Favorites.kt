package fr.tramtrain.app

import fr.tramtrain.sncf.Departure
import java.time.DayOfWeek
import java.time.LocalTime

/** Un train favori : une heure de départ dans un sens donné, du lundi au vendredi. */
data class Favorite(val toCity: Boolean, val time: LocalTime) {
    fun matches(d: Departure, toCity: Boolean): Boolean =
        this.toCity == toCity &&
            d.scheduledDeparture.toLocalTime().withSecond(0) == time &&
            d.scheduledDeparture.dayOfWeek !in WEEKEND

    fun encode() = "${if (toCity) "C" else "H"}|$time"

    companion object {
        private val WEEKEND = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

        /** Préréglage : 8 h 44 vers Nantes et 17 h 35 au retour. */
        val DEFAULTS = setOf(Favorite(true, LocalTime.of(8, 44)), Favorite(false, LocalTime.of(17, 35)))

        fun decode(s: String): Favorite? {
            val (dir, time) = s.split('|').takeIf { it.size == 2 } ?: return null
            return runCatching { Favorite(dir == "C", LocalTime.parse(time)) }.getOrNull()
        }
    }
}

fun Set<Favorite>.isFavorite(d: Departure, toCity: Boolean) = any { it.matches(d, toCity) }
