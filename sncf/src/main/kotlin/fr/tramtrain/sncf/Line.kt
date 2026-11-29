package fr.tramtrain.sncf

/** Un arrêt de la ligne, identifié par son code UIC SNCF. */
data class Station(val uic: String, val name: String)

/** Ligne tram-train C7 Nantes – Châteaubriant, arrêts dans l'ordre. */
object TramTrainLine {
    val NANTES = Station("87481002", "Nantes (Jardin des Plantes)")
    val LA_CHAPELLE_CENTRE = Station("87481564", "La Chapelle Centre")

    val stations: List<Station> = listOf(
        NANTES,
        Station("87590331", "Haluchère-Batignolles"),
        Station("87590349", "Babinière"),
        Station("87590356", "Erdre-Active"),
        LA_CHAPELLE_CENTRE,
        Station("87590364", "La Chapelle-Aulnay"),
        Station("87590828", "Sucé-sur-Erdre"),
        Station("87481598", "Nort-sur-Erdre"),
        Station("87481614", "Abbaretz"),
        Station("87481622", "Issé"),
        Station("87590372", "Châteaubriant"),
    )

    private val byUic = stations.associateBy { it.uic }
    fun station(uic: String): Station? = byUic[uic]

    /** Les arrêts tram-train du GTFS SNCF s'appellent « StopPoint:OCETramTrain-<UIC> ». */
    fun uicOf(stopId: String): String? {
        if (!stopId.contains("TramTrain")) return null
        val uic = stopId.substringAfterLast('-')
        return uic.takeIf { it in byUic }
    }
}
