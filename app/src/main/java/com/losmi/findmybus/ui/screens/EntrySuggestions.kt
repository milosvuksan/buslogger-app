package com.losmi.findmybus.ui.screens

import com.losmi.findmybus.model.FleetRecord
import com.losmi.findmybus.transit.FleetCatalog
import com.losmi.findmybus.util.BusSuggestion

internal data class FieldValue(val value: String, val source: String)

/** A manual blank also pins a field. Only an explicit reset returns it to automatic suggestions. */
internal data class EntryOverrides(val model: FieldValue? = null, val size: FieldValue? = null) {
    fun resetModel() = copy(model = null)
    fun resetSize() = copy(size = null)

    fun resolve(
        history: BusSuggestion?,
        record: FleetRecord?,
        catalog: FleetCatalog?,
        mode: String,
        operator: String,
        personal: List<String>
    ): Pair<FieldValue, FieldValue> {
        val resolvedModel = when {
            model != null -> model
            !history?.model.isNullOrBlank() -> FieldValue(history.model, "Logbook")
            mode == "bg_voz" -> FieldValue(
                catalog?.models?.firstOrNull { it.mode == mode }?.name ?: "RVR 412/416", "Rail default"
            )
            record != null -> FieldValue(record.model, "Fleet match")
            else -> FieldValue("", "Unknown")
        }
        val modelSize = catalog?.sizeFor(mode, resolvedModel.value, operator).orEmpty()
        val resolvedSize = when {
            size != null -> size
            model == null && !history?.size.isNullOrBlank() -> FieldValue(history.size, "Logbook")
            modelSize.isNotBlank() -> FieldValue(modelSize, "Fleet catalog")
            model == null && !record?.size.isNullOrBlank() &&
                record.model.equals(resolvedModel.value, true) -> FieldValue(record.size, "Fleet match")
            else -> FieldValue("", "Unknown")
        }
        val isPersonal = personal.any { it.equals(resolvedModel.value.trim(), true) }
        val source = when {
            !isPersonal -> resolvedModel.source
            resolvedModel.source == "Logbook" -> "Logbook · personal model"
            resolvedModel.source == "Saved entry" -> "Saved personal model"
            else -> "Personal model"
        }
        return resolvedModel.copy(source = source) to resolvedSize
    }

    companion object {
        fun saved(model: String, size: String) =
            EntryOverrides(FieldValue(model, "Saved entry"), FieldValue(size, "Saved entry"))
    }
}

internal data class ModelRemoval(val namespace: String, val city: String, val name: String, val index: Int) {
    fun restore(currentNamespace: String, targetCity: String, latest: List<String>): List<String> {
        if (namespace != currentNamespace || city != targetCity || latest.any { it.equals(name, true) }) return latest
        return latest.toMutableList().apply { add(index.coerceIn(0, latest.size), name) }
    }
}
