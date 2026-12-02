package com.newflex.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One release shown anywhere in the app, whatever its source. */
data class ReleaseItem(
    val id: String,
    val kind: ReleaseKind,
    val title: String,
    val subtitle: String = "",
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val releaseDate: String = "",
    val rating: Double? = null,
    val ratingCount: Int? = null,
    val overview: String = "",
    val genres: List<String> = emptyList(),
    val externalUrl: String? = null
)

enum class ReleaseKind { MOVIE, TV, MUSIC_ALBUM, MUSIC_SONG, TRAILER }

data class TrailerItem(
    val id: String,
    val title: String,
    val youtubeKey: String,
    val posterUrl: String? = null,
    val releaseDate: String = ""
) {
    val youtubeUrl: String get() = "https://www.youtube.com/watch?v=$youtubeKey"
}

data class ProviderInfo(val name: String, val logoUrl: String? = null)

// ---------------------------------------------------------------------------
// TMDB (The Movie Database) — https://api.themoviedb.org/3
// ---------------------------------------------------------------------------

@Serializable
data class TmdbPaged(
    val page: Int = 1,
    val results: List<TmdbTitle> = emptyList(),
    @SerialName("total_pages") val totalPages: Int = 1
)

@Serializable
data class TmdbTitle(
    val id: Int = 0,
    @SerialName("media_type") val mediaType: String? = null,
    val title: String? = null,
    val name: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    val overview: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
    @SerialName("vote_count") val voteCount: Int? = null,
    @SerialName("genre_ids") val genreIds: List<Int> = emptyList()
) {
    val displayTitle: String get() = title ?: name ?: "Untitled"
    val displayDate: String get() = releaseDate ?: firstAirDate ?: ""
    fun posterUrl(): String? = posterPath?.let { "https://image.tmdb.org/t/p/w500$it" }
    fun backdropUrl(): String? = backdropPath?.let { "https://image.tmdb.org/t/p/w780$it" }
}

@Serializable
data class TmdbGenre(val id: Int = 0, val name: String = "")

@Serializable
data class TmdbDetail(
    val id: Int = 0,
    val title: String? = null,
    val name: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    val overview: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
    @SerialName("vote_count") val voteCount: Int? = null,
    val genres: List<TmdbGenre> = emptyList(),
    val runtime: Int? = null,
    @SerialName("number_of_seasons") val seasons: Int? = null,
    @SerialName("number_of_episodes") val episodes: Int? = null,
    val status: String? = null,
    val tagline: String? = null
) {
    val displayTitle: String get() = title ?: name ?: "Untitled"
    val displayDate: String get() = releaseDate ?: firstAirDate ?: ""
    fun posterUrl(): String? = posterPath?.let { "https://image.tmdb.org/t/p/w500$it" }
    fun backdropUrl(): String? = backdropPath?.let { "https://image.tmdb.org/t/p/w780$it" }
}

@Serializable
data class TmdbVideos(val results: List<TmdbVideo> = emptyList())

@Serializable
data class TmdbVideo(
    val key: String = "",
    val site: String = "",
    val type: String = "",
    val name: String = ""
)

@Serializable
data class TmdbProvidersResponse(
    val results: Map<String, TmdbCountryProviders> = emptyMap()
)

@Serializable
data class TmdbCountryProviders(
    val flatrate: List<TmdbProvider> = emptyList(),
    val rent: List<TmdbProvider> = emptyList(),
    val buy: List<TmdbProvider> = emptyList(),
    val free: List<TmdbProvider> = emptyList(),
    val ads: List<TmdbProvider> = emptyList()
)

@Serializable
data class TmdbProvider(
    @SerialName("provider_name") val name: String = "",
    @SerialName("logo_path") val logoPath: String? = null
) {
    fun logoUrl(): String? = logoPath?.let { "https://image.tmdb.org/t/p/w92$it" }
}

// ---------------------------------------------------------------------------
// iTunes / Apple Music (no key needed)
// ---------------------------------------------------------------------------

@Serializable
data class ItunesSearchResponse(val results: List<ItunesTrack> = emptyList())

@Serializable
data class ItunesTrack(
    @SerialName("trackId") val trackId: Long? = null,
    @SerialName("collectionId") val collectionId: Long? = null,
    @SerialName("trackName") val trackName: String? = null,
    @SerialName("collectionName") val collectionName: String? = null,
    @SerialName("artistName") val artistName: String? = null,
    @SerialName("artworkUrl100") val artworkUrl100: String? = null,
    @SerialName("releaseDate") val releaseDate: String? = null,
    @SerialName("primaryGenreName") val genre: String? = null,
    @SerialName("trackViewUrl") val trackViewUrl: String? = null,
    @SerialName("collectionViewUrl") val collectionViewUrl: String? = null,
    @SerialName("previewUrl") val previewUrl: String? = null,
    @SerialName("trackTimeMillis") val durationMs: Long? = null
) {
    fun artworkUrl(): String? = artworkUrl100?.replace("100x100bb.jpg", "600x600bb.jpg")
    val displayTitle: String get() = trackName ?: collectionName ?: "Untitled"
}

@Serializable
data class AppleRssFeed(val feed: AppleRssFeedBody = AppleRssFeedBody())

@Serializable
data class AppleRssFeedBody(val results: List<AppleRssEntry> = emptyList())

@Serializable
data class AppleRssEntry(
    val id: String = "",
    val name: String = "",
    @SerialName("artistName") val artistName: String = "",
    val artworkUrl100: String? = null,
    @SerialName("releaseDate") val releaseDate: String? = null,
    val genres: List<AppleRssGenre> = emptyList(),
    val url: String? = null
) {
    fun artworkUrl(): String? = artworkUrl100?.replace("200x200bb.png", "600x600bb.png")
}

@Serializable
data class AppleRssGenre(val name: String = "")
