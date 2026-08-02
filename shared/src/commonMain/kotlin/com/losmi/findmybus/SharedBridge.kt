package com.losmi.findmybus

import com.losmi.findmybus.model.HomeStats
import com.losmi.findmybus.model.InsightsSummary
import com.losmi.findmybus.model.Journal
import com.losmi.findmybus.util.JournalCodec
import com.losmi.findmybus.util.buildHomeStats
import com.losmi.findmybus.util.buildInsightsSummary

object SharedBridge {
    fun decodeJournals(json: String): List<Journal> = JournalCodec.decodeJournals(json)

    fun encodeJournals(journals: List<Journal>): String = JournalCodec.encodeJournals(journals)

    fun homeStats(journals: List<Journal>): HomeStats = buildHomeStats(journals.flatMap { it.entries })

    fun insights(journals: List<Journal>): InsightsSummary = buildInsightsSummary(journals.flatMap { it.entries })
}
