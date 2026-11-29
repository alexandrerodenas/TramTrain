package fr.tramtrain.navitia

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

internal object DepartureMapper {
    private val FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")

    fun parse(value: String): LocalDateTime = LocalDateTime.parse(value, FORMAT)
    fun format(value: LocalDateTime): String = value.format(FORMAT)

    /** Transforme une réponse /journeys en départs directs (un seul tronçon en transport public). */
    fun map(response: JourneysResponse): List<Departure> {
        val disruptions = response.disruptions.associateBy { it.id }
        return response.journeys.mapNotNull { journey ->
            val sections = journey.sections.filter { it.type == "public_transport" }
            if (sections.size != 1) return@mapNotNull null // on ne garde que les trajets directs
            val s = sections.single()
            val dep = s.departure?.let(::parse) ?: return@mapNotNull null
            val arr = s.arrival?.let(::parse) ?: return@mapNotNull null
            val baseDep = s.baseDeparture?.let(::parse) ?: dep
            val baseArr = s.baseArrival?.let(::parse) ?: arr

            val linked = (s.links + s.info?.links.orEmpty())
                .filter { it.type == "disruption" }
                .mapNotNull { disruptions[it.id] }
                .filter { it.status == null || it.status == "active" }
                .distinctBy { it.id }
            val cancelled = linked.any { it.severity?.effect == "NO_SERVICE" } ||
                journey.status == "NO_SERVICE"
            val delayed = dep.isAfter(baseDep)

            Departure(
                tripId = tripKey(s.info, baseDep),
                scheduledDeparture = baseDep,
                expectedDeparture = dep,
                scheduledArrival = baseArr,
                expectedArrival = arr,
                direction = cleanDirection(s.info?.direction),
                trainNumber = s.info?.tripShortName ?: s.info?.headsign,
                mode = s.info?.physicalMode ?: s.info?.commercialMode,
                status = when {
                    cancelled -> DepartureStatus.CANCELLED
                    delayed -> DepartureStatus.DELAYED
                    else -> DepartureStatus.ON_TIME
                },
                messages = linked.flatMap { d -> d.messages.map { it.text.trim() } }
                    .filter { it.isNotEmpty() }.distinct(),
            )
        }
    }

    /**
     * Fusionne l'horaire théorique et le temps réel. Navitia retire les trains supprimés
     * de la réponse temps réel : un train théorique absent du temps réel est donc marqué supprimé.
     */
    fun merge(base: List<Departure>, realtime: List<Departure>): List<Departure> {
        val realtimeKeys = realtime.map { it.tripId }.toSet()
        val missing = base.filter { it.tripId !in realtimeKeys }
            .map { it.copy(status = DepartureStatus.CANCELLED) }
        // Seuls les trains supprimés qui tombent dans la fenêtre du temps réel sont fiables :
        // au-delà, ils peuvent simplement ne pas avoir été demandés.
        val lastRealtime = realtime.maxOfOrNull { it.scheduledDeparture }
        val reliableMissing = if (lastRealtime == null) missing
        else missing.filter { !it.scheduledDeparture.isAfter(lastRealtime) }
        return (realtime + reliableMissing).sortedBy { it.scheduledDeparture }
    }

    private fun tripKey(info: DisplayInfoDto?, baseDeparture: LocalDateTime): String =
        "${info?.tripShortName ?: info?.headsign ?: "?"}@${format(baseDeparture)}"

    /** "Châteaubriant (Châteaubriant)" -> "Châteaubriant". */
    internal fun cleanDirection(direction: String?): String {
        if (direction.isNullOrBlank()) return ""
        val m = Regex("""^(.*?)\s*\((.*)\)$""").find(direction.trim()) ?: return direction.trim()
        val (name, city) = m.destructured
        return if (name.equals(city, ignoreCase = true)) name else direction.trim()
    }
}
