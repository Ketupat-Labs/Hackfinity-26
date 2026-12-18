package com.ketupatlabs.perisaikasih

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

data class ServerHealth(
    val online: Boolean,
    val aiEnabled: Boolean,
    val activeSessions: Int
)

object ApiClient {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(45, TimeUnit.SECONDS)
            .build()
    }

    suspend fun analyzeScreen(
        baseUrl: String,
        imageFile: File,
        audioFile: File? = null,
        sourceApp: String,
        language: String,
        deviceId: String = "android_senior_demo",
        useMock: Boolean = false
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cleanBaseUrl = normalizeUrl(baseUrl)
                ?: return@withContext Result.failure(
                    IllegalArgumentException("Invalid backend URL: $baseUrl")
                )

            val mediaTypeJpeg = "image/jpeg".toMediaType()
            val bodyBuilder = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart(
                    "image",
                    imageFile.name,
                    imageFile.asRequestBody(mediaTypeJpeg)
                )
                .addFormDataPart("source_app", sourceApp)
                .addFormDataPart("language", language)
                .addFormDataPart("device_id", deviceId)
                .addFormDataPart("use_mock", useMock.toString())

            if (audioFile != null && audioFile.exists() && audioFile.length() > 44) {
                val mediaTypeWav = "audio/wav".toMediaType()
                bodyBuilder.addFormDataPart(
                    "audio",
                    audioFile.name,
                    audioFile.asRequestBody(mediaTypeWav)
                )
            }

            val request = Request.Builder()
                .url("$cleanBaseUrl/analyze")
                .post(bodyBuilder.build())
                .build()

            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IOException("HTTP ${response.code}: ${body.ifBlank { response.message }}")
                    )
                }
                if (body.isBlank()) {
                    return@withContext Result.failure(IOException("Empty response from server"))
                }
                Result.success(body)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Sends already PII-masked text to the backend AI. Fails fast so the caller can fall back on-device. */
    suspend fun analyzeText(
        baseUrl: String,
        text: String,
        sourceApp: String,
        language: String,
        deviceId: String = "android_senior_demo"
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cleanBaseUrl = normalizeUrl(baseUrl)
                ?: return@withContext Result.failure(IllegalArgumentException("Invalid backend URL"))

            val formBody = FormBody.Builder()
                .add("text", text)
                .add("source_app", sourceApp)
                .add("language", language)
                .add("device_id", deviceId)
                .build()

            val request = Request.Builder()
                .url("$cleanBaseUrl/analyze-text")
                .post(formBody)
                .build()

            textClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful || body.isBlank()) {
                    return@withContext Result.failure(IOException("HTTP ${response.code}"))
                }
                Result.success(body)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** AI-generated / deepfake photo check. Fails (instead of returning a canned verdict) when AI is unavailable. */
    suspend fun analyzePhoto(
        baseUrl: String,
        imageFile: File,
        sourceApp: String,
        language: String,
        deviceId: String = "android_senior_demo"
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cleanBaseUrl = normalizeUrl(baseUrl)
                ?: return@withContext Result.failure(IllegalArgumentException("Invalid backend URL"))

            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("image", imageFile.name, imageFile.asRequestBody("image/jpeg".toMediaType()))
                .addFormDataPart("source_app", sourceApp)
                .addFormDataPart("language", language)
                .addFormDataPart("device_id", deviceId)
                .build()

            val request = Request.Builder()
                .url("$cleanBaseUrl/analyze-image")
                .post(body)
                .build()

            photoClient.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful || text.isBlank()) {
                    return@withContext Result.failure(
                        IOException(if (response.code == 503) "AI checker is not configured" else "HTTP ${response.code}")
                    )
                }
                Result.success(text)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private val photoClient: OkHttpClient by lazy {
        client.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(40, TimeUnit.SECONDS)
            .build()
    }

    private val textClient: OkHttpClient by lazy {
        client.newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    suspend fun checkHealth(baseUrl: String): Result<ServerHealth> = withContext(Dispatchers.IO) {
        try {
            val cleanBaseUrl = normalizeUrl(baseUrl)
                ?: return@withContext Result.failure(IllegalArgumentException("Invalid backend URL"))

            val request = Request.Builder()
                .url("$cleanBaseUrl/")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IOException("HTTP ${response.code}"))
                }
                val json = JSONObject(body)
                Result.success(
                    ServerHealth(
                        online = json.optString("status") == "online",
                        aiEnabled = json.optBoolean("ai_enabled", false),
                        activeSessions = json.optInt("active_sessions", 0)
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun resetSession(
        baseUrl: String,
        deviceId: String = "android_senior_demo"
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val cleanBaseUrl = normalizeUrl(baseUrl)
                ?: return@withContext Result.failure(IllegalArgumentException("Invalid backend URL"))

            val formBody = FormBody.Builder()
                .add("device_id", deviceId)
                .build()

            val request = Request.Builder()
                .url("$cleanBaseUrl/reset-session")
                .post(formBody)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IOException("HTTP ${response.code}"))
                }
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun normalizeUrl(baseUrl: String): String? {
        val clean = baseUrl.trim().trimEnd('/')
        return if (clean.isEmpty() || !clean.startsWith("http")) null else clean
    }
}
