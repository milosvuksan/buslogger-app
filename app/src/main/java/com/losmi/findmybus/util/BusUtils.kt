package com.losmi.findmybus.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import com.losmi.findmybus.R

// ── Garage number helpers ──

fun sanitizeGarageNumber(garageNo: String): String {
    val sb = StringBuilder()
    for (ch in garageNo) {
        val nv = Character.getNumericValue(ch)
        if (nv in 0..9) sb.append(nv)
    }
    return sb.toString().trim()
}

fun getLogoResourceForGarage(garageNo: String): Int {
    val garageNum = sanitizeGarageNumber(garageNo).toIntOrNull() ?: return R.drawable.gspns
    return when (garageNum) {
        in 700..810  -> R.drawable.neobus
        in 811..815  -> R.drawable.volvo
        in 816..899  -> R.drawable.neobus
        in 900..948  -> R.drawable.irisbus
        in 949..990  -> R.drawable.ikarbus
        in 991..997  -> R.drawable.feniksbus
        in 998..1039 -> R.drawable.mercedes
        in 1040..1089 -> R.drawable.bmc
        in 1090..1099 -> R.drawable.solaris
        in 1100..1114 -> R.drawable.hess
        in 1115..1132 -> R.drawable.solaris
        in 1133..1140 -> R.drawable.ikarbus
        else -> R.drawable.gspns
    }
}

@Suppress("UNUSED_PARAMETER")
fun getLogoSizeForGarage(garageNo: String): Int = 48

fun getBusModelFromGarage(garageNo: String): String {
    val garageNum = sanitizeGarageNumber(garageNo).toIntOrNull() ?: return "Unknown"
    return when (garageNum) {
        in 700..899   -> "Neobus"
        in 900..948   -> "Irisbus"
        in 949..990   -> "Ikarbus"
        in 991..997   -> "Feniksbus"
        in 998..1039  -> "Mercedes"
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
        in 700..799  -> "7xx"
        in 800..899  -> "8xx"
        in 900..999  -> "9xx"
        in 1000..1099 -> "10xx"
        in 1100..1199 -> "11xx"
        else -> "Other"
    }
}

// ── Display-string helpers ──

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

fun openMapUrl(context: Context, url: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, url.toUri()).apply {
            setPackage("com.google.android.apps.maps")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        val fallback = Intent(Intent.ACTION_VIEW, url.toUri()).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(fallback)
    }
}

