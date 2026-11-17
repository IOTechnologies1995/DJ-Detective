package com.example.data.model

import com.squareup.moshi.JsonClass

enum class MatchConfidence {
    HIGH,
    MEDIUM,
    POSSIBLE
}

enum class InvestigatingStage {
    SCANNING_LYRICS_DB,
    ANALYZING_CLUES_AI,
    ANALYZING_AUDIO_AI,
    VERIFYING_CATALOG,
    FETCHING_STREAMING_LINKS
}

@JsonClass(generateAdapter = true)
data class StreamingServiceLink(
    val platformKey: String,
    val displayName: String,
    val url: String,
    val nativeAppUri: String? = null,
    val isVerifiedDirectLink: Boolean = true
)

@JsonClass(generateAdapter = true)
data class SongMatch(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val releaseYear: String,
    val genre: String,
    val matchedLyricLine: String,
    val matchExplanation: String,
    val confidence: MatchConfidence,
    val artworkUrl: String? = null,
    val previewUrl: String? = null,
    val fullLyricsSnippet: String? = null,
    val songlinkPageUrl: String? = null,
    val streamingServices: List<StreamingServiceLink> = emptyList()
)

@JsonClass(generateAdapter = true)
data class RecommendedTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val releaseYear: String,
    val vibeTag: String,
    val reason: String,
    val artworkUrl: String? = null,
    val previewUrl: String? = null,
    val spotifyUrl: String,
    val spotifyNativeUri: String? = null,
    val isSpotifyDirectLink: Boolean = false,
    val appleMusicUrl: String? = null
)

@JsonClass(generateAdapter = true)
data class BookmarkedSong(
    val songKey: String,
    val title: String,
    val artist: String,
    val album: String,
    val releaseYear: String,
    val genre: String,
    val artworkUrl: String? = null,
    val previewUrl: String? = null,
    val spotifyUrl: String? = null,
    val appleMusicUrl: String? = null,
    val bookmarkedAtMillis: Long
)

@JsonClass(generateAdapter = true)
data class RecommendedArtist(
    val name: String,
    val genreTag: String,
    val reason: String,
    val signatureTrack: String,
    val spotifyUrl: String,
    val spotifyNativeUri: String
)

@JsonClass(generateAdapter = true)
data class CuratorBundle(
    val tasteSummary: String,
    val similarSongs: List<RecommendedTrack>,
    val similarArtists: List<RecommendedArtist>
)

@JsonClass(generateAdapter = true)
data class InvestigationResult(
    val id: Long = 0L,
    val queryLyrics: String,
    val searchedAtMillis: Long,
    val matches: List<SongMatch>,
    val webSourcesChecked: List<String>,
    val isPinned: Boolean = false,
    val confirmedMatchId: String? = null
)
