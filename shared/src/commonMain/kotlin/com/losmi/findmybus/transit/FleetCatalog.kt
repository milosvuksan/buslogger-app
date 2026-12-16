package com.losmi.findmybus.transit

import com.losmi.findmybus.model.Fleet
import com.losmi.findmybus.model.FleetRecord
import kotlinx.serialization.Serializable

@Serializable
data class CatalogModel(
    val name: String,
    val mode: String,
    val size: String,
    val operatorId: String,
    val source: String,
    val status: String
)

@Serializable
data class CatalogVehicle(
    val mode: String,
    val operatorId: String,
    val vehicleId: String,
    val model: String,
    val size: String,
    val aliases: List<String>
)

/** Public reference data only. Personal models stay in account settings. */
@Serializable
data class FleetCatalog(
    val schemaVersion: Int,
    val networkId: String,
    val version: String,
    val sizes: List<String>,
    val models: List<CatalogModel>,
    val vehicles: List<CatalogVehicle>
) {
    internal fun validate(expected: String): FleetCatalog {
        fun String.valid(maximum: Int) = isNotBlank() && length <= maximum && this == trim() && none { it.isISOControl() }
        fun validMode(mode: String) = mode in Fleet.modes && (networkId == "belgrade" || mode == "bus")
        require(schemaVersion == 1 && expected == networkId && expected in listOf("novi_sad", "belgrade"))
        require(version.valid(100) && sizes.size in 1..100 && sizes.all { it.valid(50) })
        require(sizes.distinctBy { it.uppercase() }.size == sizes.size && vehicles.size <= 50_000)
        require(models.size in 1..5_000 && models.all {
            validMode(it.mode) && it.name.valid(200) && (it.size.isEmpty() || it.size in sizes) &&
                (it.operatorId.isEmpty() || it.operatorId.valid(100)) &&
                it.status in listOf("preset", "documented", "historical") &&
                (it.source.isEmpty() || (it.source.valid(2048) && it.source.startsWith("https://")))
        })
        val ids = mutableSetOf<Triple<String, String, String>>()
        for (record in vehicles) {
            require(validMode(record.mode) && (record.operatorId.isEmpty() || record.operatorId.valid(100)) && record.model.valid(200))
            require(record.size.isEmpty() || record.size in sizes)
            for (number in record.aliases + record.vehicleId) {
                require(number.valid(50) && ids.add(Triple(record.mode, record.operatorId.uppercase(), number.uppercase())))
            }
        }
        return this
    }

    fun modelNames(mode: String, personal: List<String>): List<String> =
        (models.filter { it.mode == mode }.map { it.name } + personal)
            .map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.uppercase() }

    /** A garage prefix alone cannot determine a vehicle. Require an unambiguous exact match. */
    fun match(mode: String, garage: String, operatorId: String): FleetRecord? {
        val number = garage.trim()
        if (number.isEmpty()) return null
        val operator = operatorId.trim()
        val v = vehicles.singleOrNull {
            it.mode == mode && (operator.isEmpty() || it.operatorId.equals(operator, true)) &&
                (it.vehicleId.equals(number, true) || it.aliases.any { alias -> alias.equals(number, true) })
        } ?: return null
        return FleetRecord(v.mode, v.operatorId, v.vehicleId, v.model, v.size, v.aliases)
    }

    fun sizeFor(mode: String, model: String, operatorId: String): String {
        val name = model.trim()
        val operator = operatorId.trim()
        return models.filter {
            it.mode == mode && it.name.equals(name, true) &&
                (operator.isEmpty() || it.operatorId.isEmpty() || it.operatorId.equals(operator, true))
        }.map { it.size }.distinct().singleOrNull().orEmpty()
    }
}
