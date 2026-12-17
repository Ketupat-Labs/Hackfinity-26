package com.ketupatlabs.perisaikasih

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Captures a short 16kHz mono WAV clip for multimodal deepfake analysis.
 * Uses Android 10+ AudioPlaybackCapture first (capturing voice notes / video playback),
 * and falls back to the microphone when playback capture is unavailable or silent.
 */
object AudioClipRecorder {

    private const val TAG = "AudioClipRecorder"
    private const val SAMPLE_RATE_HZ = 16_000
    private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
    private const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
    private const val PLAYBACK_DURATION_MS = 2800L
    private const val MIC_FALLBACK_DURATION_MS = 2400L
    private const val SILENCE_PEAK_THRESHOLD = 120

    suspend fun recordSnippet(
        context: Context,
        mediaProjection: MediaProjection?,
        cacheDir: File
    ): File? = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "RECORD_AUDIO permission not granted; skipping audio capture")
            return@withContext null
        }

        var pcmBytes: ByteArray? = null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && mediaProjection != null) {
            pcmBytes = captureFromPlayback(mediaProjection, PLAYBACK_DURATION_MS)
            if (pcmBytes != null && peakAmplitude(pcmBytes) < SILENCE_PEAK_THRESHOLD) {
                Log.d(TAG, "Playback capture silent; falling back to microphone")
                val micBytes = captureFromMic(MIC_FALLBACK_DURATION_MS)
                if (micBytes != null && peakAmplitude(micBytes) >= SILENCE_PEAK_THRESHOLD) {
                    pcmBytes = micBytes
                }
            }
        }

        if (pcmBytes == null) {
            pcmBytes = captureFromMic(PLAYBACK_DURATION_MS)
        }

        if (pcmBytes == null || pcmBytes.isEmpty()) {
            return@withContext null
        }

        val outFile = File(cacheDir, "audio_capture_${System.currentTimeMillis()}.wav")
        writeWavFile(outFile, pcmBytes, SAMPLE_RATE_HZ, channels = 1, bitsPerSample = 16)
        outFile
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    @SuppressLint("MissingPermission")
    private fun captureFromPlayback(
        mediaProjection: MediaProjection,
        durationMs: Long
    ): ByteArray? {
        return try {
            val config = AudioPlaybackCaptureConfiguration.Builder(mediaProjection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()

            val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE_HZ, CHANNEL_CONFIG, AUDIO_FORMAT)
                .coerceAtLeast(SAMPLE_RATE_HZ)

            val record = AudioRecord.Builder()
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AUDIO_FORMAT)
                        .setSampleRate(SAMPLE_RATE_HZ)
                        .setChannelMask(CHANNEL_CONFIG)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setAudioPlaybackCaptureConfig(config)
                .build()

            readAudioRecord(record, durationMs, minBuf)
        } catch (e: Exception) {
            Log.w(TAG, "Playback capture unavailable: ${e.message}")
            null
        }
    }

    @SuppressLint("MissingPermission")
    private fun captureFromMic(durationMs: Long): ByteArray? {
        return try {
            val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE_HZ, CHANNEL_CONFIG, AUDIO_FORMAT)
                .coerceAtLeast(SAMPLE_RATE_HZ)

            val record = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE_HZ,
                CHANNEL_CONFIG,
                AUDIO_FORMAT,
                minBuf * 2
            )
            readAudioRecord(record, durationMs, minBuf)
        } catch (e: Exception) {
            Log.w(TAG, "Mic capture unavailable: ${e.message}")
            null
        }
    }

    private fun readAudioRecord(record: AudioRecord, durationMs: Long, chunkSize: Int): ByteArray? {
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return null
        }

        val targetBytes = ((SAMPLE_RATE_HZ * 2L * durationMs) / 1000L).toInt()
        val out = ByteArrayOutputStream(targetBytes)
        val buffer = ByteArray(chunkSize)

        return try {
            record.startRecording()
            val deadline = System.currentTimeMillis() + durationMs + 350L
            while (out.size() < targetBytes && System.currentTimeMillis() < deadline) {
                val read = record.read(buffer, 0, minOf(buffer.size, targetBytes - out.size()))
                if (read > 0) {
                    out.write(buffer, 0, read)
                } else if (read < 0) {
                    break
                }
            }
            out.toByteArray()
        } catch (e: Exception) {
            Log.w(TAG, "Failed reading audio stream: ${e.message}")
            null
        } finally {
            try {
                if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    record.stop()
                }
            } catch (_: Exception) {
            }
            record.release()
        }
    }

    private fun peakAmplitude(pcmBytes: ByteArray): Int {
        var peak = 0
        var i = 0
        while (i + 1 < pcmBytes.size) {
            val sample = ((pcmBytes[i + 1].toInt() shl 8) or (pcmBytes[i].toInt() and 0xFF)).toShort()
            val mag = abs(sample.toInt())
            if (mag > peak) peak = mag
            i += 2
        }
        return peak
    }

    private fun writeWavFile(
        file: File,
        pcmData: ByteArray,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ) {
        val byteRate = sampleRate * channels * (bitsPerSample / 8)
        val blockAlign = channels * (bitsPerSample / 8)
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + pcmData.size)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM subchunk size
            putShort(1.toShort()) // PCM format
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign.toShort())
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcmData.size)
        }.array()

        FileOutputStream(file).use { fos ->
            fos.write(header)
            fos.write(pcmData)
            fos.flush()
        }
    }
}
