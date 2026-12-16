package com.losmi.findmybus.transit

import com.losmi.findmybus.db.FindMyBusDatabase
import com.losmi.findmybus.model.RideStationSelection
import io.ktor.client.request.get
import io.ktor.client.plugins.timeout
import io.ktor.client.statement.bodyAsText
import com.losmi.findmybus.cloud.PocketBaseApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.*

@Serializable
data class TransitStation(
    val id: String,
    val name: String,
    val searchText: String,
    val stopCode: String? = null,
    val platformLabel: String? = null,
    val cityName: String? = null,
    val identityPrecision: String = "provider_stop",
    val coordinates: List<Double>? = null
) {
    val detail: String get() = listOfNotNull(cityName, stopCode, platformLabel, id,
        if (identityPrecision == "scraper_name_collapsed") "Coarse stop identity" else "Provider stop; platform unverified"
    ).joinToString(" · ")
}

@Serializable
data class TransitRoute(
    val id: String, val displayNumber: String, val name: String, val variantIds: List<String>,
    val mode: String = "bus", val groups: List<String> = emptyList(), val groupIds: List<String> = emptyList()
) {
    // The full Novi Sad server snapshot uses timetable IDs. Bundled selectors use their labels.
    fun servesGroup(number: String): Boolean = groups.any { it.equals(number, ignoreCase = true) } ||
        groupIds.any { it.removePrefix("jgsp:group:").trimEnd('.', '*').equals(number, ignoreCase = true) }
}

@Serializable
data class TransitOccurrence(val stationId: String, val sequence: Int)

@Serializable
data class TransitVariant(val id: String, val routeId: String, val directionId: String? = null, val stops: List<TransitOccurrence>)

data class NearbyStation(val selection: RideStationSelection, val distanceMeters: Int, val lines: List<String>)

data class StationChoice(val station: TransitStation, val selection: RideStationSelection)

