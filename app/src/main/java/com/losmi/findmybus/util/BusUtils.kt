package com.losmi.findmybus.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import com.losmi.findmybus.R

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
