package com.example.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioClipRecorder
import com.example.audio.AudioPreviewPlayer
import com.example.audio.PlaybackState
import com.example.data.local.DjDetectiveDatabase
import com.example.data.model.BookmarkedSong
import com.example.data.model.CuratorBundle
import com.example.data.model.InvestigatingStage
import com.example.data.model.InvestigationResult
import com.example.data.model.RecommendedTrack
import com.example.data.model.SongMatch
import com.example.data.repository.SongDetectiveRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "DetectiveViewModel"
private const val MAX_RECORDING_MS = 15_000L
private const val MIN_RECORDING_MS = 1_500L

sealed interface DetectiveUiState {
    data object Idle : DetectiveUiState
    data class Investigating(val stage: InvestigatingStage) : DetectiveUiState
    data class Success(val result: InvestigationResult) : DetectiveUiState
    data class Error(val message: String) : DetectiveUiState
}

sealed interface RecommendationUiState {
    data object Idle : RecommendationUiState
    data class Loading(val forSongTitle: String) : RecommendationUiState
    data class Success(
        val basedOnMatchId: String,
        val basedOnTitle: String,
        val recommendations: List<RecommendedTrack>
    ) : RecommendationUiState
    data class Error(val basedOnMatch: SongMatch, val message: String) : RecommendationUiState
}

sealed interface MicRecordingState {
    data object Idle : MicRecordingState
    data class Recording(
        val elapsedSeconds: Int,
        val maxSeconds: Int = 15,
        val amplitude: Float = 0f
    ) : MicRecordingState
}

sealed interface CuratorUiState {
    data object Empty : CuratorUiState
    data object Loading : CuratorUiState
    data class Ready(val bundle: CuratorBundle) : CuratorUiState
    data class Error(val message: String) : CuratorUiState
}

class DetectiveViewModel(application: Application) : AndroidViewModel(application) {

    private val database = DjDetectiveDatabase.getInstance(application)
    private val repository = SongDetectiveRepository(
        caseHistoryDao = database.caseHistoryDao(),
        bookmarkedSongDao = database.bookmarkedSongDao()
    )
    private val audioPlayer = AudioPreviewPlayer()
    private val audioRecorder = AudioClipRecorder(application)

    private val _lyricsQuery = MutableStateFlow("")
    val lyricsQuery: StateFlow<String> = _lyricsQuery.asStateFlow()

    private val _uiState = MutableStateFlow<DetectiveUiState>(DetectiveUiState.Idle)
    val uiState: StateFlow<DetectiveUiState> = _uiState.asStateFlow()

    private val _recommendationState = MutableStateFlow<RecommendationUiState>(RecommendationUiState.Idle)
    val recommendationState: StateFlow<RecommendationUiState> = _recommendationState.asStateFlow()

    private val _micState = MutableStateFlow<MicRecordingState>(MicRecordingState.Idle)
    val micState: StateFlow<MicRecordingState> = _micState.asStateFlow()

    private val _curatorState = MutableStateFlow<CuratorUiState>(CuratorUiState.Empty)
    val curatorState: StateFlow<CuratorUiState> = _curatorState.asStateFlow()

    private val _isDarkConsole = MutableStateFlow(true)
    val isDarkConsole: StateFlow<Boolean> = _isDarkConsole.asStateFlow()

    val playbackState: StateFlow<PlaybackState> = audioPlayer.playbackState

    val caseHistory: StateFlow<List<InvestigationResult>> = repository.observeCaseHistory()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val bookmarkedSongs: StateFlow<List<BookmarkedSong>> = repository.observeBookmarkedSongs()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    private var activeSearchJob: Job? = null
    private var activeRecommendationJob: Job? = null
    private var activeRecordingJob: Job? = null
    private var activeCuratorJob: Job? = null

    private val rejectedSongsForCurrentQuery = mutableSetOf<String>()
    private var lastAudioBytes: ByteArray? = null
    private var lastCuratedSignature: String? = null

    init {
        viewModelScope.launch {
            bookmarkedSongs.collectLatest { bookmarks ->
                if (bookmarks.isEmpty()) {
                    lastCuratedSignature = null
                    activeCuratorJob?.cancel()
                    _curatorState.value = CuratorUiState.Empty
                } else {
                    val signature = bookmarks.joinToString("|") { it.songKey }
                    if (signature != lastCuratedSignature) {
                        fetchCuratorBundle(bookmarks, signature)
                    }
                }
            }
        }
    }

