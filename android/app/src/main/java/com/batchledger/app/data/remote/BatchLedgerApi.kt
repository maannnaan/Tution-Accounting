package com.batchledger.app.data.remote

import com.batchledger.app.data.prefs.AppSettings
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query
import javax.inject.Inject
import javax.inject.Singleton

interface BatchLedgerApi {
    @POST("api/sync/push")
    suspend fun push(@Body body: SyncPushRequest): SyncPushResponse

    @GET("api/sync/pull")
    suspend fun pull(@Query("since") since: String?, @Query("limit") limit: Int = 500): SyncPullResponse

    @POST("api/sms/send")
    suspend fun sendSms(@Body body: SmsSendRequest): SmsSendResponse

    @POST("api/sms/bulk")
    suspend fun sendBulk(@Body body: SmsBulkRequest): SmsSendResponse
}

class BackendNotConfiguredException :
    IllegalStateException("Cloud backend is not set up. Add the server URL and API key in Settings → Cloud & SMS.")

/**
 * The backend URL and key live in user settings and can change at runtime, so the Retrofit
 * instance is built on demand (and cached per URL+key) on top of one shared OkHttp client.
 */
@Singleton
class ApiProvider @Inject constructor(
    private val baseClient: OkHttpClient,
    private val json: Json,
) {
    @Volatile private var cached: Triple<String, String, BatchLedgerApi>? = null

    fun get(settings: AppSettings, deviceId: String): BatchLedgerApi {
        if (!settings.backendConfigured) throw BackendNotConfiguredException()
        cached?.let { (url, key, api) -> if (url == settings.apiBaseUrl && key == settings.apiKey) return api }
        val client = baseClient.newBuilder()
            .addInterceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder()
                        .header("Authorization", "Bearer ${settings.apiKey}")
                        .header("X-Device-Id", deviceId)
                        .build(),
                )
            }
            .build()
        val api = Retrofit.Builder()
            .baseUrl(settings.apiBaseUrl)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(BatchLedgerApi::class.java)
        cached = Triple(settings.apiBaseUrl, settings.apiKey, api)
        return api
    }
}
