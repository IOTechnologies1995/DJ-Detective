package com.example.audio

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "AudioPreviewPlayer"

data class PlaybackState(
    val activeTrackId: String? = null,
    val isBuffering: Boolean = false,
    val isPlaying: Boolean = false,
    val errorMessage: String? = null
)

class AudioPreviewPlayer {
    private var mediaPlayer: MediaPlayer? = null

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    fun togglePlay(trackId: String, previewUrl: String) {
        val current = _playbackState.value
        if (current.activeTrackId == trackId && (current.isPlaying || current.isBuffering)) {
            stop()
            return
        }

        stop()
        _playbackState.value = PlaybackState(
            activeTrackId = trackId,
            isBuffering = true,
            isPlaying = false
        )

        try {
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                setDataSource(previewUrl)
                setOnPreparedListener { mp ->
                    mp.start()
                    _playbackState.value = PlaybackState(
                        activeTrackId = trackId,
                        isBuffering = false,
                        isPlaying = true
                    )
                }
                setOnCompletionListener {
                    stop()
                }
                setOnErrorListener { _, what, extra ->
                    Log.e(TAG, "MediaPlayer error what=$what extra=$extra")
                    stopWithError("Audio preview could not be played.")
                    true
                }
                prepareAsync()
            }
            mediaPlayer = player
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start audio preview", e)
            stopWithError("Audio preview unavailable on this device.")
        }
    }

    fun stop() {
        try {
            mediaPlayer?.let { player ->
                if (player.isPlaying) {
                    player.stop()
                }
                player.reset()
                player.release()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error releasing MediaPlayer", e)
        } finally {
            mediaPlayer = null
            _playbackState.value = PlaybackState()
        }
    }

    private fun stopWithError(message: String) {
        stop()
        _playbackState.value = PlaybackState(errorMessage = message)
    }

    fun clearError() {
        _playbackState.value = _playbackState.value.copy(errorMessage = null)
    }
}
