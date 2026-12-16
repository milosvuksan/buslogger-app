package com.losmi.findmybus.model

data class InsightPoint(
    val label: String,
    val value: Int
)

data class InsightsSummary(
    val totalLogs: Int,
    val uniqueBuses: Int,
    val currentStreak: Int,
    val repeatRatePercent: Int,
    val singleBuses: Int,
    val doubleBuses: Int,
    val topLineLabel: String,
    val topLineCount: Int,
    val topModelLabel: String,
    val topModelCount: Int,
    val busiestMonthLabel: String,
    val busiestMonthCount: Int,
    val longestGapDays: Int,
    val topLines: List<InsightPoint>,
    val topModels: List<InsightPoint>,
    val garageRanges: List<InsightPoint>,
    val weekdayActivity: List<InsightPoint>,
    val monthlyActivity: List<InsightPoint>,
    val sizeCounts: List<InsightPoint> = emptyList()
)

data class HomeStats(
    val totalLogs: Int,
    val uniqueBuses: Int,
    val uniqueLines: Int,
    val currentStreak: Int,
    val repeatRatePercent: Int,
    val coveragePercent: Int,
    val busiestMonthLabel: String,
    val busiestMonthCount: Int
)
