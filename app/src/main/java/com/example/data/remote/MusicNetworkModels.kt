package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

// LRCLIB Internet Lyrics Search API
@JsonClass(generateAdapter = true)
data class LrclibTrackDto(
    val id: Long? = null,
    val trackName: String? = null,
    val artistName: String? = null,
    val albumName: String? = null,
    val duration: Double? = null,
    val plainLyrics: String? = null
)

// iTunes Search API
@JsonClass(generateAdapter = true)
data class ItunesSearchResponse(
    val resultCount: Int = 0,
    val results: List<ItunesTrackDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class ItunesTrackDto(
    val trackId: Long? = null,
    val trackName: String? = null,
    val artistName: String? = null,
    val collectionName: String? = null,
    val trackViewUrl: String? = null,
    val previewUrl: String? = null,
    val artworkUrl100: String? = null,
    val releaseDate: String? = null,
    val primaryGenreName: String? = null
)

// Deezer Search API
@JsonClass(generateAdapter = true)
data class DeezerSearchResponse(
    val data: List<DeezerTrackDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class DeezerTrackDto(
    val id: Long? = null,
    val title: String? = null,
    val link: String? = null,
    val preview: String? = null,
    val artist: DeezerArtistDto? = null,
    val album: DeezerAlbumDto? = null
)

@JsonClass(generateAdapter = true)
data class DeezerArtistDto(
    val name: String? = null
)

@JsonClass(generateAdapter = true)
data class DeezerAlbumDto(
    val title: String? = null,
    @Json(name = "cover_big") val coverBig: String? = null,
    @Json(name = "cover_xl") val coverXl: String? = null
)

// Odesli / Songlink API
@JsonClass(generateAdapter = true)
data class OdesliResponse(
    val pageUrl: String? = null,
    val linksByPlatform: Map<String, OdesliPlatformLink>? = null
)

@JsonClass(generateAdapter = true)
data class OdesliPlatformLink(
    val url: String? = null,
    val nativeAppUriMobile: String? = null,
    val nativeAppUriDesktop: String? = null
)
