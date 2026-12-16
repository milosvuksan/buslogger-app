package com.losmi.findmybus.cloud

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.sse.SSE
import io.ktor.client.plugins.sse.serverSentEvents
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import kotlinx.coroutines.flow.collect
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

class PocketBaseException(val status: Int, override val message: String) : Exception(message)

interface CloudApi {
    suspend fun register(email: String, password: String, displayName: String = "", logDetail: String = "recommended"): CloudUser
    suspend fun signIn(email: String, password: String): AuthResponse
    suspend fun refresh(token: String): AuthResponse
    suspend fun requestVerification(email: String)
    suspend fun requestPasswordReset(email: String)
    suspend fun sync(token: String, body: SyncRequest): SyncResponse
    suspend fun publicSettings(token: String): JsonObject
    suspend fun savePublicSettings(token: String, settings: PublicSettings): JsonObject
    suspend fun history(token: String, journalId: String, page: Int = 1): HistoryResponse
    suspend fun restore(token: String, versionId: String, deviceId: String)
    suspend fun resolveConflict(token: String, conflictId: String, choice: String, deviceId: String)
    suspend fun watchSyncEvents(token: String, onInvalidated: suspend () -> Unit)
}

class PocketBaseApi(
    baseUrl: String,
    private val http: HttpClient = defaultHttpClient()
) : CloudApi {
    private val root = baseUrl.trimEnd('/')

    override suspend fun register(email: String, password: String, displayName: String, logDetail: String): CloudUser {
        val user = request<CloudUser> {
            http.post("$root/api/collections/users/records") {
                contentType(ContentType.Application.Json)
                setBody(RegisterRequest(email, password, password, displayName, logDetail))
            }
        }
        requestVerification(email)
        return user
    }

    override suspend fun signIn(email: String, password: String): AuthResponse = request {
        http.post("$root/api/collections/users/auth-with-password") {
            contentType(ContentType.Application.Json)
            setBody(PasswordRequest(email, password))
        }
    }

    override suspend fun refresh(token: String): AuthResponse = request {
        http.post("$root/api/collections/users/auth-refresh") { authorized(token) }
    }

    override suspend fun requestVerification(email: String) {
        request<Unit> {
            http.post("$root/api/collections/users/request-verification") {
                contentType(ContentType.Application.Json)
                setBody(EmailRequest(email))
            }
        }
    }

    override suspend fun requestPasswordReset(email: String) {
        request<Unit> {
            http.post("$root/api/collections/users/request-password-reset") {
                contentType(ContentType.Application.Json)
                setBody(EmailRequest(email))
            }
        }
    }

    override suspend fun sync(token: String, body: SyncRequest): SyncResponse = request {
        http.post("$root/api/findmybus/sync") {
            authorized(token)
            contentType(ContentType.Application.Json)
            setBody(body)
        }
    }

    override suspend fun publicSettings(token: String): JsonObject = request {
        http.get("$root/api/findmybus/public/profile") { authorized(token) }
    }

    override suspend fun savePublicSettings(token: String, settings: PublicSettings): JsonObject = request {
        http.patch("$root/api/findmybus/public/profile") {
            authorized(token)
            contentType(ContentType.Application.Json)
            setBody(settings)
        }
    }

    override suspend fun history(token: String, journalId: String, page: Int): HistoryResponse = request {
        http.get("$root/api/findmybus/history/$journalId?page=$page") { authorized(token) }
    }

    override suspend fun restore(token: String, versionId: String, deviceId: String) {
        request<Unit> {
            http.post("$root/api/findmybus/history/$versionId/restore") {
                authorized(token)
                contentType(ContentType.Application.Json)
                setBody(DeviceRequest(deviceId, true))
            }
        }
    }

    override suspend fun resolveConflict(token: String, conflictId: String, choice: String, deviceId: String) {
        request<Unit> {
            http.post("$root/api/findmybus/conflicts/$conflictId/resolve") {
                authorized(token)
                contentType(ContentType.Application.Json)
                setBody(ResolveRequest(choice, deviceId, true))
            }
        }
    }

    /** Realtime is deliberately only an invalidation signal; callers still pull by cursor. */
    override suspend fun watchSyncEvents(token: String, onInvalidated: suspend () -> Unit) {
        http.serverSentEvents("$root/api/realtime") {
            incoming.collect { event ->
                val data = event.data ?: return@collect
                if (event.event == "PB_CONNECT") {
                    val clientId = Json.decodeFromString<RealtimeConnect>(data).clientId
                    request<Unit> {
                        http.post("$root/api/realtime") {
                            authorized(token)
                            contentType(ContentType.Application.Json)
                            setBody(RealtimeSubscriptions(clientId, listOf("sync_events/*")))
                        }
                    }
                    // Pull after subscribing as events may have been missed while disconnected.
                    onInvalidated()
                } else if (event.event != null) {
                    onInvalidated()
                }
            }
        }
    }

    private fun io.ktor.client.request.HttpRequestBuilder.authorized(token: String) {
        header(HttpHeaders.Authorization, token)
    }

    private suspend inline fun <reified T> request(crossinline block: suspend () -> io.ktor.client.statement.HttpResponse): T {
        val response = block()
        if (response.status.value !in 200..299) {
            val error = runCatching { response.body<PocketBaseErrorBody>() }.getOrNull()
            throw PocketBaseException(response.status.value, error?.message ?: "PocketBase request failed (${response.status.value})")
        }
        if (T::class == Unit::class || response.status == HttpStatusCode.NoContent) return Unit as T
        return response.body()
    }

    companion object {
        fun defaultHttpClient() = HttpClient {
            expectSuccess = false
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true; explicitNulls = false })
            }
            install(SSE)
        }
    }
}

@Serializable private data class RegisterRequest(val email: String, val password: String, val passwordConfirm: String, @SerialName("display_name") val displayName: String, val logDetail: String)
@Serializable private data class PasswordRequest(val identity: String, val password: String)
@Serializable private data class EmailRequest(val email: String)
@Serializable private data class DeviceRequest(val deviceId: String, val supportsNetworks: Boolean)
@Serializable private data class ResolveRequest(val choice: String, val deviceId: String, val supportsNetworks: Boolean)
@Serializable private data class RealtimeConnect(val clientId: String)
@Serializable private data class RealtimeSubscriptions(val clientId: String, val subscriptions: List<String>)
