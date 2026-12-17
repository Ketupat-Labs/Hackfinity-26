package com.ketupatlabs.perisaikasih

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

object ApiClient {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(45, TimeUnit.SECONDS)
            .build()
    }

    suspend fun analyzeScreen(
        baseUrl: String,
        imageFile: File,
        sourceApp: String,
        language: String,
        deviceId: String = "android_senior_demo",
        useMock: Boolean = false
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cleanBaseUrl = baseUrl.trim().trimEnd('/')
            if (cleanBaseUrl.isEmpty() || !cleanBaseUrl.startsWith("http")) {
                return@withContext Result.failure(
                    IllegalArgumentException("Invalid backend URL: $baseUrl")
                )
            }

            val mediaTypeJpeg = "image/jpeg".toMediaType()
            val requestBody = MultipartBody.Builder()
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
                .build()

            val request = Request.Builder()
                .url("$cleanBaseUrl/analyze")
                .post(requestBody)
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
}
