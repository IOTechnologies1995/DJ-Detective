package com.example.audio

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import java.io.File

private const val TAG = "AudioClipRecorder"

class AudioClipRecorder(private val context: Context) {

    private var mediaRecorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var recordingStartMs: Long = 0L

    fun startRecording(): Boolean {
        stopAndDiscard()
        return try {
            val file = File(context.cacheDir, "dj_detective_mic_${System.currentTimeMillis()}.m4a")
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            recorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(44100)
                setAudioEncodingBitRate(96000)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            mediaRecorder = recorder
            outputFile = file
            recordingStartMs = System.currentTimeMillis()
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start microphone recording", e)
            stopAndDiscard()
            false
        }
    }

    /**
     * Returns normalized amplitude in [0f, 1f] for live UI level metering.
     */
    fun sampleAmplitude(): Float {
        return try {
            val amp = mediaRecorder?.maxAmplitude ?: 0
            (amp / 32767f).coerceIn(0f, 1f)
        } catch (_: Exception) {
            0f
        }
    }

    fun elapsedMillis(): Long {
        return if (recordingStartMs > 0L) System.currentTimeMillis() - recordingStartMs else 0L
    }

    fun stopAndReadBytes(): ByteArray? {
        val file = outputFile
        val recorder = mediaRecorder
        mediaRecorder = null
        outputFile = null
        recordingStartMs = 0L

        return try {
            recorder?.apply {
                try {
                    stop()
                } catch (e: Exception) {
                    Log.w(TAG, "MediaRecorder stop warning", e)
                }
                reset()
                release()
            }
            if (file != null && file.exists() && file.length() > 0L) {
                file.readBytes()
            } else {
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to read recorded audio bytes", e)
            null
        } finally {
            file?.delete()
        }
    }

    fun stopAndDiscard() {
        val file = outputFile
        val recorder = mediaRecorder
        mediaRecorder = null
        outputFile = null
        recordingStartMs = 0L

        try {
            recorder?.apply {
                try {
                    stop()
                } catch (_: Exception) {
                }
                reset()
                release()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error discarding MediaRecorder", e)
        } finally {
            file?.delete()
        }
    }
}
