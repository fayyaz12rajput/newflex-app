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
    val tagline: String? = null,
    /** Production budget in US dollars (movies only, 0 when unknown). */
    val budget: Long = 0,
    /** Box-office revenue in US dollars (movies only, 0 when unknown). */
    val revenue: Long = 0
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
// TMDB credits, images, people
// ---------------------------------------------------------------------------

@Serializable
data class TmdbCredits(val cast: List<TmdbCastMember> = emptyList())

@Serializable
data class TmdbCastMember(
    val id: Int = 0,
    val name: String = "",
    val character: String? = null,
    @SerialName("profile_path") val profilePath: String? = null,
    val order: Int = 0
) {
    fun profileUrl(): String? = profilePath?.let { "https://image.tmdb.org/t/p/w185$it" }
}

@Serializable
data class TmdbImages(
    val backdrops: List<TmdbImage> = emptyList(),
    val posters: List<TmdbImage> = emptyList()
)

@Serializable
data class TmdbImage(
    @SerialName("file_path") val filePath: String = "",
    val width: Int = 0,
    val height: Int = 0
) {
    fun url(): String = "https://image.tmdb.org/t/p/w500$filePath"
    fun thumbUrl(): String = "https://image.tmdb.org/t/p/w300$filePath"
}

@Serializable
data class TmdbPeoplePage(val results: List<TmdbPerson> = emptyList())

@Serializable
data class TmdbPerson(
    val id: Int = 0,
    val name: String = "",
    @SerialName("profile_path") val profilePath: String? = null,
    @SerialName("known_for_department") val knownForDepartment: String? = null,
    val popularity: Double = 0.0
) {
    fun profileUrl(): String? = profilePath?.let { "https://image.tmdb.org/t/p/w185$it" }
}

@Serializable
data class TmdbPersonDetail(
    val id: Int = 0,
    val name: String = "",
    val biography: String? = null,
    val birthday: String? = null,
    @SerialName("place_of_birth") val placeOfBirth: String? = null,
    @SerialName("profile_path") val profilePath: String? = null,
    @SerialName("known_for_department") val knownForDepartment: String? = null,
    val popularity: Double = 0.0
) {
    fun profileUrl(): String? = profilePath?.let { "https://image.tmdb.org/t/p/w500$it" }
    fun profileThumbUrl(): String? = profilePath?.let { "https://image.tmdb.org/t/p/w185$it" }
}

@Serializable
data class TmdbPersonCredits(val cast: List<TmdbPersonCredit> = emptyList())

@Serializable
data class TmdbPersonCredit(
    val id: Int = 0,
    val title: String? = null,
    val name: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    val character: String? = null,
    @SerialName("media_type") val mediaType: String? = null,
    val overview: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
    @SerialName("vote_count") val voteCount: Int? = null
) {
    val displayTitle: String get() = title ?: name ?: "Untitled"
    val displayDate: String get() = releaseDate ?: firstAirDate ?: ""
    fun posterUrl(): String? = posterPath?.let { "https://image.tmdb.org/t/p/w500$it" }
    fun toReleaseItem(): ReleaseItem = ReleaseItem(
        id = id.toString(),
        kind = if ((mediaType ?: "").lowercase() == "tv") ReleaseKind.TV else ReleaseKind.MOVIE,
        title = displayTitle,
        subtitle = character ?: "",
        posterUrl = posterUrl(),
        releaseDate = displayDate,
        rating = voteAverage,
        ratingCount = voteCount,
        overview = overview ?: ""
    )
}

// ---------------------------------------------------------------------------
// Music artists (Spotify or iTunes)
// ---------------------------------------------------------------------------

/** One artist shown as a circle avatar (Spotify-style Top Artists row). */
data class MusicArtist(
    val id: String,
    val name: String,
    val imageUrl: String? = null,
    val followers: String = ""
)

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