    fun onLyricsChanged(newLyrics: String) {
        if (_lyricsQuery.value.trim() != newLyrics.trim()) {
            rejectedSongsForCurrentQuery.clear()
            lastAudioBytes = null
        }
        _lyricsQuery.value = newLyrics
    }

    fun clearLyrics() {
        _lyricsQuery.value = ""
        rejectedSongsForCurrentQuery.clear()
        lastAudioBytes = null
        activeRecommendationJob?.cancel()
        _recommendationState.value = RecommendationUiState.Idle
        if (_uiState.value is DetectiveUiState.Error) {
            _uiState.value = DetectiveUiState.Idle
        }
    }

    fun toggleTheme() {
        _isDarkConsole.value = !_isDarkConsole.value
    }

    fun investigateLyrics(overrideQuery: String? = null) {
        val query = (overrideQuery ?: _lyricsQuery.value).trim()
        if (overrideQuery != null) {
            if (_lyricsQuery.value.trim() != overrideQuery.trim()) {
                rejectedSongsForCurrentQuery.clear()
            }
            _lyricsQuery.value = overrideQuery
        }
        if (query.isBlank()) {
            _uiState.value = DetectiveUiState.Error("Enter at least a few words of lyrics to investigate.")
            return
        }

        lastAudioBytes = null
        rejectedSongsForCurrentQuery.clear()
        runLyricInvestigation(query = query, excludedSongs = emptyList())
    }

    fun retryAnalysisForMisidentified() {
        val current = _uiState.value
        if (current is DetectiveUiState.Success) {
            current.result.matches.forEach { match ->
                rejectedSongsForCurrentQuery.add("${match.title} by ${match.artist}")
            }
        }

        val audioClip = lastAudioBytes
        if (audioClip != null) {
            runAudioInvestigation(
                audioBytes = audioClip,
                excludedSongs = rejectedSongsForCurrentQuery.toList()
            )
            return
        }

        val query = _lyricsQuery.value.trim()
        if (query.isBlank()) return
        runLyricInvestigation(
            query = query,
            excludedSongs = rejectedSongsForCurrentQuery.toList()
        )
    }

    fun retryAfterError() {
        val audioClip = lastAudioBytes
        if (audioClip != null) {
            runAudioInvestigation(
                audioBytes = audioClip,
                excludedSongs = rejectedSongsForCurrentQuery.toList()
            )
            return
        }
        val query = _lyricsQuery.value.trim()
        if (query.isBlank()) {
            _uiState.value = DetectiveUiState.Error("Enter at least a few words of lyrics to investigate.")
            return
        }
        runLyricInvestigation(
            query = query,
            excludedSongs = rejectedSongsForCurrentQuery.toList()
        )
    }

    fun startMicListening() {
        if (_micState.value is MicRecordingState.Recording) return
        audioPlayer.stop()
        activeSearchJob?.cancel()

        val started = audioRecorder.startRecording()
        if (!started) {
            _uiState.value = DetectiveUiState.Error(
                "Could not access the device microphone. Check that no other app is using it."
            )
            return
        }

        _micState.value = MicRecordingState.Recording(elapsedSeconds = 0)
        activeRecordingJob?.cancel()
        activeRecordingJob = viewModelScope.launch {
            while (isActive) {
                delay(100L)
                val elapsed = audioRecorder.elapsedMillis()
                val amp = audioRecorder.sampleAmplitude()
                _micState.value = MicRecordingState.Recording(
                    elapsedSeconds = (elapsed / 1000L).toInt().coerceAtMost(15),
                    maxSeconds = 15,
                    amplitude = amp
                )
                if (elapsed >= MAX_RECORDING_MS) {
                    stopMicAndIdentify()
                    break
                }
            }
        }
    }