@Serializable
data class TransitCatalog(
    val schemaVersion: Int,
    val version: String,
    val stations: List<TransitStation>,
    val routes: List<TransitRoute>,
    val routeVariants: List<TransitVariant>,
    val networkId: String = "novi_sad"
) {
    fun validate(): TransitCatalog {
        require(schemaVersion == 1 && version.isNotBlank() && stations.isNotEmpty()) { "Unsupported or empty catalog" }
        require(networkId == "novi_sad" || networkId == "belgrade")
        if (networkId == "belgrade") {
            require(version.startsWith("belgrade-") && stations.all { it.id.startsWith("belgrade:") })
            require(routes.isNotEmpty() && routes.all { it.id.startsWith("belgrade:") })
            require(routeVariants.all { it.id.startsWith("belgrade:") })
        } else {
            require(!version.startsWith("belgrade-") && stations.none { it.id.startsWith("belgrade:") })
        }
        val ids = stations.map { it.id }.toSet()
        require(ids.size == stations.size && stations.all { it.id.isNotBlank() && it.name.isNotBlank() })
        val routesById = routes.associateBy { it.id }
        val variants = routeVariants.associateBy { it.id }
        require(routesById.size == routes.size && variants.size == routeVariants.size)
        require(routes.all { route -> route.variantIds.all { variants[it]?.routeId == route.id } })
        require(routeVariants.all { variant -> variant.routeId in routesById &&
            variant.stops.withIndex().all { (i, stop) -> stop.sequence == i && stop.stationId in ids } })
        return this
    }

    fun matchingRoutes(mode: String, line: String): List<TransitRoute> {
        val number = line.trim().uppercase()
        val available = routes.filter { it.mode == mode }
        if (number.isEmpty()) return available
        val exact = available.filter { it.displayNumber.uppercase() == number }
        if (exact.isNotEmpty() || networkId != "novi_sad") return exact
        val grouped = available.filter { it.servesGroup(number) }
        if (grouped.isNotEmpty() || !number.all(Char::isDigit)) return grouped
        // Some services (e.g. 20) have only directional labels and no timetable group.
        return available.filter { it.displayNumber.takeWhile(Char::isDigit) == number }
    }

    /** Filter before ranking so a busy interchange cannot hide a more distant matching stop.
     * Only route occurrences establish membership. A nearby platform need not serve the same line. */
    fun nearestStations(latitude: Double, longitude: Double, mode: String, line: String, limit: Int): List<NearbyStation> {
        if (limit <= 0 || latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return emptyList()
        val matching = matchingRoutes(mode, line)
        if (matching.isEmpty()) return emptyList()
        val byRoute = matching.associate { it.id to it.displayNumber }
        val serving = mutableMapOf<String, MutableSet<String>>()
        for (variant in routeVariants) {
            val label = byRoute[variant.routeId] ?: continue
            for (visit in variant.stops) serving.getOrPut(visit.stationId) { linkedSetOf() }.add(label)
        }
        val radians = PI / 180
        val latCos = cos(latitude * radians)
        return stations.asSequence().filter { it.id in serving }.mapNotNull { station ->
            val point = station.coordinates ?: return@mapNotNull null
            if (point.size != 2 || point[0] !in -180.0..180.0 || point[1] !in -90.0..90.0) return@mapNotNull null
            val dy = sin((point[1] - latitude) * radians / 2)
            val dx = sin((point[0] - longitude) * radians / 2)
            val a = dy * dy + latCos * cos(point[1] * radians) * dx * dx
            station to (12_742_000 * asin(sqrt(a.coerceIn(0.0, 1.0))))
        }.sortedBy { it.second }.take(limit).map { (station, meters) ->
            // A distance match cannot establish the direction or the visit index on a loop.
            NearbyStation(RideStationSelection(station.id, station.name, station.stopCode,
                station.platformLabel, version), meters.roundToInt(), serving.getValue(station.id).toList())
        }.toList()
    }

    fun choices(query: String, variantId: String? = null): List<StationChoice> {
        val terms = stationSearchText(query).split(' ').filter { it.isNotBlank() }
        val byId = stations.associateBy { it.id }
        val variant = routeVariants.firstOrNull { it.id == variantId }
        val occurrences = variant?.stops?.mapNotNull { stop -> byId[stop.stationId]?.let { it to stop.sequence } }
            ?: stations.sortedBy { it.name }.map { it to null }
        return occurrences.filter { (s, _) -> terms.all { it in s.searchText || it in stationSearchText("${s.name} ${s.stopCode.orEmpty()} ${s.id} ${s.cityName.orEmpty()}") } }
            .map { (s, sequence) -> StationChoice(s, RideStationSelection(
                stationId = s.id, nameSnapshot = s.name, stopCodeSnapshot = s.stopCode,
                platformSnapshot = s.platformLabel, catalogVersion = version,
                routeVariantId = variant?.id, directionId = variant?.directionId, sequence = sequence
            )) }
    }
}

/** Serbian Latin/Cyrillic and accents; kept in parity with the catalog's search index. */
fun stationSearchText(value: String): String {
    val cyrillic = "абвгдђежзијклљмнњопрстћуфхцчџш"
    val latin = listOf("a","b","v","g","d","dj","e","z","z","i","j","k","l","lj","m","n","nj","o","p","r","s","t","c","u","f","h","c","c","dz","s")
    return buildString {
        value.lowercase().forEach { ch ->
            val i = cyrillic.indexOf(ch)
            append(if (i >= 0) latin[i] else when (ch) { 'š' -> "s"; 'č', 'ć' -> "c"; 'ž' -> "z"; 'đ' -> "dj"; else -> ch.toString() })
        }
    }.map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("").split(' ').filter { it.isNotBlank() }.joinToString(" ")
}

/** One validated snapshot is committed atomically. Failed downloads never replace the cached version. */
class TransitCatalogRepository(private val database: FindMyBusDatabase, baseUrl: String) {
    private val root = baseUrl.trimEnd('/')
    private val json = Json { ignoreUnknownKeys = true }
    private val http = PocketBaseApi.defaultHttpClient().config {
        install(io.ktor.client.plugins.HttpTimeout) { requestTimeoutMillis = 20_000 }
    }
    private val mutex = Mutex()

    private fun networkRoot(networkId: String): String = when (networkId) {
        "novi_sad" -> "$root/api/findmybus"
        "belgrade" -> "$root/api/findmybus/networks/belgrade"
        else -> error("Unknown transport network.")
    }

    // Reuse the durable public-catalog cache with keys separate from the station selectors.
    private val fleetMutex = Mutex()

    private fun decodeFleet(networkId: String, raw: String): FleetCatalog {
        require(raw.length <= 2_000_000)
        return json.decodeFromString<FleetCatalog>(raw).validate(networkId)
    }

    fun bundledFleet(networkId: String, raw: String): FleetCatalog? =
        runCatching { decodeFleet(networkId, raw) }.getOrNull()

    fun cachedFleet(networkId: String): FleetCatalog? = runCatching {
        cachedJsonFor("fleet:$networkId")?.let { decodeFleet(networkId, it) }
    }.getOrNull()

    internal fun installFleet(networkId: String, raw: String): FleetCatalog {
        val verified = decodeFleet(networkId, raw)
        database.findMyBusQueries.saveCatalog("fleet:$networkId", raw)
        return verified
    }

    @Throws(Exception::class)
    suspend fun refreshFleet(networkId: String): FleetCatalog = fleetMutex.withLock {
        require(networkId == "novi_sad" || networkId == "belgrade")
        check(root.isNotBlank()) { "Fleet updates require a configured server." }
        val response = http.get("$root/api/findmybus/networks/$networkId/fleet") {
            timeout { requestTimeoutMillis = 7000 }
        }
        check(response.status.value == 200) { "Fleet update unavailable." }
        installFleet(networkId, response.bodyAsText())
    }

    fun cachedJson(): String? = cachedJsonFor("novi_sad")
    fun cached(): TransitCatalog? = cachedFor("novi_sad")
    fun bundled(raw: String): TransitCatalog? = bundledFor("novi_sad", raw)
    fun cachedJsonFor(networkId: String): String? =
        database.findMyBusQueries.selectCatalog(networkId).executeAsOneOrNull()
    fun cachedFor(networkId: String): TransitCatalog? =
        cachedJsonFor(networkId)?.let { bundledFor(networkId, it) }
    fun bundledFor(networkId: String, raw: String): TransitCatalog? =
        runCatching { decode(networkId, raw) }.getOrNull()

    private fun decode(networkId: String, raw: String) =
        json.decodeFromString<TransitCatalog>(raw).validate().also { require(it.networkId == networkId) }

    internal fun installValidated(raw: String, networkId: String = "novi_sad"): String {
        decode(networkId, raw)
        database.findMyBusQueries.saveCatalog(networkId, raw)
        return raw
    }

    @Throws(Exception::class)
    suspend fun refreshJson(): String = refreshJsonFor("novi_sad")

    @Throws(Exception::class)
    suspend fun refreshJsonFor(networkId: String): String = mutex.withLock {
        val response = http.get("${networkRoot(networkId)}/catalog")
        check(response.status.value == 200) { "Station catalog unavailable" }
        installValidated(response.bodyAsText(), networkId)
    }

    @Throws(Exception::class)
    suspend fun refresh(): TransitCatalog = refreshFor("novi_sad")

    @Throws(Exception::class)
    suspend fun refreshFor(networkId: String): TransitCatalog = decode(networkId, refreshJsonFor(networkId))
}
