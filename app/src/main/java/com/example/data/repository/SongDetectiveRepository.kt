package com.example.data.repository

import android.util.Log
import com.example.data.local.BookmarkedSongDao
import com.example.data.local.BookmarkedSongEntity
import com.example.data.local.CaseHistoryDao
import com.example.data.local.CaseHistoryEntity
import com.example.data.model.BookmarkedSong
import com.example.data.model.CuratorBundle
import com.example.data.model.InvestigatingStage
import com.example.data.model.InvestigationResult
import com.example.data.model.RecommendedArtist
import com.example.data.model.RecommendedTrack
import com.example.data.model.SongMatch
import com.example.data.model.StreamingServiceLink
import com.example.data.remote.AiLyricIdentifier
import com.example.data.remote.AiRecommendationCandidate
import com.example.data.remote.AiSongCandidate
import com.example.data.remote.DeezerTrackDto
import com.example.data.remote.ItunesTrackDto
import com.example.data.remote.LrclibTrackDto
import com.example.data.remote.MusicNetworkClient
import com.squareup.moshi.Types
import java.net.URLEncoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "SongDetectiveRepo"

class SongDetectiveRepository(
    private val caseHistoryDao: CaseHistoryDao,
    private val bookmarkedSongDao: BookmarkedSongDao,
    private val aiIdentifier: AiLyricIdentifier = AiLyricIdentifier()
) {
    private val moshi = MusicNetworkClient.moshi
    private val matchesListType = Types.newParameterizedType(List::class.java, SongMatch::class.java)
    private val matchesAdapter = moshi.adapter<List<SongMatch>>(matchesListType)
    private val sourcesListType = Types.newParameterizedType(List::class.java, String::class.java)
    private val sourcesAdapter = moshi.adapter<List<String>>(sourcesListType)

    fun observeCaseHistory(): Flow<List<InvestigationResult>> {
        return caseHistoryDao.observeAllCases().map { entities ->
            entities.mapNotNull { entity ->
                runCatching {
                    val matches = matchesAdapter.fromJson(entity.matchesJson).orEmpty()
                    val sources = sourcesAdapter.fromJson(entity.webSourcesJson).orEmpty()
                    InvestigationResult(
                        id = entity.id,
                        queryLyrics = entity.queryLyrics,
                        searchedAtMillis = entity.searchedAtMillis,
                        matches = matches,
                        webSourcesChecked = sources,
                        isPinned = entity.isPinned
                    )
                }.getOrNull()
            }
        }
    }

    fun observeBookmarkedSongs(): Flow<List<BookmarkedSong>> {
        return bookmarkedSongDao.observeBookmarkedSongs().map { entities ->
            entities.map { entity ->
                BookmarkedSong(
                    songKey = entity.songKey,
                    title = entity.title,
                    artist = entity.artist,
                    album = entity.album,
                    releaseYear = entity.releaseYear,
                    genre = entity.genre,
                    artworkUrl = entity.artworkUrl,
                    previewUrl = entity.previewUrl,
                    spotifyUrl = entity.spotifyUrl,
                    appleMusicUrl = entity.appleMusicUrl,
                    bookmarkedAtMillis = entity.bookmarkedAtMillis
                )
            }
        }
    }

    suspend fun bookmarkSong(match: SongMatch) {
        withContext(Dispatchers.IO) {
            val key = canonicalSongKey(match.title, match.artist)
            val spotifyUrl = match.streamingServices
                .firstOrNull { it.platformKey == "spotify" }?.url
            val appleMusicUrl = match.streamingServices
                .firstOrNull { it.platformKey == "appleMusic" }?.url
            bookmarkedSongDao.upsertBookmark(
                BookmarkedSongEntity(
                    songKey = key,
                    title = match.title,
                    artist = match.artist,
                    album = match.album,
                    releaseYear = match.releaseYear,
                    genre = match.genre,
                    artworkUrl = match.artworkUrl,
                    previewUrl = match.previewUrl,
                    spotifyUrl = spotifyUrl,
                    appleMusicUrl = appleMusicUrl,
                    bookmarkedAtMillis = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun bookmarkRecommendedTrack(track: RecommendedTrack) {
        withContext(Dispatchers.IO) {
            val key = canonicalSongKey(track.title, track.artist)
            bookmarkedSongDao.upsertBookmark(
                BookmarkedSongEntity(
                    songKey = key,
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    releaseYear = track.releaseYear,
                    genre = track.vibeTag,
                    artworkUrl = track.artworkUrl,
                    previewUrl = track.previewUrl,
                    spotifyUrl = track.spotifyUrl,
                    appleMusicUrl = track.appleMusicUrl,
                    bookmarkedAtMillis = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun removeBookmark(songKey: String) {
        withContext(Dispatchers.IO) {
            bookmarkedSongDao.removeBookmark(songKey)
        }
    }

    suspend fun togglePin(caseId: Long, pinned: Boolean) {
        withContext(Dispatchers.IO) {
            caseHistoryDao.updatePinned(caseId, pinned)
        }
    }

    suspend fun deleteCase(caseId: Long) {
        withContext(Dispatchers.IO) {
            caseHistoryDao.deleteCase(caseId)
        }
    }

    suspend fun clearUnpinnedCases() {
        withContext(Dispatchers.IO) {
            caseHistoryDao.clearUnpinnedCases()
        }
    }

    suspend fun investigateLyrics(
        rawLyrics: String,
        excludedSongs: List<String> = emptyList(),
        onStageChange: (InvestigatingStage) -> Unit
    ): InvestigationResult = withContext(Dispatchers.IO) {
        val cleanedLyrics = rawLyrics.trim()
        val sourcesChecked = mutableListOf<String>()

        // Stage 1: Query LRCLIB internet lyrics index (bounded to 4s)
        onStageChange(InvestigatingStage.SCANNING_LYRICS_DB)
        val lrclibTracks = try {
            val result = withTimeoutOrNull(4_000L) {
                MusicNetworkClient.lrclibApi.searchLyrics(cleanedLyrics)
            }.orEmpty()
            if (result.isNotEmpty()) {
                sourcesChecked.add("LRCLIB Lyrics Index")
            }
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "LRCLIB search failed, continuing with AI analysis", e)
            emptyList()
        }

        val excludedKeys = buildExcludedKeySet(excludedSongs).toMutableSet()
        val filteredLrclibHints = if (excludedKeys.isEmpty()) {
            lrclibTracks
        } else {
            lrclibTracks.filterNot { track ->
                isExcluded(track.trackName.orEmpty(), track.artistName.orEmpty(), excludedKeys)
            }
        }

        // Stage 2: Identify songs with Firebase AI Logic + hard exclusion filter
        onStageChange(InvestigatingStage.ANALYZING_CLUES_AI)
        var rawCandidates = aiIdentifier.identifySongsFromLyrics(
            userLyrics = cleanedLyrics,
            lrclibHints = filteredLrclibHints,
            excludedSongs = excludedSongs
        )
        var filteredCandidates = rawCandidates.filterNot { candidate ->
            isExcluded(candidate.title, candidate.artist, excludedKeys)
        }

        // If AI repeated only rejected songs on retry, force one re-ask with explicit rejected list
        if (rawCandidates.isNotEmpty() && filteredCandidates.isEmpty() && excludedSongs.isNotEmpty()) {
            val expandedExclusions = (excludedSongs + rawCandidates.map { "${it.title} by ${it.artist}" }).distinct()
            val expandedKeys = buildExcludedKeySet(expandedExclusions)
            rawCandidates = aiIdentifier.identifySongsFromLyrics(
                userLyrics = cleanedLyrics,
                lrclibHints = filteredLrclibHints,
                excludedSongs = expandedExclusions
            )
            filteredCandidates = rawCandidates.filterNot { candidate ->
                isExcluded(candidate.title, candidate.artist, expandedKeys)
            }
        }

        sourcesChecked.add("Gemini AI Lyric Detective")

        if (filteredCandidates.isEmpty()) {
            return@withContext InvestigationResult(
                queryLyrics = cleanedLyrics,
                searchedAtMillis = System.currentTimeMillis(),
                matches = emptyList(),
                webSourcesChecked = sourcesChecked
            )
        }

        enrichAndPersistResult(
            queryLabel = cleanedLyrics,
            candidates = filteredCandidates,
            lrclibTracks = lrclibTracks,
            excludedKeys = excludedKeys,
            sourcesChecked = sourcesChecked,
            onStageChange = onStageChange
        )
    }

    suspend fun investigateAudio(
        audioBytes: ByteArray,
        excludedSongs: List<String> = emptyList(),
        onStageChange: (InvestigatingStage) -> Unit
    ): InvestigationResult = withContext(Dispatchers.IO) {
        val sourcesChecked = mutableListOf("Microphone Audio Capture", "Gemini Multimodal Audio")
        val excludedKeys = buildExcludedKeySet(excludedSongs).toMutableSet()

        onStageChange(InvestigatingStage.ANALYZING_AUDIO_AI)
        var rawCandidates = aiIdentifier.identifySongsFromAudio(
            audioBytes = audioBytes,
            mimeType = "audio/mp4",
            excludedSongs = excludedSongs
        )
        var filteredCandidates = rawCandidates.filterNot { candidate ->
            isExcluded(candidate.title, candidate.artist, excludedKeys)
        }

        if (rawCandidates.isNotEmpty() && filteredCandidates.isEmpty() && excludedSongs.isNotEmpty()) {
            val expandedExclusions = (excludedSongs + rawCandidates.map { "${it.title} by ${it.artist}" }).distinct()
            val expandedKeys = buildExcludedKeySet(expandedExclusions)
            rawCandidates = aiIdentifier.identifySongsFromAudio(
                audioBytes = audioBytes,
                mimeType = "audio/mp4",
                excludedSongs = expandedExclusions
            )
            filteredCandidates = rawCandidates.filterNot { candidate ->
                isExcluded(candidate.title, candidate.artist, expandedKeys)
            }
        }

        if (filteredCandidates.isEmpty()) {
            return@withContext InvestigationResult(
                queryLyrics = "Mic Audio Sample",
                searchedAtMillis = System.currentTimeMillis(),
                matches = emptyList(),
                webSourcesChecked = sourcesChecked
            )
        }

        val inferredQuery = filteredCandidates.firstOrNull()?.matchedLyricLine?.takeIf { it.isNotBlank() }
            ?: "Mic Audio Sample"

        enrichAndPersistResult(
            queryLabel = inferredQuery,
            candidates = filteredCandidates,
            lrclibTracks = emptyList(),
            excludedKeys = excludedKeys,
            sourcesChecked = sourcesChecked,
            onStageChange = onStageChange
        )
    }

    private suspend fun enrichAndPersistResult(
        queryLabel: String,
        candidates: List<AiSongCandidate>,
        lrclibTracks: List<LrclibTrackDto>,
        excludedKeys: Set<String>,
        sourcesChecked: MutableList<String>,
        onStageChange: (InvestigatingStage) -> Unit
    ): InvestigationResult {
        onStageChange(InvestigatingStage.VERIFYING_CATALOG)
        val enrichedMatches = coroutineScope {
            candidates.mapIndexed { index, candidate ->
                async {
                    enrichCandidate(
                        index = index,
                        candidate = candidate,
                        lrclibTracks = lrclibTracks,
                        onResolvingStreams = {
                            onStageChange(InvestigatingStage.FETCHING_STREAMING_LINKS)
                        }
                    )
                }
            }.awaitAll()
        }.filterNot { match ->
            // Guard against catalog lookup normalizing back to an excluded track
            isExcluded(match.title, match.artist, excludedKeys)
        }

        sourcesChecked.add("iTunes & Deezer Catalogs")
        sourcesChecked.add("Odesli / Songlink")

        val result = InvestigationResult(
            queryLyrics = queryLabel,
            searchedAtMillis = System.currentTimeMillis(),
            matches = enrichedMatches,
            webSourcesChecked = sourcesChecked.distinct()
        )

        if (enrichedMatches.isEmpty()) {
            return result
        }

        val insertedId = caseHistoryDao.insertCase(
            CaseHistoryEntity(
                queryLyrics = result.queryLyrics,
                searchedAtMillis = result.searchedAtMillis,
                matchesJson = matchesAdapter.toJson(result.matches),
                webSourcesJson = sourcesAdapter.toJson(result.webSourcesChecked),
                isPinned = false
            )
        )

        return result.copy(id = insertedId)
    }

    suspend fun fetchRecommendations(confirmedSong: SongMatch): List<RecommendedTrack> =
        withContext(Dispatchers.IO) {
            val candidates = aiIdentifier.recommendSongsForTrack(confirmedSong)
            coroutineScope {
                candidates.mapIndexed { index, candidate ->
                    async { enrichRecommendation(index, candidate) }
                }.awaitAll()
            }
        }

    suspend fun curateFromBookmarks(bookmarks: List<BookmarkedSong>): CuratorBundle =
        withContext(Dispatchers.IO) {
            val aiResult = aiIdentifier.curateFromBookmarks(bookmarks)
            val bookmarkedKeys = bookmarks.map { canonicalSongKey(it.title, it.artist) }.toSet()

            val enrichedSongs = coroutineScope {
                aiResult.songs
                    .filterNot { canonicalSongKey(it.title, it.artist) in bookmarkedKeys }
                    .mapIndexed { index, candidate ->
                        async { enrichRecommendation(index, candidate) }
                    }.awaitAll()
            }

            val mappedArtists = aiResult.artists.map { artist ->
                val encodedArtist = URLEncoder.encode(artist.name, "UTF-8").replace("+", "%20")
                RecommendedArtist(
                    name = artist.name,
                    genreTag = artist.genreTag,
                    reason = artist.reason,
                    signatureTrack = artist.signatureTrack,
                    spotifyUrl = "https://open.spotify.com/search/$encodedArtist",
                    spotifyNativeUri = "spotify:search:$encodedArtist"
                )
            }

            CuratorBundle(
                tasteSummary = aiResult.tasteSummary,
                similarSongs = enrichedSongs,
                similarArtists = mappedArtists
            )
        }

    private suspend fun enrichRecommendation(
        index: Int,
        candidate: AiRecommendationCandidate
    ): RecommendedTrack {
        val searchTerm = "${candidate.title} ${candidate.artist}"
        val itunesMatch = runCatching {
            val results = MusicNetworkClient.itunesApi.searchTracks(searchTerm).results
            results.firstOrNull { track ->
                val tTitle = track.trackName.orEmpty()
                val tArtist = track.artistName.orEmpty()
                (tTitle.contains(candidate.title, ignoreCase = true) ||
                    candidate.title.contains(tTitle, ignoreCase = true)) &&
                    (tArtist.contains(candidate.artist, ignoreCase = true) ||
                        candidate.artist.contains(tArtist, ignoreCase = true))
            } ?: results.firstOrNull()
        }.getOrNull()

        val resolvedTitle = itunesMatch?.trackName ?: candidate.title
        val resolvedArtist = itunesMatch?.artistName ?: candidate.artist

        val odesliSpotify = itunesMatch?.trackViewUrl?.let { seedUrl ->
            runCatching {
                withTimeoutOrNull(4_500L) {
                    MusicNetworkClient.odesliApi.getStreamingLinks(seedUrl)
                }?.linksByPlatform?.get("spotify")
            }.getOrNull()
        }

        val encodedQuery = URLEncoder.encode("$resolvedTitle $resolvedArtist".trim(), "UTF-8")
            .replace("+", "%20")

        val spotifyUrl = odesliSpotify?.url ?: "https://open.spotify.com/search/$encodedQuery"
        val spotifyNativeUri = odesliSpotify?.nativeAppUriMobile ?: "spotify:search:$encodedQuery"

        return RecommendedTrack(
            id = "rec_${resolvedTitle}_${resolvedArtist}_$index".lowercase().replace(" ", "_"),
            title = resolvedTitle,
            artist = resolvedArtist,
            album = itunesMatch?.collectionName ?: "Single",
            releaseYear = itunesMatch?.releaseDate?.take(4)?.takeIf { it.length == 4 } ?: "—",
            vibeTag = candidate.vibeTag,
            reason = candidate.reason,
            artworkUrl = itunesMatch?.artworkUrl100?.replace("100x100bb", "600x600bb"),
            previewUrl = itunesMatch?.previewUrl,
            spotifyUrl = spotifyUrl,
            spotifyNativeUri = spotifyNativeUri,
            isSpotifyDirectLink = odesliSpotify?.url != null,
            appleMusicUrl = itunesMatch?.trackViewUrl
        )
    }

    private suspend fun enrichCandidate(
        index: Int,
        candidate: AiSongCandidate,
        lrclibTracks: List<LrclibTrackDto>,
        onResolvingStreams: () -> Unit
    ): SongMatch = coroutineScope {
        val searchTerm = "${candidate.title} ${candidate.artist}"

        val itunesDeferred = async {
            runCatching {
                val results = MusicNetworkClient.itunesApi.searchTracks(searchTerm).results
                results.firstOrNull { isReasonableMatch(it, candidate) }
                    ?: results.firstOrNull()
            }.getOrNull()
        }

        val deezerDeferred = async {
            runCatching {
                val results = MusicNetworkClient.deezerApi.searchTracks(searchTerm).data
                results.firstOrNull { isReasonableDeezerMatch(it, candidate) }
                    ?: results.firstOrNull()
            }.getOrNull()
        }

        val itunesMatch = itunesDeferred.await()
        val deezerMatch = deezerDeferred.await()

        onResolvingStreams()

        val primarySeedUrl = itunesMatch?.trackViewUrl ?: deezerMatch?.link
        val primaryOdesli = if (!primarySeedUrl.isNullOrBlank()) {
            runCatching {
                withTimeoutOrNull(6_000L) {
                    MusicNetworkClient.odesliApi.getStreamingLinks(primarySeedUrl)
                }
            }.onFailure {
                Log.w(TAG, "Odesli lookup failed for $primarySeedUrl", it)
            }.getOrNull()
        } else {
            null
        }

        val secondarySeedUrl = deezerMatch?.link?.takeIf {
            !it.isNullOrBlank() && it != primarySeedUrl &&
                primaryOdesli?.linksByPlatform?.containsKey("spotify") != true
        }
        val secondaryOdesli = if (!secondarySeedUrl.isNullOrBlank()) {
            runCatching {
                withTimeoutOrNull(6_000L) {
                    MusicNetworkClient.odesliApi.getStreamingLinks(secondarySeedUrl)
                }
            }.onFailure {
                Log.w(TAG, "Secondary Odesli lookup failed for $secondarySeedUrl", it)
            }.getOrNull()
        } else {
            null
        }

        val mergedOdesliLinks = buildMap {
            secondaryOdesli?.linksByPlatform?.let { putAll(it) }
            primaryOdesli?.linksByPlatform?.let { putAll(it) }
        }

        val resolvedTitle = itunesMatch?.trackName ?: candidate.title
        val resolvedArtist = itunesMatch?.artistName ?: candidate.artist

        val services = buildStreamingServiceList(
            odesliLinks = mergedOdesliLinks,
            itunesTrack = itunesMatch,
            deezerTrack = deezerMatch,
            title = resolvedTitle,
            artist = resolvedArtist
        )

        val lrclibSnippet = lrclibTracks.firstOrNull { track ->
            track.trackName.orEmpty().contains(candidate.title, ignoreCase = true) ||
                candidate.title.contains(track.trackName.orEmpty(), ignoreCase = true)
        }?.plainLyrics?.trim()

        val artwork = itunesMatch?.artworkUrl100
            ?.replace("100x100bb", "600x600bb")
            ?: deezerMatch?.album?.coverXl
            ?: deezerMatch?.album?.coverBig

        val previewUrl = itunesMatch?.previewUrl ?: deezerMatch?.preview

        val year = itunesMatch?.releaseDate?.take(4)?.takeIf { it.length == 4 }
            ?: candidate.releaseYear

        val genre = itunesMatch?.primaryGenreName?.takeIf { it.isNotBlank() }
            ?: candidate.genre

        SongMatch(
            id = "${candidate.title}_${candidate.artist}_$index".lowercase().replace(" ", "_"),
            title = resolvedTitle,
            artist = resolvedArtist,
            album = itunesMatch?.collectionName ?: candidate.album,
            releaseYear = year,
            genre = genre,
            matchedLyricLine = candidate.matchedLyricLine,
            matchExplanation = candidate.matchExplanation,
            confidence = candidate.confidence,
            artworkUrl = artwork,
            previewUrl = previewUrl,
            fullLyricsSnippet = lrclibSnippet,
            songlinkPageUrl = primaryOdesli?.pageUrl ?: secondaryOdesli?.pageUrl,
            streamingServices = services
        )
    }

    private fun isReasonableMatch(track: ItunesTrackDto, candidate: AiSongCandidate): Boolean {
        val trackTitle = track.trackName.orEmpty()
        val trackArtist = track.artistName.orEmpty()
        return (trackTitle.contains(candidate.title, ignoreCase = true) ||
            candidate.title.contains(trackTitle, ignoreCase = true)) &&
            (trackArtist.contains(candidate.artist, ignoreCase = true) ||
                candidate.artist.contains(trackArtist, ignoreCase = true))
    }

    private fun isReasonableDeezerMatch(track: DeezerTrackDto, candidate: AiSongCandidate): Boolean {
        val trackTitle = track.title.orEmpty()
        val trackArtist = track.artist?.name.orEmpty()
        return (trackTitle.contains(candidate.title, ignoreCase = true) ||
            candidate.title.contains(trackTitle, ignoreCase = true)) &&
            (trackArtist.contains(candidate.artist, ignoreCase = true) ||
                candidate.artist.contains(trackArtist, ignoreCase = true))
    }

    private fun buildStreamingServiceList(
        odesliLinks: Map<String, com.example.data.remote.OdesliPlatformLink>,
        itunesTrack: ItunesTrackDto?,
        deezerTrack: DeezerTrackDto?,
        title: String,
        artist: String
    ): List<StreamingServiceLink> {
        val orderedKeys = listOf(
            "spotify" to "Spotify",
            "appleMusic" to "Apple Music",
            "youtubeMusic" to "YouTube Music",
            "youtube" to "YouTube",
            "amazonMusic" to "Amazon Music",
            "tidal" to "TIDAL",
            "deezer" to "Deezer",
            "soundcloud" to "SoundCloud",
            "pandora" to "Pandora",
            "audiomack" to "Audiomack",
            "napster" to "Napster",
            "boomplay" to "Boomplay",
            "anghami" to "Anghami"
        )

        val result = mutableListOf<StreamingServiceLink>()
        val addedKeys = mutableSetOf<String>()

        for ((key, label) in orderedKeys) {
            val link = odesliLinks[key]
            val url = link?.url
            if (!url.isNullOrBlank()) {
                result.add(
                    StreamingServiceLink(
                        platformKey = key,
                        displayName = label,
                        url = url,
                        nativeAppUri = link.nativeAppUriMobile,
                        isVerifiedDirectLink = true
                    )
                )
                addedKeys.add(key)
            }
        }

        if ("spotify" !in addedKeys) {
            val encodedQuery = URLEncoder.encode("$title $artist".trim(), "UTF-8")
                .replace("+", "%20")
            result.add(
                0,
                StreamingServiceLink(
                    platformKey = "spotify",
                    displayName = "Spotify",
                    url = "https://open.spotify.com/search/$encodedQuery",
                    nativeAppUri = "spotify:search:$encodedQuery",
                    isVerifiedDirectLink = false
                )
            )
            addedKeys.add("spotify")
        }

        odesliLinks.forEach { (key, link) ->
            if (key !in addedKeys &&
                key != "itunes" &&
                key != "amazonStore" &&
                !link.url.isNullOrBlank()
            ) {
                val prettyName = key.replaceFirstChar { it.uppercase() }
                result.add(
                    StreamingServiceLink(
                        platformKey = key,
                        displayName = prettyName,
                        url = link.url,
                        nativeAppUri = link.nativeAppUriMobile,
                        isVerifiedDirectLink = true
                    )
                )
                addedKeys.add(key)
            }
        }

        if ("appleMusic" !in addedKeys && !itunesTrack?.trackViewUrl.isNullOrBlank()) {
            result.add(
                StreamingServiceLink(
                    platformKey = "appleMusic",
                    displayName = "Apple Music",
                    url = itunesTrack!!.trackViewUrl!!,
                    isVerifiedDirectLink = true
                )
            )
        }
        if ("deezer" !in addedKeys && !deezerTrack?.link.isNullOrBlank()) {
            result.add(
                StreamingServiceLink(
                    platformKey = "deezer",
                    displayName = "Deezer",
                    url = deezerTrack!!.link!!,
                    isVerifiedDirectLink = true
                )
            )
        }

        return result
    }

    companion object {
        fun canonicalSongKey(title: String, artist: String): String {
            return "${normalizeTitle(title)}::${normalizeArtist(artist)}"
        }

        private fun normalizeTitle(raw: String): String {
            return raw.lowercase()
                .replace(Regex("\\([^)]*\\)|\\[[^\\]]*\\]"), "")
                .replace(Regex("\\s+-\\s+(remaster|live|radio|single|edit|version).*$"), "")
                .replace(Regex("[^a-z0-9]"), "")
        }

        private fun normalizeArtist(raw: String): String {
            return raw.lowercase()
                .replace(Regex("\\b(feat\\.?|ft\\.?|featuring|with)\\b.*"), "")
                .replace(Regex("[^a-z0-9]"), "")
        }

        private fun canonicalString(raw: String): String {
            return raw.lowercase().replace(Regex("[^a-z0-9]"), "")
        }

        internal fun buildExcludedKeySet(excludedSongs: List<String>): Set<String> {
            return buildSet {
                excludedSongs.forEach { raw ->
                    val trimmed = raw.trim()
                    if (trimmed.isNotEmpty()) {
                        add(canonicalString(trimmed))
                        val parts = trimmed.split(" by ", ignoreCase = true, limit = 2)
                        if (parts.size == 2) {
                            add(canonicalSongKey(parts[0], parts[1]))
                        }
                    }
                }
            }
        }

        internal fun isExcluded(title: String, artist: String, excludedKeys: Set<String>): Boolean {
            if (excludedKeys.isEmpty()) return false
            val songKey = canonicalSongKey(title, artist)
            if (songKey in excludedKeys) return true
            val normTitle = normalizeTitle(title)
            val normArtist = normalizeArtist(artist)
            val normCombined = canonicalString("$title by $artist")
            val normSimple = canonicalString("$title $artist")
            return excludedKeys.any { ex ->
                ex == normTitle ||
                    ex == normCombined ||
                    ex == normSimple ||
                    (normTitle.length >= 4 && ex.contains(normTitle) &&
                        (normArtist.isBlank() || ex.contains(normArtist)))
            }
        }
    }
}