    fun stopMicAndIdentify() {
        val elapsed = audioRecorder.elapsedMillis()
        activeRecordingJob?.cancel()
        activeRecordingJob = null

        if (elapsed < MIN_RECORDING_MS) {
            audioRecorder.stopAndDiscard()
            _micState.value = MicRecordingState.Idle
            _uiState.value = DetectiveUiState.Error(
                "Capture at least 2 seconds of audio so DJ Detective can analyze it."
            )
            return
        }

        _micState.value = MicRecordingState.Idle
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                audioRecorder.stopAndReadBytes()
            }
            if (bytes == null || bytes.isEmpty()) {
                _uiState.value = DetectiveUiState.Error("Recorded audio clip was empty. Please try again.")
                return@launch
            }
            rejectedSongsForCurrentQuery.clear()
            lastAudioBytes = bytes
            runAudioInvestigation(audioBytes = bytes, excludedSongs = emptyList())
        }
    }

    fun cancelMicListening() {
        activeRecordingJob?.cancel()
        activeRecordingJob = null
        audioRecorder.stopAndDiscard()
        _micState.value = MicRecordingState.Idle
    }

    private fun runLyricInvestigation(query: String, excludedSongs: List<String>) {
        audioPlayer.stop()
        activeSearchJob?.cancel()
        activeRecommendationJob?.cancel()
        _recommendationState.value = RecommendationUiState.Idle

        activeSearchJob = viewModelScope.launch {
            _uiState.value = DetectiveUiState.Investigating(InvestigatingStage.SCANNING_LYRICS_DB)
            try {
                val result = repository.investigateLyrics(
                    rawLyrics = query,
                    excludedSongs = excludedSongs
                ) { stage ->
                    _uiState.value = DetectiveUiState.Investigating(stage)
                }
                if (result.matches.isEmpty()) {
                    _uiState.value = DetectiveUiState.Error(
                        if (excludedSongs.isNotEmpty()) {
                            "No other matching songs found beyond the rejected guesses. Try adding another lyric line."
                        } else {
                            "No confident song match found for those lyrics. Try adding a few more words or checking the spelling."
                        }
                    )
                } else {
                    _uiState.value = DetectiveUiState.Success(result)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Lyric investigation failed", e)
                _uiState.value = DetectiveUiState.Error(
                    e.localizedMessage ?: "Failed to complete internet lyric search."
                )
            }
        }
    }

    private fun runAudioInvestigation(audioBytes: ByteArray, excludedSongs: List<String>) {
        audioPlayer.stop()
        activeSearchJob?.cancel()
        activeRecommendationJob?.cancel()
        _recommendationState.value = RecommendationUiState.Idle

        activeSearchJob = viewModelScope.launch {
            _uiState.value = DetectiveUiState.Investigating(InvestigatingStage.ANALYZING_AUDIO_AI)
            try {
                val result = repository.investigateAudio(
                    audioBytes = audioBytes,
                    excludedSongs = excludedSongs
                ) { stage ->
                    _uiState.value = DetectiveUiState.Investigating(stage)
                }
                if (result.matches.isEmpty()) {
                    _uiState.value = DetectiveUiState.Error(
                        "Could not confidently match that audio clip. Try holding the mic closer or typing a few lyrics."
                    )
                } else {
                    _uiState.value = DetectiveUiState.Success(result)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Audio investigation failed", e)
                _uiState.value = DetectiveUiState.Error(
                    e.localizedMessage ?: "Failed to analyze microphone audio."
                )
            }
        }
    }

    fun confirmSongMatch(match: SongMatch) {
        val current = _uiState.value
        if (current is DetectiveUiState.Success) {
            _uiState.value = DetectiveUiState.Success(
                current.result.copy(confirmedMatchId = match.id)
            )
        }
        loadRecommendations(match)
    }

    fun retryRecommendations() {
        val currentRec = _recommendationState.value
        if (currentRec is RecommendationUiState.Error) {
            loadRecommendations(currentRec.basedOnMatch)
        }
    }

    private fun loadRecommendations(match: SongMatch) {
        activeRecommendationJob?.cancel()
        activeRecommendationJob = viewModelScope.launch {
            _recommendationState.value = RecommendationUiState.Loading(match.title)
            try {
                val recommendations = repository.fetchRecommendations(match)
                if (recommendations.isEmpty()) {
                    _recommendationState.value = RecommendationUiState.Error(
                        basedOnMatch = match,
                        message = "Could not curate recommendations for ${match.title}."
                    )
                } else {
                    _recommendationState.value = RecommendationUiState.Success(
                        basedOnMatchId = match.id,
                        basedOnTitle = match.title,
                        recommendations = recommendations
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load recommendations", e)
                _recommendationState.value = RecommendationUiState.Error(
                    basedOnMatch = match,
                    message = e.localizedMessage ?: "Failed to load recommendations."
                )
            }
        }
    }

    fun toggleBookmarkSong(match: SongMatch) {
        viewModelScope.launch {
            val key = SongDetectiveRepository.canonicalSongKey(match.title, match.artist)
            val alreadyBookmarked = bookmarkedSongs.value.any { it.songKey == key }
            if (alreadyBookmarked) {
                repository.removeBookmark(key)
            } else {
                repository.bookmarkSong(match)
            }
        }
    }

    fun toggleBookmarkRecommended(track: RecommendedTrack) {
        viewModelScope.launch {
            val key = SongDetectiveRepository.canonicalSongKey(track.title, track.artist)
            val alreadyBookmarked = bookmarkedSongs.value.any { it.songKey == key }
            if (alreadyBookmarked) {
                repository.removeBookmark(key)
            } else {
                repository.bookmarkRecommendedTrack(track)
            }
        }
    }

    fun removeBookmark(songKey: String) {
        viewModelScope.launch {
            repository.removeBookmark(songKey)
        }
    }

    fun refreshCuratorSuggestions() {
        val currentBookmarks = bookmarkedSongs.value
        if (currentBookmarks.isEmpty()) {
            _curatorState.value = CuratorUiState.Empty
            return
        }
        val signature = currentBookmarks.joinToString("|") { it.songKey }
        fetchCuratorBundle(currentBookmarks, signature)
    }

    private fun fetchCuratorBundle(bookmarks: List<BookmarkedSong>, signature: String) {
        activeCuratorJob?.cancel()
        activeCuratorJob = viewModelScope.launch {
            _curatorState.value = CuratorUiState.Loading
            try {
                val bundle = repository.curateFromBookmarks(bookmarks)
                lastCuratedSignature = signature
                _curatorState.value = CuratorUiState.Ready(bundle)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Curator failed", e)
                _curatorState.value = CuratorUiState.Error(
                    e.localizedMessage ?: "Failed to curate recommendations from your bookmarks."
                )
            }
        }
    }

    fun isSongBookmarked(title: String, artist: String): Boolean {
        val key = SongDetectiveRepository.canonicalSongKey(title, artist)
        return bookmarkedSongs.value.any { it.songKey == key }
    }

    fun openSavedCase(result: InvestigationResult) {
        audioPlayer.stop()
        rejectedSongsForCurrentQuery.clear()
        lastAudioBytes = null
        activeRecommendationJob?.cancel()
        _recommendationState.value = RecommendationUiState.Idle
        _lyricsQuery.value = result.queryLyrics
        _uiState.value = DetectiveUiState.Success(result)
    }

    fun togglePinCase(caseId: Long, currentlyPinned: Boolean) {
        viewModelScope.launch {
            val newPinned = !currentlyPinned
            repository.togglePin(caseId, newPinned)
            val current = _uiState.value
            if (current is DetectiveUiState.Success && current.result.id == caseId) {
                _uiState.value = DetectiveUiState.Success(current.result.copy(isPinned = newPinned))
            }
            if (newPinned) {
                val match = caseHistory.value.firstOrNull { it.id == caseId }?.matches?.firstOrNull()
                if (match != null) {
                    repository.bookmarkSong(match)
                }
            }
        }
    }

    fun deleteCase(caseId: Long) {
        viewModelScope.launch {
            repository.deleteCase(caseId)
        }
    }

    fun clearUnpinnedCases() {
        viewModelScope.launch {
            repository.clearUnpinnedCases()
        }
    }

    fun togglePreview(trackId: String, previewUrl: String) {
        audioPlayer.togglePlay(trackId, previewUrl)
    }

    fun stopPreview() {
        audioPlayer.stop()
    }

    fun clearPlaybackError() {
        audioPlayer.clearError()
    }

    override fun onCleared() {
        super.onCleared()
        audioPlayer.stop()
        audioRecorder.stopAndDiscard()
    }
}
