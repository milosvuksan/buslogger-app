package com.losmi.findmybus.util

fun sanitizeGarageNumber(garageNo: String): String {
    val sb = StringBuilder()
    for (ch in garageNo) {
        val numericValue = ch.digitToIntOrNull()
        if (numericValue != null) sb.append(numericValue)
    }
    return sb.toString().trim()
}

fun getBusModelFromGarage(garageNo: String): String {
    val garageNum = sanitizeGarageNumber(garageNo).toIntOrNull() ?: return "Unknown"
    return when (garageNum) {
        in 700..899 -> "Neobus"
        in 900..948 -> "Irisbus"
        in 949..990 -> "Ikarbus"
        in 991..997 -> "Feniksbus"
        in 998..1039 -> "Mercedes"
        in 1040..1089 -> "BMC"
        in 1090..1099 -> "Solaris"
        in 1100..1114 -> "Hess"
        in 1115..1132 -> "Solaris"
        in 1133..1140 -> "Ikarbus"
        else -> "Unknown"
    }
}

fun getGarageRange(garageNo: String): String {
    val garageNum = sanitizeGarageNumber(garageNo).toIntOrNull() ?: return "Other"
    return when (garageNum) {
        in 700..799 -> "7xx"
        in 800..899 -> "8xx"
        in 900..999 -> "9xx"
        in 1000..1099 -> "10xx"
        in 1100..1199 -> "11xx"
        else -> "Other"
    }
}

fun extractGarageNumber(display: String): String {
    val marker = "Garage: "
    val startIdx = display.indexOf(marker)
    if (startIdx < 0) return ""
    val endIdx = display.indexOf(" |", startIdx)
    val garageStr = if (endIdx > startIdx) {
        display.substring(startIdx + marker.length, endIdx)
    } else {
        display.substring(startIdx + marker.length)
    }
    return sanitizeGarageNumber(garageStr.trim())
}

fun extractMapUrl(display: String): Pair<String, String?> {
    val marker = " | Map: "
    val idx = display.indexOf(marker)
    return if (idx >= 0) {
        val main = display.substring(0, idx)
        val url = display.substring(idx + marker.length).trim()
        Pair(main, url.ifBlank { null })
    } else {
        Pair(display, null)
    }
}
