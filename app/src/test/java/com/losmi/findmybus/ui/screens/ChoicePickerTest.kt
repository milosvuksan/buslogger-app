package com.losmi.findmybus.ui.screens

import com.losmi.findmybus.util.BusSuggestion
import kotlin.test.Test
import kotlin.test.assertEquals

class ChoicePickerTest {
    @Test fun longCollectionNamesAreDistinguishedBySuffixAndScope() {
        val choices = (1..6).map {
            Choice("Уобичајене вожње до станице $it", if (it == 4) "Novi Sad" else "Belgrade")
        }
        assertEquals(listOf(5), choices.matchingIndices("6 voznje"))
        assertEquals(listOf(3), choices.matchingIndices("Станице Novi"))
        assertEquals((0..5).toList(), choices.matchingIndices(""))
    }

    @Test fun searchDoesNotCollapseSimilarSerbianLabelsOrRepeatedVehicleNumbers() {
        val lines = listOf(Choice("860S"), Choice("860Š"))
        assertEquals(listOf(0, 1), lines.matchingIndices("860Ш"))
        val choices = (1..8).map {
            BusSuggestion("П72002", "Yutong U12", "Single", "A1", "", operatorId = "Operator $it").recentChoice()
        }
        assertEquals(listOf(7), choices.matchingIndices("P72002 8 Yutong"))
        assertEquals("П72002 · Operator 8", choices[7].title)
        assertEquals((0..7).toList(), choices.matchingIndices("line A1"))
        assertEquals(emptyList(), choices.matchingIndices("BMC"))
    }
}
