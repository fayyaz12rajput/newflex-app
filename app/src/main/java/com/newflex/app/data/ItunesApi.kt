package com.newflex.app.data

import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Music data — no API key needed.
 * 1) Apple Music RSS feeds (public JSON): new album releases + most-played songs.
 * 2) iTunes Search API (public, key-free): song/album search.
 * Both are official Apple endpoints, so new songs appear automatically.
 */
object ItunesApi {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private fun get(url: String): String? {
        return try {
            val request = Request.Builder().url(url).get().build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) response.body?.string() else null
            }
        } catch (_: Exception) {
            null
        }
    }

    /** New album releases (Apple Music RSS, US store, 100 items). */
    fun newReleaseAlbums(): List<ReleaseItem> {
        val body = get("https://rss.applemarketingtools.com/api/v2/us/music/new-releases/100/albums.json")
            ?: return emptyList()
        return try {
            json.decodeFromString<AppleRssFeed>(body).feed.results.map { e ->
                ReleaseItem(
                    id = "album-${e.id}",
                    kind = ReleaseKind.MUSIC_ALBUM,
                    title = e.name,
                    subtitle = e.artistName,
                    posterUrl = e.artworkUrl(),
                    releaseDate = e.releaseDate?.take(10) ?: "",
                    genres = e.genres.map { it.name },
                    externalUrl = e.url
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Most-played songs right now (Apple Music RSS, 100 items). */
    fun topSongs(): List<ReleaseItem> {
        val body = get("https://rss.applemarketingtools.com/api/v2/us/music/most-played/100/songs.json")
            ?: return emptyList()
        return try {
            json.decodeFromString<AppleRssFeed>(body).feed.results.map { e ->
                ReleaseItem(
                    id = "song-${e.id}",
                    kind = ReleaseKind.MUSIC_SONG,
                    title = e.name,
                    subtitle = e.artistName,
                    posterUrl = e.artworkUrl(),
                    releaseDate = e.releaseDate?.take(10) ?: "",
                    genres = e.genres.map { it.name },
                    externalUrl = e.url
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Most-played albums right now (Apple Music RSS, 100 items). */
    fun topAlbums(): List<ReleaseItem> {
        val body = get("https://rss.applemarketingtools.com/api/v2/us/music/most-played/100/albums.json")
            ?: return emptyList()
        return try {
            json.decodeFromString<AppleRssFeed>(body).feed.results.map { e ->
                ReleaseItem(
                    id = "album-${e.id}",
                    kind = ReleaseKind.MUSIC_ALBUM,
                    title = e.name,
                    subtitle = e.artistName,
                    posterUrl = e.artworkUrl(),
                    releaseDate = e.releaseDate?.take(10) ?: "",
                    genres = e.genres.map { it.name },
                    externalUrl = e.url
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Search songs & albums on iTunes (key-free). */
    fun searchSongs(query: String): List<ReleaseItem> {
        if (query.isBlank()) return emptyList()
        val encoded = URLEncoder.encode(query, "UTF-8")
        val body = get(
            "https://itunes.apple.com/search?term=$encoded&media=music" +
                "&entity=song,album&limit=25&country=US"
        ) ?: return emptyList()
        return try {
            json.decodeFromString<ItunesSearchResponse>(body).results.map { t ->
                val isAlbum = t.trackName == null
                ReleaseItem(
                    id = if (isAlbum) "album-${t.collectionId}" else "song-${t.trackId}",
                    kind = if (isAlbum) ReleaseKind.MUSIC_ALBUM else ReleaseKind.MUSIC_SONG,
                    title = t.displayTitle,
                    subtitle = t.artistName ?: "",
                    posterUrl = t.artworkUrl(),
                    releaseDate = t.releaseDate?.take(10) ?: "",
                    genres = listOfNotNull(t.genre),
                    externalUrl = t.trackViewUrl ?: t.collectionViewUrl
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Top songs of one genre (iTunes Search API, attribute=genreTerm).
     * Powers the Music screen's genre categories — each category shows
     * its own songs instead of one long mixed list.
     */
    fun topSongsByGenre(genre: String): List<ReleaseItem> {
        if (genre.isBlank()) return emptyList()
        val encoded = URLEncoder.encode(genre, "UTF-8")
        val body = get(
            "https://itunes.apple.com/search?term=$encoded&media=music" +
                "&entity=song&attribute=genreTerm&limit=50&country=US"
        ) ?: return emptyList()
        return try {
            json.decodeFromString<ItunesSearchResponse>(body).results.map { t ->
                ReleaseItem(
                    id = "song-${t.trackId}",
                    kind = ReleaseKind.MUSIC_SONG,
                    title = t.displayTitle,
                    subtitle = t.artistName ?: "",
                    posterUrl = t.artworkUrl(),
                    releaseDate = t.releaseDate?.take(10) ?: "",
                    genres = listOfNotNull(t.genre),
                    externalUrl = t.trackViewUrl ?: t.collectionViewUrl
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
