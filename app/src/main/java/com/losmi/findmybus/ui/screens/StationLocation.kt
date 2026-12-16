package com.losmi.findmybus.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource

private fun Context.hasLocation(permission: String) =
    checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

/** One foreground fix per request. Leaving the editor or map cancels a pending fix. */
@SuppressLint("MissingPermission")
@Composable
internal fun rememberStationLocator(precise: Boolean, onResult: (Location?) -> Unit): () -> Unit {
    val context = LocalContext.current
    val callback by rememberUpdatedState(onResult)
    val token = remember { CancellationTokenSource() }
    DisposableEffect(token) { onDispose { token.cancel() } }

    fun locate() {
        if (token.token.isCancellationRequested) return
        if (!context.hasLocation(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            callback(null)
            return
        }
        try {
            val fine = precise && context.hasLocation(Manifest.permission.ACCESS_FINE_LOCATION)
            val request = CurrentLocationRequest.Builder()
                .setPriority(if (fine) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY)
                .setMaxUpdateAgeMillis(0)
                .setDurationMillis(12_000)
                .build()
            LocationServices.getFusedLocationProviderClient(context)
                .getCurrentLocation(request, token.token)
                .addOnCompleteListener { result ->
                    if (!token.token.isCancellationRequested) callback(if (result.isSuccessful) result.result else null)
                }
        } catch (_: SecurityException) {
            callback(null)
        }
    }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { locate() }
    return {
        if (context.hasLocation(Manifest.permission.ACCESS_COARSE_LOCATION)) locate()
        else permissions.launch(
            if (precise) arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
            else arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION)
        )
    }
}
