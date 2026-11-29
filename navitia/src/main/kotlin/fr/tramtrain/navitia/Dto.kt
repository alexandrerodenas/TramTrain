package fr.tramtrain.navitia

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Sous-ensemble de la réponse Navitia (https://doc.navitia.io) dont l'appli a besoin.

@Serializable
internal data class PlacesResponse(val places: List<PlaceDto> = emptyList())

@Serializable
internal data class PlaceDto(
    val id: String,
    val name: String,
    @SerialName("embedded_type") val embeddedType: String? = null,
    val quality: Int? = null,
)

@Serializable
internal data class JourneysResponse(
    val journeys: List<JourneyDto> = emptyList(),
    val disruptions: List<DisruptionDto> = emptyList(),
    val error: ErrorDto? = null,
)

@Serializable
internal data class ErrorDto(val id: String? = null, val message: String? = null)

@Serializable
internal data class JourneyDto(
    val status: String? = null,
    val sections: List<SectionDto> = emptyList(),
)

@Serializable
internal data class SectionDto(
    val type: String,
    @SerialName("departure_date_time") val departure: String? = null,
    @SerialName("arrival_date_time") val arrival: String? = null,
    @SerialName("base_departure_date_time") val baseDeparture: String? = null,
    @SerialName("base_arrival_date_time") val baseArrival: String? = null,
    @SerialName("display_informations") val info: DisplayInfoDto? = null,
    val links: List<LinkDto> = emptyList(),
)

@Serializable
internal data class DisplayInfoDto(
    val direction: String? = null,
    val headsign: String? = null,
    @SerialName("trip_short_name") val tripShortName: String? = null,
    @SerialName("physical_mode") val physicalMode: String? = null,
    @SerialName("commercial_mode") val commercialMode: String? = null,
    val links: List<LinkDto> = emptyList(),
)

@Serializable
internal data class LinkDto(val type: String? = null, val id: String? = null, val rel: String? = null)

@Serializable
internal data class DisruptionDto(
    val id: String,
    @SerialName("disruption_id") val disruptionId: String? = null,
    val status: String? = null,
    val severity: SeverityDto? = null,
    val messages: List<MessageDto> = emptyList(),
)

@Serializable
internal data class SeverityDto(val effect: String? = null, val name: String? = null)

@Serializable
internal data class MessageDto(val text: String)
