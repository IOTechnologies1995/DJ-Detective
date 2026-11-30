package com.example.data.remote

import android.util.Log
import com.example.data.model.BookmarkedSong
import com.example.data.model.MatchConfidence
import com.example.data.model.SongMatch
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AiLyricIdentifier"

data class AiSongCandidate(
    val title: String,
    val artist: String,
    val album: String,
    val releaseYear: String,
    val genre: String,
    val matchedLyricLine: String,
    val matchExplanation: String,
    val confidence: MatchConfidence
)

data class AiRecommendationCandidate(
    val title: String,
    val artist: String,
    val vibeTag: String,
    val reason: String
)

data class AiArtistSuggestion(
    val name: String,
    val genreTag: String,
    val reason: String,
    val signatureTrack: String
)

data class AiCuratorResult(
    val tasteSummary: String,
    val songs: List<AiRecommendationCandidate>,
    val artists: List<AiArtistSuggestion>
)

class AiLyricIdentifier {

    private val responseSchema = Schema.obj(
        properties = mapOf(
            "candidates" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Official song title"),
                        "artist" to Schema.string(description = "Primary artist or band name"),
                        "album" to Schema.string(description = "Album or single name"),
                        "releaseYear" to Schema.string(description = "4-digit release year"),
                        "genre" to Schema.string(description = "Primary musical genre"),
                        "matchedLyricLine" to Schema.string(description = "The exact lyric line from the song matching the user's clue or heard in audio"),
                        "matchExplanation" to Schema.string(description = "Concise 1-sentence explanation of why this song matches"),
                        "confidence" to Schema.enumeration(
                            values = listOf("HIGH", "MEDIUM", "POSSIBLE"),
                            description = "Match confidence level"
                        )
                    )
                ),
                description = "Up to 3 best matching songs ordered by relevance"
            )
        )
    )

    private val recommendationsSchema = Schema.obj(
        properties = mapOf(
            "recommendations" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Official song title"),
                        "artist" to Schema.string(description = "Primary artist or band name"),
                        "vibeTag" to Schema.string(description = "Short 2-3 word sonic or mood tag, e.g. Synth-Pop Anthemic"),
                        "reason" to Schema.string(description = "Concise 1-sentence DJ rationale connecting this song to the confirmed track")
                    )
                ),
                description = "4 real recommended songs matching the confirmed song's vibe, sound, or lyrical theme"
            )
        )
    )

    private val curatorSchema = Schema.obj(
        properties = mapOf(
            "tasteSummary" to Schema.string(description = "1 concise sentence summarizing the sonic identity of the user's bookmarked songs"),
            "songs" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Official song title"),
                        "artist" to Schema.string(description = "Primary artist or band name"),
                        "vibeTag" to Schema.string(description = "Short 2-3 word vibe tag"),
                        "reason" to Schema.string(description = "1-sentence explanation connecting this track to the bookmarked songs")
                    )
                ),
                description = "4 real similar songs NOT already in the bookmarked list"
            ),
            "artists" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "name" to Schema.string(description = "Artist or band name"),
                        "genreTag" to Schema.string(description = "Short genre/era tag"),
                        "reason" to Schema.string(description = "1-sentence reason this artist fits the user's bookmarked taste"),
                        "signatureTrack" to Schema.string(description = "One essential song title by this artist to start with")
                    )
                ),
                description = "3 real similar artists NOT already in the bookmarked list"
            )
        )
    )

    private val model by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = this@AiLyricIdentifier.responseSchema
            }
        )
    }

    private val advancedAudioModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = this@AiLyricIdentifier.responseSchema
            }
        )
    }

    private val recommendationModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = this@AiLyricIdentifier.recommendationsSchema
            }
        )
    }

    private val curatorModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = this@AiLyricIdentifier.curatorSchema
            }
        )
    }

    suspend fun identifySongsFromLyrics(
        userLyrics: String,
        lrclibHints: List<LrclibTrackDto>,
        excludedSongs: List<String> = emptyList()
    ): List<AiSongCandidate> {
        val hintsSection = if (lrclibHints.isNotEmpty()) {
            val formattedHints = lrclibHints.take(3).joinToString("\n") { track ->
                "- \"${track.trackName.orEmpty()}\" by ${track.artistName.orEmpty()}"
            }
            "\n\nPossible matches from internet lyrics index:\n$formattedHints"
        } else {
            ""
        }

        val exclusionSection = if (excludedSongs.isNotEmpty()) {
            val excludedList = excludedSongs.joinToString("\n") { "- $it" }
            """
            
            STRICT EXCLUSION RULE:
            The user already tried and REJECTED these songs as wrong guesses. You MUST NOT return any of them (including remixes, live versions, or slight title variants):
            $excludedList
            Pick completely DIFFERENT published songs whose lyrics could also match the clue.
            """.trimIndent()
        } else {
            ""
        }

        val prompt = """
            Identify up to 3 real published songs matching these lyrics or misheard lyric clues:
            "$userLyrics"$hintsSection$exclusionSection

            Return the best exact match first, followed by plausible alternatives only if ambiguous.
        """.trimIndent()

        return try {
            val startMs = System.currentTimeMillis()
            val response = withTimeout(60_000L) {
                model.generateContent(prompt)
            }
            Log.d(TAG, "AI lyric identification completed in ${System.currentTimeMillis() - startMs} ms")
            val jsonText = response.text
            if (jsonText.isNullOrBlank()) {
                throw IllegalStateException("AI model returned an empty response.")
            }
            parseCandidates(jsonText)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI lyric identification timed out", e)
            throw IllegalStateException("Lyric analysis timed out after 60 seconds. Please try again.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI lyric identification failed", e)
            throw e
        }
    }

    suspend fun identifySongsFromAudio(
        audioBytes: ByteArray,
        mimeType: String = "audio/mp4",
        excludedSongs: List<String> = emptyList()
    ): List<AiSongCandidate> {
        val exclusionSection = if (excludedSongs.isNotEmpty()) {
            val excludedList = excludedSongs.joinToString("\n") { "- $it" }
            """
            
            STRICT EXCLUSION RULE:
            The user already rejected these songs as wrong guesses. DO NOT return any of them again:
            $excludedList
            Provide completely different songs that could match the melody, rhythm, or lyrics heard.
            """.trimIndent()
        } else {
            ""
        }

        val prompt = """
            Listen carefully to this short microphone audio clip. It may contain a song playing out loud or someone singing, humming, or speaking lyrics.
            Identify up to 3 real, published songs that match what you hear. In matchedLyricLine, include the lyric snippet you heard or the key chorus line of the identified song.$exclusionSection
        """.trimIndent()

        val candidates = listOf(
            "gemini-3.5-flash-lite" to { model },
            "gemini-3.8-flash" to { advancedAudioModel }
        )
        var lastError: Exception? = null
        for ((modelName, provider) in candidates) {
            try {
                val response = withTimeout(35_000L) {
                    provider().generateContent(
                        content {
                            inlineData(audioBytes, mimeType)
                            text(prompt)
                        }
                    )
                }
                val jsonText = response.text?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("Audio analysis returned an empty response.")
                return parseCandidates(jsonText)
            } catch (e: TimeoutCancellationException) {
                lastError = IllegalStateException("Audio analysis timed out. Please try again.", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                val msg = e.message.orEmpty().lowercase()
                if (listOf("high demand", "overloaded", "unavailable", "503", "429",
                        "quota", "resource exhausted", "resource_exhausted", "too many requests",
                        "not supported", "unsupported", "not found", "404", "invalid argument",
                        "400", "empty response").none { msg.contains(it) }) throw e
            }
            Log.w(TAG, "Audio model $modelName failed; considering fallback.")
        }
        throw lastError ?: IllegalStateException("Audio identification unavailable.")
    }

    suspend fun recommendSongsForTrack(confirmedSong: SongMatch): List<AiRecommendationCandidate> {
        val prompt = """
            A DJ just confirmed this track:
            Title: "${confirmedSong.title}"
            Artist: "${confirmedSong.artist}"
            Album: "${confirmedSong.album}" (${confirmedSong.releaseYear})
            Genre: ${confirmedSong.genre}
            Lyric clue: "${confirmedSong.matchedLyricLine}"

            Recommend 4 real, published songs that pair seamlessly after or alongside this track (similar sonic texture, energy, era, or lyrical theme, avoiding repeating the exact same song).
        """.trimIndent()

        return try {
            val startMs = System.currentTimeMillis()
            val response = withTimeout(60_000L) {
                recommendationModel.generateContent(prompt)
            }
            Log.d(TAG, "AI recommendations completed in ${System.currentTimeMillis() - startMs} ms")
            val jsonText = response.text
            if (jsonText.isNullOrBlank()) {
                throw IllegalStateException("Recommendation model returned an empty response.")
            }
            parseRecommendations(jsonText)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI recommendation request timed out", e)
            throw IllegalStateException("Recommendation lookup timed out. Please try again.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI recommendation request failed", e)
            throw e
        }
    }

    suspend fun curateFromBookmarks(bookmarks: List<BookmarkedSong>): AiCuratorResult {
        val bookmarkedList = bookmarks.take(15).joinToString("\n") { song ->
            "- \"${song.title}\" by ${song.artist} (${song.genre}, ${song.releaseYear})"
        }
        val prompt = """
            You are DJ Detective's built-in music curator.
            A listener bookmarked these songs:
            $bookmarkedList

            Analyze the common sonic, genre, vocal, and emotional threads across these bookmarks.
            Suggest:
            1. 4 similar songs they have NOT already bookmarked above.
            2. 3 similar artists to explore (preferring artists beyond the exact artists already bookmarked unless a close collaborator/side-project fits).
        """.trimIndent()

        return try {
            val startMs = System.currentTimeMillis()
            val response = withTimeout(60_000L) {
                curatorModel.generateContent(prompt)
            }
            Log.d(TAG, "AI curator completed in ${System.currentTimeMillis() - startMs} ms")
            val jsonText = response.text
            if (jsonText.isNullOrBlank()) {
                throw IllegalStateException("Curator returned an empty response.")
            }
            parseCuratorResult(jsonText)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI curator timed out", e)
            throw IllegalStateException("Curator analysis timed out. Please try again.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI curator failed", e)
            throw e
        }
    }

    private fun parseCandidates(jsonText: String): List<AiSongCandidate> {
        val root = JSONObject(jsonText)
        val array = root.optJSONArray("candidates") ?: return emptyList()
        val list = mutableListOf<AiSongCandidate>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val title = item.optString("title").trim()
            val artist = item.optString("artist").trim()
            if (title.isBlank() || artist.isBlank()) continue
            val confidence = when (item.optString("confidence").uppercase()) {
                "HIGH" -> MatchConfidence.HIGH
                "MEDIUM" -> MatchConfidence.MEDIUM
                else -> MatchConfidence.POSSIBLE
            }
            list.add(
                AiSongCandidate(
                    title = title,
                    artist = artist,
                    album = item.optString("album").ifBlank { "Single" },
                    releaseYear = item.optString("releaseYear").ifBlank { "—" },
                    genre = item.optString("genre").ifBlank { "Music" },
                    matchedLyricLine = item.optString("matchedLyricLine").trim(),
                    matchExplanation = item.optString("matchExplanation").trim(),
                    confidence = confidence
                )
            )
        }
        return list
    }

    private fun parseRecommendations(jsonText: String): List<AiRecommendationCandidate> {
        val root = JSONObject(jsonText)
        val array = root.optJSONArray("recommendations") ?: return emptyList()
        val list = mutableListOf<AiRecommendationCandidate>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val title = item.optString("title").trim()
            val artist = item.optString("artist").trim()
            if (title.isBlank() || artist.isBlank()) continue
            list.add(
                AiRecommendationCandidate(
                    title = title,
                    artist = artist,
                    vibeTag = item.optString("vibeTag").ifBlank { "Similar Vibe" },
                    reason = item.optString("reason").trim()
                )
            )
        }
        return list
    }

    private fun parseCuratorResult(jsonText: String): AiCuratorResult {
        val root = JSONObject(jsonText)
        val tasteSummary = root.optString("tasteSummary").trim()

        val songsArray = root.optJSONArray("songs")
        val songs = mutableListOf<AiRecommendationCandidate>()
        if (songsArray != null) {
            for (i in 0 until songsArray.length()) {
                val item = songsArray.optJSONObject(i) ?: continue
                val title = item.optString("title").trim()
                val artist = item.optString("artist").trim()
                if (title.isBlank() || artist.isBlank()) continue
                songs.add(
                    AiRecommendationCandidate(
                        title = title,
                        artist = artist,
                        vibeTag = item.optString("vibeTag").ifBlank { "Curated Pick" },
                        reason = item.optString("reason").trim()
                    )
                )
            }
        }

        val artistsArray = root.optJSONArray("artists")
        val artists = mutableListOf<AiArtistSuggestion>()
        if (artistsArray != null) {
            for (i in 0 until artistsArray.length()) {
                val item = artistsArray.optJSONObject(i) ?: continue
                val name = item.optString("name").trim()
                if (name.isBlank()) continue
                artists.add(
                    AiArtistSuggestion(
                        name = name,
                        genreTag = item.optString("genreTag").ifBlank { "Similar Sound" },
                        reason = item.optString("reason").trim(),
                        signatureTrack = item.optString("signatureTrack").trim()
                    )
                )
            }
        }

        return AiCuratorResult(
            tasteSummary = tasteSummary,
            songs = songs,
            artists = artists
        )
    }
}
