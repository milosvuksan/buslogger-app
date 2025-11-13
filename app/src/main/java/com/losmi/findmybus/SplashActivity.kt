package com.losmi.findmybus

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import android.graphics.Typeface
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.losmi.findmybus.ui.theme.FindMyBusTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.net.URL
import java.net.HttpURLConnection

class SplashActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            FindMyBusTheme {
                SplashScreen(
                    onDataFetched = { announcementsJson ->
                        // Store data in cache to avoid Binder transaction size limit
                        DataCache.announcementsJson = announcementsJson
                        // Navigate to MainActivity
                        val intent = Intent(this@SplashActivity, MainActivity::class.java)
                        startActivity(intent)
                        finish() // Close splash screen so user can't go back to it
                    }
                )
            }
        }
    }
}

@Composable
fun SplashScreen(onDataFetched: (String) -> Unit) {
    // Use the same Segoe UI font as in MainActivity
    val segoe = FontFamily(Typeface.create("Segoe UI", Typeface.NORMAL))
    var statusMessage by remember { mutableStateOf("Initializing...") }
    var errorOccurred by remember { mutableStateOf(false) }

    // API configuration
    val urlStations = "https://online.nsmart.rs/publicapi/v1/networkextended.php?action=get_cities_extended"
    val urlStationIdsBase = "https://online.nsmart.rs/publicapi/v1/announcement/announcement.php?ibfm=TM00000&station_uids="
    val apiKey = "REDACTED"

    // Start fetching data when the composable is first displayed
    LaunchedEffect(Unit) {
        try {
            // Fetching API data
            statusMessage = "Fetching API..."
            errorOccurred = false

            val headers = mapOf(
                "X-Api-Authentication" to apiKey,
                "Content-Type" to "application/json"
            )

            // Step 1: Request stations
            statusMessage = "Fetching stations..."
            val stationRes = withContext(Dispatchers.IO) {
                httpGetRaw(urlStations, headers)
            }
            val codeStations = stationRes.first
            val bodyStations = stationRes.second

            if (codeStations in 200..299) {
                // Step 2: Parse station IDs
                statusMessage = "Parsing station data..."
                val stationIds = mutableListOf<String>()
                try {
                    val jo = JSONObject(bodyStations)
                    if (jo.has("stations")) {
                        val arr = jo.getJSONArray("stations")
                        for (i in 0 until arr.length()) {
                            val st = arr.optJSONObject(i)
                            if (st != null && st.has("id")) {
                                stationIds.add(st.getString("id"))
                            }
                        }
                    }
                } catch (e: Exception) {
                    statusMessage = "Error parsing stations: ${e.message}"
                    errorOccurred = true
                    return@LaunchedEffect
                }

                if (stationIds.isNotEmpty()) {
                    // Step 3: Request announcements
                    statusMessage = "Fetching bus data..."
                    val allStationIds = stationIds.joinToString(separator = ";")
                    val annRes = withContext(Dispatchers.IO) {
                        val urlAnn = urlStationIdsBase + allStationIds + "&action=get_all_trips"
                        try {
                            httpGetRaw(urlAnn, headers)
                        } catch (e: Exception) {
                            Pair(-1, "Error: ${e.message ?: "Unknown error"}")
                        }
                    }
                    val codeAnn = annRes.first
                    val bodyAnn = annRes.second
                    Log.d("SplashScreen", "bodyAnn: $bodyAnn")
                    if (codeAnn in 200..299) {
                        statusMessage = "Data loaded successfully!"
                        errorOccurred = false
                        // Small delay to show success message
                        kotlinx.coroutines.delay(1000)
                        onDataFetched(bodyAnn)
                    } else {
                        statusMessage = "Failed to fetch bus data (Error: $codeAnn)\n${bodyAnn}"
                        errorOccurred = true
                    }
                } else {
                    statusMessage = "No stations found"
                    errorOccurred = true
                }
            } else {
                statusMessage = "Failed to fetch stations (Error: $codeStations)"
                errorOccurred = true
            }
        } catch (_: UnknownHostException) {
            statusMessage = "Network error: Unable to connect. Check your internet connection."
            errorOccurred = true
        } catch (_: SocketTimeoutException) {
            statusMessage = "Connection timeout. Please try again."
            errorOccurred = true
        } catch (e: Exception) {
            statusMessage = "Error: ${e.message ?: "Unknown error"}"
            errorOccurred = true
        }
    }

    // Splash screen UI
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F0F1A)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // App Title
            Text(
                text = "Find My Bus",
                color = Color.White,
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontWeight = FontWeight.Bold
                ),
                modifier = Modifier.padding(bottom = 32.dp)
            )

            // Loading animation
            if (!errorOccurred) {
                CircularProgressIndicator(
                    color = Color(0xFF4169E1),
                    modifier = Modifier.size(64.dp),
                    strokeWidth = 4.dp
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Status message - "Fetching API" comment
            Text(
                text = statusMessage,
                color = if (errorOccurred) Color(0xFFFF6B6B) else Color.White,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 32.dp)
            )

            // If error occurred, show retry option
            if (errorOccurred) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Tap to retry or continue without data",
                    color = Color.Gray,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 32.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))
                androidx.compose.material3.Button(
                    onClick = { onDataFetched("") },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF4169E1)
                    )
                ) {
                    Text("Continue", color = Color.White)
                }
            }
        }

        // Footer with Lošmi (left) and a full-width blue bar below it
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomStart)
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = "Created by",
                color = Color.White,
                modifier = Modifier.padding(start = 24.dp),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 12.sp,
                    fontFamily = segoe,
                    fontWeight = FontWeight.Normal
                )
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Lošmi Technologies",
                color = Color.White,
                modifier = Modifier.padding(start = 24.dp),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    fontFamily = segoe
                )
            )
            Spacer(modifier = Modifier.height(5.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .background(Color(0xFF4169E1))
            )
        }
    }
}

fun httpGetRaw(urlStr: String, headers: Map<String, String> = emptyMap()): Pair<Int, String> {
    val url = URL(urlStr)
    val conn = url.openConnection() as HttpURLConnection
    try {
        conn.requestMethod = "GET"
        conn.connectTimeout = 40000 // Increased timeout
        conn.readTimeout = 40000 // Increased timeout
        conn.setRequestProperty("Connection", "close")

        // Set DNS cache to a reasonable time
        System.setProperty("networkaddress.cache.ttl", "60")
        System.setProperty("networkaddress.cache.negative.ttl", "10")

        for ((k, v) in headers) conn.setRequestProperty(k, v)

        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
        return Pair(code, text)
    } finally {
        conn.disconnect()
    }
}
