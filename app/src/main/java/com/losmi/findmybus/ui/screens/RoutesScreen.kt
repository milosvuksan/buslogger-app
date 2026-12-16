package com.losmi.findmybus.ui.screens

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.ui.unit.dp
import com.losmi.findmybus.data.*
import com.losmi.findmybus.model.Fleet
import com.losmi.findmybus.ui.components.Pill
import com.losmi.findmybus.ui.components.PillRow
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.tasks.CancellationTokenSource
import com.losmi.findmybus.model.RideStationSelection
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class MapPrefill(val garage: String, val line: String, val title: String, val station: RideStationSelection?,
    val networkId: String = NS, val mode: String = "", val routeId: String = "")

private const val ORIGIN = "https://buslogger.invalid/"
private class MapBridge(private val callback: (JSONObject) -> Unit) {
    @JavascriptInterface fun send(message: String) {
        runCatching { JSONObject(message) }.getOrNull()?.let(callback)
    }
}

// Serve only the bundled map assets. No external page has access to the bridge.
private class MapAssets(private val page: String, private val onReady: () -> Unit) : WebViewClient() {
    private var initialized = false
    private val files = mapOf(page to "text/html", "belgrade/catalog.js" to "application/javascript", "network.css" to "text/css",
        "network.js" to "application/javascript", "catalog.js" to "application/javascript",
        "picker.js" to "application/javascript")

    override fun onPageFinished(view: WebView, url: String) {
        if (url == ORIGIN + page && !initialized) {
            initialized = true
            onReady()
        }
    }

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
        val file = request.url.toString().removePrefix(ORIGIN)
        val mime = files[file] ?: return WebResourceResponse("text/plain", "UTF-8", null)
        val data = try { view.context.assets.open(file) } catch (_: java.io.IOException) { null }
        return WebResourceResponse(mime, "UTF-8", data)
    }
}

@Composable
fun RoutesScreen(modifier: Modifier, onLog: (MapPrefill) -> Unit) {
    val networks = LocalNetworks.current
    val context = LocalContext.current
    val repo = remember { PreferencesRepository(context) }
    var city by remember(networks.enabled) { mutableStateOf(repo.lastRouteCity(networks)) }
    Column(modifier.fillMaxSize()) {
        if (networks.enabled.size > 1) Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            PillRow {
                networks.enabled.forEach { id ->
                    Pill(cityName(id), city == id, { repo.rememberRouteCity(id); city = id })
                }
            }
        }
        key(city) { BusMap(modifier = Modifier.weight(1f), networkId = city, onLog = onLog) }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun BusMap(
    modifier: Modifier,
    picker: StationMapRequest? = null,
    networkId: String = picker?.networkId ?: NS,
    onStation: ((RideStationSelection) -> Unit)? = null,
    onCancel: (() -> Unit)? = null,
    onLog: ((MapPrefill) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentLog by rememberUpdatedState(onLog)
    val currentStation by rememberUpdatedState(onStation)
    val currentCancel by rememberUpdatedState(onCancel)
    val view = remember(context) { try { WebView(context) } catch (_: RuntimeException) { null } }
    var unavailableMap by remember { mutableStateOf(false) }
    if (view == null || unavailableMap) {
        Text(if (picker == null) "Route map unavailable." else "Map unavailable. Choose List to search for a station.", modifier)
        return
    }
    val token = remember { CancellationTokenSource() }
    val locate = rememberStationLocator(precise = picker != null) { location ->
        val reply = JSONObject().put("type", "location")
        if (location != null) reply.put("point", JSONArray().put(location.longitude).put(location.latitude))
        if (!token.token.isCancellationRequested) view.evaluateJavascript("window.receiveBusMap($reply)", null)
    }
    DisposableEffect(view) {
        view.settings.apply {
            javaScriptEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            blockNetworkLoads = true
        }
        val page = if (networkId == BG) "belgrade.html" else "index.html"
        view.webViewClient = MapAssets(page) {
            if (picker != null && !token.token.isCancellationRequested) {
                val payload = JSONObject.quote(picker.payload().toString())
                view.evaluateJavascript("window.receiveBusMap(JSON.parse($payload)); true") { result ->
                    if (!token.token.isCancellationRequested && result != "true") unavailableMap = true
                }
            }
        }
        view.addJavascriptInterface(MapBridge { message ->
            scope.launch {
                if (token.token.isCancellationRequested) return@launch
                when (message.optString("type")) {
                    "locate" -> locate()
                    "station" -> if (picker != null) {
                        val selected = stationFromMap(message.optJSONObject("station")?.toString())
                        if (selected != null && selected.stationId.startsWith("belgrade:") == (networkId == BG)) currentStation?.invoke(selected) else unavailableMap = true
                    }
                    "cancel" -> if (picker != null) currentCancel?.invoke()
                    "log" -> if (picker == null) {
                        if (message.optString("networkId", networkId) != networkId) return@launch
                        val station = stationFromMap(message.optJSONObject("boardingStation")?.toString())
                        if (station != null && station.stationId.startsWith("belgrade:") != (networkId == BG)) return@launch
                        val mode = message.optString("mode").takeIf { it in Fleet.modes }.orEmpty()
                        currentLog?.invoke(MapPrefill(message.optString("garageNumber"), message.optString("lineNumber"),
                            message.optString("lineTitle"), station, networkId, mode, message.optString("routeId")))
                    }
                }
            }
        }, "BusLoggerMap")
        view.loadUrl(ORIGIN + page)
        onDispose {
            token.cancel()
            view.removeJavascriptInterface("BusLoggerMap")
            view.destroy()
        }
    }
    AndroidView(factory = { view }, modifier = modifier.fillMaxSize())
}
