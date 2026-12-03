package com.newflex.app.data

import android.util.Base64
import com.newflex.app.BuildConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Spotify Web API — Client Credentials flow (no user login needed).
 * Credentials come from BuildConfig fields SPOTIFY_CLIENT_ID /
 * SPOTIFY_CLIENT_SECRET, supplied as Gradle properties (empty-string default
 * when unset — the same pattern as TMDB_API_KEY). No credential value is
 * ever hardcoded. When the credentials are empty, [isConfigured] is false
 * and the Music page falls back to the iTunes data, so the app works fully
 * without any Spotify setup.
 */
object SpotifyApi {
    private const val ACCOUNTS_BASE = "https://accounts.spotify.com"
    private const val API_BASE = "https://api.spotify.com/v1"

    val isConfigured: Boolean
        get() = BuildConfig.SPOTIFY_CLIENT_ID.isNotBlank() &&
            BuildConfig.SPOTIFY_CLIENT_SECRET.isNotBlank()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var token: String? = null

    @Volatile
    private var tokenExpiresAtMs: Long = 0L

    private fun fetchToken(): String? {
        if (!isConfigured) return null
        return try {
            val credentials = "${BuildConfig.SPOTIFY_CLIENT_ID}:${BuildConfig.SPOTIFY_CLIENT_SECRET}"
            val basic = Base64.encodeToString(credentials.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            val body = FormBody.Builder().add("grant_type", "client_credentials").build()
            val request = Request.Builder()
                .url("$ACCOUNTS_BASE/api/token")
                .addHeader("Authorization", "Basic $basic")
                .post(body)
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val parsed = json.decodeFromString<SpotifyTokenResponse>(response.body?.string() ?: "")
                token = parsed.accessToken
                tokenExpiresAtMs = System.currentTimeMillis() + (parsed.expiresIn - 60) * 1000L
                parsed.accessToken
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun getToken(): String? {
        val current = token
        if (current != null && System.currentTimeMillis() < tokenExpiresAtMs) return current
        return fetchToken()
    }

    private fun get(path: String): String? {
        val accessToken = getToken() ?: return null
        return try {
            val request = Request.Builder()
                .url("$API_BASE$path")
                .addHeader("Authorization", "Bearer $accessToken")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (response.code == 401) {
                    // Token expired early — fetch a fresh one and retry once.
                    token = null
                    val fresh = fetchToken() ?: return null
                    val retry = Request.Builder()
                        .url("$API_BASE$path")
                        .addHeader("Authorization", "Bearer $fresh")
                        .get()
                        .build()
                    client.newCall(retry).execute().use { retryResponse ->
                        if (retryResponse.isSuccessful) retryResponse.body?.string() else null
                    }
                } else if (response.isSuccessful) {
                    response.body?.string()
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * New album releases plus their artists (with images) in one call, so the
     * Music page can show a Spotify-style Top Artists row.
     */
    fun newReleasesWithArtists(): Pair<List<ReleaseItem>, List<MusicArtist>> {
        val body = get("/browse/new-releases?limit=50&country=US") ?: return emptyList<ReleaseItem>() to emptyList<MusicArtist>()
        return try {
            val albums = json.decodeFromString<SpotifyAlbumsPage>(body).albums.items
            val artistIds = albums.flatMap { it.artists.map { a -> a.id } }.distinct().take(20)
            val artists = artistsByIds(artistIds)
            albums.map { it.toReleaseItem() } to artists
        } catch (_: Exception) {
            emptyList<ReleaseItem>() to emptyList<MusicArtist>()
        }
    }

    /** Featured playlists (up to 20). */
    fun featuredPlaylists(): List<ReleaseItem> {
        val body = get("/browse/featured-playlists?limit=20&country=US") ?: return emptyList()
        return try {
            json.decodeFromString<SpotifyPlaylistsPage>(body).playlists.items.map { p ->
                ReleaseItem(
                    id = "playlist-${p.id}",
                    kind = ReleaseKind.MUSIC_ALBUM,
                    title = p.name,
                    subtitle = "Playlist • ${p.tracks.total} tracks",
                    posterUrl = p.images.firstOrNull()?.url,
                    externalUrl = p.externalUrls.spotify
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Full artist records (with images) for a list of artist ids. */
    fun artistsByIds(ids: List<String>): List<MusicArtist> {
        if (ids.isEmpty()) return emptyList()
        val body = get("/artists?ids=${ids.distinct().take(50).joinToString(",")}") ?: return emptyList()
        return try {
            json.decodeFromString<SpotifyArtistsResponse>(body).artists.map { it.toMusicArtist() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Top tracks of one artist (up to 10). Accepts a "spotify-artist-<id>" id. */
    fun artistTopTracks(artistId: String): List<ReleaseItem> {
        val rawId = artistId.removePrefix("spotify-artist-")
        val body = get("/artists/$rawId/top-tracks?market=US") ?: return emptyList()
        return try {
            json.decodeFromString<SpotifyTracksResponse>(body).tracks.map { it.toReleaseItem() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Artist search (name query), used to resolve an artist's image. */
    fun searchArtists(query: String): List<MusicArtist> {
        if (query.isBlank()) return emptyList()
        val encoded = java.net.URLEncoder.encode(query, "UTF-8")
        val body = get("/search?q=$encoded&type=artist&limit=5") ?: return emptyList()
        return try {
            json.decodeFromString<SpotifyArtistSearchResponse>(body).artists.items.map { it.toMusicArtist() }
        } catch (_: Exception) {
            emptyList()
        }
    }
}

// ---------------------------------------------------------------------------
// Spotify response models
// ---------------------------------------------------------------------------

@Serializable
private data class SpotifyTokenResponse(
    @SerialName("access_token") val accessToken: String = "",
    @SerialName("expires_in") val expiresIn: Long = 3600
)

@Serializable
private data class SpotifyImage(val url: String = "")

@Serializable
private data class SpotifyExternalUrls(val spotify: String? = null)

@Serializable
private data class SpotifyArtistRef(val id: String = "", val name: String = "")

@Serializable
private data class SpotifyAlbum(
    val id: String = "",
    val name: String = "",
    val images: List<SpotifyImage> = emptyList(),
    val artists: List<SpotifyArtistRef> = emptyList(),
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("external_urls") val externalUrls: SpotifyExternalUrls = SpotifyExternalUrls()
) {
    fun toReleaseItem(): ReleaseItem = ReleaseItem(
        id = "spotify-album-$id",
        kind = ReleaseKind.MUSIC_ALBUM,
        title = name,
        subtitle = artists.joinToString(", ") { it.name },
        posterUrl = images.firstOrNull()?.url,
        releaseDate = releaseDate?.take(10) ?: "",
        externalUrl = externalUrls.spotify
    )
}

@Serializable
private data class SpotifyAlbumsPage(val albums: SpotifyAlbumItems = SpotifyAlbumItems())

@Serializable
private data class SpotifyAlbumItems(val items: List<SpotifyAlbum> = emptyList())

@Serializable
private data class SpotifyPlaylist(
    val id: String = "",
    val name: String = "",
    val images: List<SpotifyImage> = emptyList(),
    val tracks: SpotifyPlaylistTracks = SpotifyPlaylistTracks(),
    @SerialName("external_urls") val externalUrls: SpotifyExternalUrls = SpotifyExternalUrls()
)

@Serializable
private data class SpotifyPlaylistTracks(val total: Int = 0)

@Serializable
private data class SpotifyPlaylistsPage(val playlists: SpotifyPlaylistItems = SpotifyPlaylistItems())

@Serializable
private data class SpotifyPlaylistItems(val items: List<SpotifyPlaylist> = emptyList())

@Serializable
private data class SpotifyArtist(
    val id: String = "",
    val name: String = "",
    val images: List<SpotifyImage> = emptyList(),
    val followers: SpotifyFollowers = SpotifyFollowers(),
    val genres: List<String> = emptyList()
) {
    fun toMusicArtist(): MusicArtist = MusicArtist(
        id = "spotify-artist-$id",
        name = name,
        imageUrl = images.firstOrNull()?.url,
        followers = followers.total.toString()
    )
}

@Serializable
private data class SpotifyFollowers(val total: Int = 0)

@Serializable
private data class SpotifyArtistsResponse(val artists: List<SpotifyArtist> = emptyList())

@Serializable
private data class SpotifyTrack(
    val id: String = "",
    val name: String = "",
    val artists: List<SpotifyArtistRef> = emptyList(),
    val album: SpotifyAlbum = SpotifyAlbum(),
    @SerialName("duration_ms") val durationMs: Long = 0,
    @SerialName("preview_url") val previewUrl: String? = null,
    @SerialName("external_urls") val externalUrls: SpotifyExternalUrls = SpotifyExternalUrls()
) {
    fun toReleaseItem(): ReleaseItem = ReleaseItem(
        id = "spotify-song-$id",
        kind = ReleaseKind.MUSIC_SONG,
        title = name,
        subtitle = artists.joinToString(", ") { it.name },
        posterUrl = album.images.firstOrNull()?.url,
        releaseDate = album.releaseDate?.take(10) ?: "",
        externalUrl = externalUrls.spotify
    )
}

@Serializable
private data class SpotifyTracksResponse(val tracks: List<SpotifyTrack> = emptyList())

@Serializable
private data class SpotifyArtistSearchResponse(val artists: SpotifyArtistItems = SpotifyArtistItems())

@Serializable
private data class SpotifyArtistItems(val items: List<SpotifyArtist> = emptyList())
