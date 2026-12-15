package com.newflex.app.data

import android.content.Context
import com.newflex.app.BuildConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * YouTube Data API v3 — the ONLY source for Music in New Flex, and for
 * trailer/song metadata on the in-app player. No Spotify, no iTunes, no
 * Apple Music anywhere in the app.
 *
 * The key is BuildConfig.YOUTUBE_API_KEY (see app/build.gradle.kts): it is
 * passed at build time as a Gradle property (-PYOUTUBE_API_KEY=...) from
 * the YOUTUBE_API_KEY GitHub repo secret, so it never sits in the public
 * repo. When the key is absent the build still succeeds (empty default)
 * and every call here returns empty — trailers and songs still PLAY via
 * the embedded IFrame player (playback needs no key), only the metadata
 * lists stay empty until the key is wired into the workflow.
 *
 * QUOTA (free tier: 10,000 units/day, shared across ALL app users):
 * - search.list costs 100 units; videos.list / channels.list /
 *   playlistItems.list cost 1 unit each.
 * - So: search is used ONLY for the genre rows and for user-typed
 *   searches, and every search result is cached on disk (24 h). The
 *   main lists use 1-unit calls only: most-popular music videos,
 *   channel details, and uploads playlists.
 * - A per-device daily guard caps search spending at 1,500 units/day
 *   (12 genre rows = 1,200 on a cold first open); when the cap is hit
 *   the app serves the disk cache instead of calling search again.
 * - The Music charts are region-based: no single fixed query or
 *   region limits the Music list — the main list combines the
 *   most-popular music charts of the US, Pakistan, India and UK
 *   (1 unit each), so Pakistani, Indian, Punjabi, English and other
 *   songs all appear together. The Pakistan (PK) and India (IN)
 *   charts are also shown as their own rows for browsing.
 * - The API exposes no verified-badge field, so "official" means the
 *   channel looks official: its name ends with "- Topic" (YouTube's
 *   auto-generated artist channels) or contains "VEVO" / "Official".
 *   Search results are filtered to official channels when possible.
 */
object YouTubeApi {
    private const val BASE = "https://www.googleapis.com/youtube/v3"
    private const val MUSIC_CATEGORY_ID = "10" // YouTube's Music category
    private const val CACHE_PREFS = "youtube_cache"
    private const val QUOTA_PREFS = "youtube_quota"
    private const val TOP_TTL_MS = 6L * 60 * 60 * 1000
    private const val GENRE_TTL_MS = 24L * 60 * 60 * 1000
    private const val SEARCH_UNIT_COST = 100
    private const val DAILY_SEARCH_BUDGET = 1500

    val apiKey: String get() = BuildConfig.YOUTUBE_API_KEY
    val isConfigured: Boolean get() = apiKey.isNotBlank()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    /** Last network failure recorded by [get] (patch 33) — an
     *  exception name ("UnknownHostException", "SocketTimeoutException")
     *  or "HTTP <code>". Null when the last calls succeeded. The
     *  ViewModel reads it to explain a failed load instead of
     *  showing a blank page. */
    @Volatile
    var lastFailure: String? = null
        private set

    /** Clear [lastFailure] at the start of a fresh load. */
    fun clearFailures() {
        lastFailure = null
    }

    private var appContext: Context? = null

    /** Call once from MainActivity so results can be cached on disk. */
    fun init(context: Context) {
        appContext = context.applicationContext
    }

    // ------------------------------------------------------------------
    // Public entry points
    // ------------------------------------------------------------------

    /** Top songs + top artists + new releases, in one cheap pass.
     *  The top songs are ALL regions' charts combined (see
     *  [mostPopularMusicAll]) — no single fixed query or region
     *  limits the list — plus the Pakistan (PK) and India (IN)
     *  charts as their own rows for browsing. */
    fun musicHome(): MusicHomeData {
        val top = mostPopularMusicAll()
        val artists = topArtists(top)
        val releases = newReleaseMusic(top)
        return MusicHomeData(
            topSongs = top,
            artists = artists,
            newReleases = releases,
            topPakistan = mostPopularMusic("PK"),
            topIndia = mostPopularMusic("IN")
        )
    }

    /** Regions whose music charts are combined into the main Music
     *  list — US (English), Pakistan, India and UK. */
    private val MUSIC_CHART_REGIONS = listOf("US", "PK", "IN", "GB")

    /**
     * The main Music list: the most-popular music charts of ALL chart
     * regions combined (1 unit per region, each chart cached 6 h).
     * There is NO single fixed search query limiting it — the charts
     * are interleaved round-robin (top song of each region, then the
     * 2nd, ...) and de-duplicated, so Pakistani, Indian, Punjabi,
     * English and other countries' songs all appear in the one list.
     */
    fun mostPopularMusicAll(): List<ReleaseItem> {
        getCachedSongs("top_music_all", TOP_TTL_MS)?.let { return it }
        val charts = MUSIC_CHART_REGIONS.map { mostPopularMusic(it) }
        val merged = ArrayList<ReleaseItem>()
        val seen = HashSet<String>()
        val maxLen = charts.maxOfOrNull { it.size } ?: 0
        for (i in 0 until maxLen) {
            for (chart in charts) {
                val item = chart.getOrNull(i) ?: continue
                if (seen.add(item.id)) merged += item
                if (merged.size >= 50) break
            }
            if (merged.size >= 50) break
        }
        if (merged.isNotEmpty()) putCachedSongs("top_music_all", merged)
        return merged
    }

    /** Most-played music videos right now, for one region (1 unit,
     *  cached 6 h). Default "US" is the English chart; "PK" is the
     *  Pakistan chart and "IN" the India chart. */
    fun mostPopularMusic(regionCode: String = "US"): List<ReleaseItem> {
        val cacheKey = if (regionCode == "US") "top_music"
            else "top_music_" + regionCode.lowercase(Locale.US)
        getCachedSongs(cacheKey, TOP_TTL_MS)?.let { return it }
        val body = get(
            "/videos",
            "part" to "snippet,contentDetails,statistics",
            "chart" to "mostPopular",
            "videoCategoryId" to MUSIC_CATEGORY_ID,
            "regionCode" to regionCode,
            "maxResults" to "25"
        ) ?: return emptyList()
        val items = try {
            json.decodeFromString<YtVideosResponse>(body).items.map { it.toReleaseItem() }
        } catch (_: Exception) {
            emptyList()
        }
        if (items.isNotEmpty()) putCachedSongs(cacheKey, items)
        return items
    }

    /**
     * New releases: the newest uploads from the current top artists
     * (1 unit per artist, cached 6 h). No search call involved.
     */
    fun newReleaseMusic(topSongs: List<ReleaseItem> = mostPopularMusic()): List<ReleaseItem> {
        getCachedSongs("new_releases", TOP_TTL_MS)?.let { return it }
        val channelIds = topSongs.mapNotNull { it.youtubeChannelId }.distinct().take(8)
        if (channelIds.isEmpty()) return emptyList()
        val channels = getChannels(channelIds)
        val fresh = ArrayList<ReleaseItem>()
        for (channel in channels) {
            val uploads = channel.contentDetails?.relatedPlaylists?.uploads ?: continue
            fresh += uploadsVideos(uploads, 3)
        }
        val items = fresh.sortedByDescending { it.releaseDate }.take(15)
        if (items.isNotEmpty()) putCachedSongs("new_releases", items)
        return items
    }

    /** Today's new music (for the bell / Notifications screen) —
     *  from the combined all-regions list, not one region only. */
    fun todayMusicReleases(): List<ReleaseItem> {
        val today = TmdbApi.todayIso()
        return mostPopularMusicAll().filter { it.releaseDate == today }
    }

    /**
     * One genre's songs (search.list = 100 units, cached 24 h, capped by
     * the per-device daily search budget). Results prefer official
     * artist channels; when none match, the raw results are used.
     * Regional genres (Pakistani / Punjabi / Bollywood) search with
     * their region code (PK / IN) so the results are actually from
     * that region instead of global/US results.
     */
    fun genreSection(genre: String): List<ReleaseItem> {
        val key = "genre_" + genre.lowercase(Locale.US).replace("[^a-z0-9]".toRegex(), "_")
        getCachedSongs(key, GENRE_TTL_MS)?.let { return it }
        val query = GENRE_QUERIES[genre] ?: "$genre official music video"
        val items = searchVideos(query, "viewCount", 12, GENRE_REGIONS[genre])
        if (items.isNotEmpty()) putCachedSongs(key, items)
        return items
    }

    /** User-typed music search (search.list = 100 units, cached 24 h). */
    fun searchMusic(query: String): List<ReleaseItem> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        val key = "search_" + clean.lowercase(Locale.US).replace("[^a-z0-9]".toRegex(), "_")
        getCachedSongs(key, GENRE_TTL_MS)?.let { return it }
        val items = searchVideos(clean, "relevance", 25)
        if (items.isNotEmpty()) putCachedSongs(key, items)
        return items
    }

    /** Metadata for the in-app player header (1 unit, no cache needed). */
    fun getVideoDetail(videoId: String): YouTubeVideoDetail? {
        if (videoId.isBlank()) return null
        val body = get(
            "/videos",
            "part" to "snippet,contentDetails,statistics,status",
            "id" to videoId
        ) ?: return null
        return try {
            val video = json.decodeFromString<YtVideosResponse>(body).items.firstOrNull()
                ?: return null
            YouTubeVideoDetail(
                title = video.snippet.title,
                channelTitle = video.snippet.channelTitle,
                thumbnailUrl = bestThumb(video.snippet.thumbnails),
                durationText = parseDuration(video.contentDetails?.duration),
                viewCountText = formatViews(video.statistics?.viewCount),
                publishedAt = video.snippet.publishedAt.take(10),
                embeddable = video.status?.embeddable
            )
        } catch (_: Exception) {
            null
        }
    }

    /** Channel detail for one id (1 unit, cached 24 h). */
    fun getChannelDetail(channelId: String): YtChannel? =
        getChannels(listOf(channelId)).firstOrNull()

    /**
     * A channel's uploads — ALL its videos, songs and audios, newest
     * first (1 unit for the channel + 1 per 50-item page, up to 500
     * videos). The uploads playlist belongs to this channel only, and
     * every item is double-checked against the channel id — no video
     * from any other channel may appear here.
     */
    fun getChannelUploads(channelId: String, max: Int = 500): List<ReleaseItem> {
        val uploads = getChannelDetail(channelId)
            ?.contentDetails?.relatedPlaylists?.uploads
            ?: return emptyList()
        return uploadsVideos(uploads, max).filter { it.youtubeChannelId == channelId }
    }

    /** ISO 8601 duration ("PT1H2M3S") -> seconds (0 when unparseable). */
    fun parseDurationSeconds(iso: String?): Long {
        if (iso.isNullOrBlank()) return 0
        val match = Regex("PT(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?").find(iso)
            ?: return 0
        val h = match.groupValues[1].toLongOrNull() ?: 0
        val m = match.groupValues[2].toLongOrNull() ?: 0
        val s = match.groupValues[3].toLongOrNull() ?: 0
        return h * 3600 + m * 60 + s
    }

    // ------------------------------------------------------------------
    // Full movies (official free full-length movies on YouTube)
    // ------------------------------------------------------------------

    /**
     * A verified official, embeddable full movie — or none. Only a
     * [Found] ever shows the "Watch Full Movie" button; anything else
     * shows nothing at all (no dead links, nothing fabricated).
     */
    sealed interface FullMovieResult {
        @Serializable
        data class Found(
            val youtubeKey: String,
            val channelName: String,
            val channelId: String = "",
            val durationSeconds: Long = 0
        ) : FullMovieResult

        object NotFound : FullMovieResult
    }

    /** A full-length movie is at least 40 minutes. */
    private const val FULL_MOVIE_MIN_SECONDS = 2400L

    /** Device disk cache for a resolved full movie (30 days). */
    private const val FULL_MOVIE_CACHE_TTL_MS = 30L * 24 * 60 * 60 * 1000

    /**
     * Resolves the official free full movie for one TMDB movie.
     * Resolution order (cheapest first):
     * 1. Device disk cache (30 days).
     * 2. Firestore `full_movies` — shared across ALL users, so the
     *    YouTube search runs ONCE per movie globally. A cached Found row
     *    is re-verified with a 1-unit videos.list call (embeddable +
     *    public + full-length); if the video is gone the row is cleared
     *    so the cache self-heals and no dead button is ever shown.
     * 3. YouTube search (100 units) + verify (1 unit), then the outcome
     *    — found OR not-found — is written to the shared cache.
     *
     * Only official channels (studio / official movie channels: "- Topic",
     * VEVO, "Official" in the name) whose video is actually presented as
     * a full movie ever qualify. Most big new releases are paid rentals
     * on YouTube, not free — those simply resolve to NotFound and no
     * button appears. Stream only, never download or re-host.
     */
    fun findFullMovie(tmdbId: Int, title: String, year: String?): FullMovieResult {
        if (title.isBlank()) return FullMovieResult.NotFound
        getCachedFullMovie(tmdbId)?.let { return it }
        val cached = try {
            FullMoviesApi.getCached(tmdbId)
        } catch (_: Exception) {
            null
        }
        if (cached != null) {
            val result = if (cached.youtubeKey.isNullOrBlank()) {
                FullMovieResult.NotFound
            } else {
                when (val checked = verifyFullMovie(cached.youtubeKey)) {
                    is VerifyOutcome.Good -> checked.found
                    is VerifyOutcome.Bad -> {
                        // Video gone / private / not embeddable any more —
                        // clear the shared row so it is not served again.
                        try {
                            FullMoviesApi.upsertCached(
                                cached.copy(youtubeKey = null, durationSeconds = 0)
                            )
                        } catch (_: Exception) {
                        }
                        FullMovieResult.NotFound
                    }
                    // Could not check (no key / offline) — trust the
                    // cached row; the in-app player handles playback.
                    is VerifyOutcome.Unknown -> FullMovieResult.Found(
                        youtubeKey = cached.youtubeKey,
                        channelName = cached.channelName,
                        channelId = cached.channelId,
                        durationSeconds = cached.durationSeconds.toLong()
                    )
                }
            }
            putCachedFullMovie(tmdbId, result)
            return result
        }
        // No shared row yet — resolve via the API. searchFullMovie
        // returns null when it COULD NOT search at all (device search
        // budget spent / no key / network fail): that returns NotFound
        // WITHOUT writing anything, so a later visit retries instead of
        // poisoning the shared cache with a false "not found".
        val searched = searchFullMovie(title, year) ?: return FullMovieResult.NotFound
        val found = searched as? FullMovieResult.Found
        val result = searched
        try {
            FullMoviesApi.upsertCached(
                FullMovieCacheRow(
                    tmdbId = tmdbId,
                    title = title,
                    youtubeKey = found?.youtubeKey,
                    channelId = found?.channelId ?: "",
                    channelName = found?.channelName ?: "",
                    durationSeconds = (found?.durationSeconds ?: 0).toInt()
                )
            )
        } catch (_: Exception) {
        }
        putCachedFullMovie(tmdbId, result)
        return result
    }

    /** Verdict of a videos.list check on one video id. */
    private sealed interface VerifyOutcome {
        data class Good(val found: FullMovieResult.Found) : VerifyOutcome
        object Bad : VerifyOutcome
        object Unknown : VerifyOutcome
    }

    /** 1-unit check: embeddable + public + full-length + official channel. */
    private fun verifyFullMovie(videoKey: String): VerifyOutcome {
        val body = get(
            "/videos",
            "part" to "snippet,contentDetails,status",
            "id" to videoKey
        ) ?: return VerifyOutcome.Unknown
        val video = try {
            json.decodeFromString<YtVideosResponse>(body).items.firstOrNull()
        } catch (_: Exception) {
            null
        } ?: return VerifyOutcome.Bad // Video removed / id invalid.
        val seconds = parseDurationSeconds(video.contentDetails?.duration)
        if (video.status?.embeddable != true) return VerifyOutcome.Bad
        val privacy = video.status?.privacyStatus
        if (privacy != null && privacy != "public") return VerifyOutcome.Bad
        if (seconds < FULL_MOVIE_MIN_SECONDS) return VerifyOutcome.Bad
        if (!isOfficialChannel(video.snippet.channelTitle)) return VerifyOutcome.Bad
        return VerifyOutcome.Good(
            FullMovieResult.Found(
                youtubeKey = video.id,
                channelName = video.snippet.channelTitle,
                channelId = video.snippet.channelId,
                durationSeconds = seconds
            )
        )
    }

    /**
     * One search.list call (100 units) for "<title> <year> full movie",
     * restricted to long embeddable videos, then a batched 1-unit
     * videos.list verify of the best candidates.
     * Returns [FullMovieResult.NotFound] when the search ran and nothing
     * official, embeddable and full-length was found, and null when the
     * search could not run at all (budget spent / no key / network fail)
     * — the caller must not cache a null outcome.
     */
    private fun searchFullMovie(title: String, year: String?): FullMovieResult? {
        if (!trySpendSearch()) return null
        val query = buildString {
            append('"').append(title.trim()).append('"')
            if (!year.isNullOrBlank()) append(' ').append(year)
            append(" full movie")
        }
        val body = get(
            "/search",
            "part" to "snippet",
            "type" to "video",
            "videoDuration" to "long",
            "videoEmbeddable" to "true",
            "q" to query,
            "order" to "relevance",
            "maxResults" to "10"
        ) ?: return null
        val candidates = try {
            json.decodeFromString<YtSearchResponse>(body).items
        } catch (_: Exception) {
            emptyList()
        }
        // The video must actually be presented as a full movie, on an
        // official channel, and its title must contain a distinctive
        // word of the movie title (guards against same-name mismatches).
        val firstWord = title.trim().split(Regex("\\s+"))
            .firstOrNull { it.length >= 3 && !it.equals("the", ignoreCase = true) }
            ?.lowercase(Locale.US)
        val official = candidates.filter { item ->
            val t = item.snippet.title
            isOfficialChannel(item.snippet.channelTitle) &&
                (t.contains("full movie", ignoreCase = true) ||
                    t.contains("full film", ignoreCase = true) ||
                    t.contains("full length", ignoreCase = true)) &&
                (firstWord == null || t.lowercase(Locale.US).contains(firstWord))
        }
        if (official.isEmpty()) return FullMovieResult.NotFound
        // Exact title match first: a candidate whose title contains the
        // movie's full title (normalised) outranks everything else, then
        // one carrying the release year. Only then the first verified
        // candidate wins — a same-name different movie never jumps the
        // queue. The link therefore always belongs to this movie's own
        // detail page and never appears anywhere else.
        val normalizedMovie = normalizeTitle(title)
        val ordered = official.sortedWith(
            compareByDescending<YtSearchItem> { item ->
                normalizeTitle(item.snippet.title).contains(normalizedMovie)
            }.thenByDescending { item ->
                if (!year.isNullOrBlank() &&
                    item.snippet.title.contains(year, ignoreCase = true)
                ) 1 else 0
            }
        ).take(5)
        val ids = ordered.mapNotNull { it.id.videoId }
        if (ids.isEmpty()) return FullMovieResult.NotFound
        val verifyBody = get(
            "/videos",
            "part" to "snippet,contentDetails,status",
            "id" to ids.joinToString(",")
        ) ?: return null // Could not verify — do not cache a false negative.
        val videos = try {
            json.decodeFromString<YtVideosResponse>(verifyBody).items
        } catch (_: Exception) {
            emptyList()
        }
        val byId = videos.associateBy { it.id }
        for (candidate in ordered) {
            val video = byId[candidate.id.videoId] ?: continue
            val seconds = parseDurationSeconds(video.contentDetails?.duration)
            if (video.status?.embeddable != true) continue
            val privacy = video.status?.privacyStatus
            if (privacy != null && privacy != "public") continue
            if (seconds < FULL_MOVIE_MIN_SECONDS) continue
            if (!isOfficialChannel(video.snippet.channelTitle)) continue
            return FullMovieResult.Found(
                youtubeKey = video.id,
                channelName = video.snippet.channelTitle,
                channelId = video.snippet.channelId,
                durationSeconds = seconds
            )
        }
        return FullMovieResult.NotFound
    }

    private fun getCachedFullMovie(tmdbId: Int): FullMovieResult? {
        val prefs = cachePrefs() ?: return null
        val key = "fullmovie_$tmdbId"
        val savedAt = prefs.getLong("${key}_at", 0L)
        if (savedAt == 0L || System.currentTimeMillis() - savedAt > FULL_MOVIE_CACHE_TTL_MS) {
            return null
        }
        val raw = prefs.getString(key, null) ?: return null
        if (raw == "NONE") return FullMovieResult.NotFound
        return try {
            json.decodeFromString<FullMovieResult.Found>(raw)
        } catch (_: Exception) {
            null
        }
    }

    private fun putCachedFullMovie(tmdbId: Int, result: FullMovieResult) {
        val prefs = cachePrefs() ?: return
        val key = "fullmovie_$tmdbId"
        val raw = when (result) {
            is FullMovieResult.Found -> try {
                json.encodeToString(FullMovieResult.Found.serializer(), result)
            } catch (_: Exception) {
                return
            }
            FullMovieResult.NotFound -> "NONE"
        }
        prefs.edit().putString(key, raw)
            .putLong("${key}_at", System.currentTimeMillis()).apply()
    }

    // ------------------------------------------------------------------
    // Artists
    // ------------------------------------------------------------------

    /** Official artist profiles for the Top Artists row (1 unit, cached). */
    fun topArtists(topSongs: List<ReleaseItem>): List<MusicArtist> {
        getCachedArtists("top_artists", GENRE_TTL_MS)?.let { return it }
        val channelIds = topSongs.mapNotNull { it.youtubeChannelId }.distinct().take(12)
        if (channelIds.isEmpty()) {
            // Fallback: distinct artists of the top songs, song art as photo.
            return topSongs.distinctBy { it.subtitle }.take(10).map { song ->
                MusicArtist(
                    id = "yt-artist-${song.subtitle}",
                    name = song.subtitle,
                    imageUrl = song.posterUrl
                )
            }
        }
        val artists = getChannels(channelIds).map { channel ->
            MusicArtist(
                id = channel.id,
                name = channel.snippet.title,
                imageUrl = bestThumb(channel.snippet.thumbnails),
                followers = formatFollowers(channel.statistics?.subscriberCount)
            )
        }
        if (artists.isNotEmpty()) putCachedArtists("top_artists", artists)
        return artists
    }

    /** Channel details for up to 50 ids (1 unit, cached 24 h). */
    private fun getChannels(channelIds: List<String>): List<YtChannel> {
        if (channelIds.isEmpty()) return emptyList()
        val key = "channels_" + channelIds.sorted().joinToString(",").hashCode()
        getCachedChannels(key, GENRE_TTL_MS)?.let { return it }
        val body = get(
            "/channels",
            "part" to "snippet,statistics,contentDetails",
            "id" to channelIds.joinToString(",")
        ) ?: return emptyList()
        val items = try {
            json.decodeFromString<YtChannelsResponse>(body).items
        } catch (_: Exception) {
            emptyList()
        }
        if (items.isNotEmpty()) putCachedChannels(key, items)
        return items
    }

    /**
     * Newest videos from one channel's uploads playlist — pages through
     * the playlist (1 unit per 50-item page) until [max] videos are
     * collected or the playlist ends, so a channel opens FULLY. The
     * uploads playlist belongs to one channel only; nothing from any
     * other channel can appear in it.
     */
    private fun uploadsVideos(playlistId: String, max: Int): List<ReleaseItem> {
        val all = mutableListOf<ReleaseItem>()
        var pageToken: String? = null
        while (all.size < max) {
            val params = mutableListOf(
                "part" to "snippet,contentDetails",
                "playlistId" to playlistId,
                "maxResults" to minOf(50, max - all.size).toString()
            )
            if (pageToken != null) params += "pageToken" to pageToken
            val body = get("/playlistItems", *params.toTypedArray()) ?: break
            val response = try {
                json.decodeFromString<YtPlaylistItemsResponse>(body)
            } catch (_: Exception) {
                break
            }
            all += response.items.mapNotNull { it.toReleaseItem() }
            pageToken = response.nextPageToken
            if (pageToken.isNullOrBlank()) break
        }
        return all
    }

    // ------------------------------------------------------------------
    // Search (100 units a call — cached, budget-guarded)
    // ------------------------------------------------------------------

    private fun searchVideos(
        query: String,
        order: String,
        maxResults: Int,
        regionCode: String? = null
    ): List<ReleaseItem> {
        if (!trySpendSearch()) return emptyList()
        val params = mutableListOf(
            "part" to "snippet",
            "type" to "video",
            "videoCategoryId" to MUSIC_CATEGORY_ID,
            "q" to query,
            "order" to order,
            "maxResults" to maxResults.toString()
        )
        if (!regionCode.isNullOrBlank()) params += "regionCode" to regionCode
        val body = get("/search", *params.toTypedArray()) ?: return emptyList()
        val items = try {
            json.decodeFromString<YtSearchResponse>(body).items
                .mapNotNull { it.toReleaseItem() }
        } catch (_: Exception) {
            emptyList()
        }
        // Prefer official artist channels ("- Topic", VEVO, Official);
        // fall back to the raw results when none match.
        val official = items.filter { isOfficialChannel(it.subtitle) }
        return if (official.isNotEmpty()) official else items
    }

    /** True when the channel name looks like an official artist channel. */
    private fun isOfficialChannel(channelTitle: String): Boolean {
        val t = channelTitle.trim()
        return t.endsWith("- Topic", ignoreCase = true) ||
            t.contains("VEVO", ignoreCase = true) ||
            t.contains("Official", ignoreCase = true)
    }

    /** Lowercase, letters/digits/spaces only — for exact-title matching. */
    private fun normalizeTitle(text: String): String =
        text.lowercase(Locale.US)
            .replace("[^a-z0-9 ]".toRegex(), "")
            .replace("\\s+".toRegex(), " ")
            .trim()

    /** Per-device daily search budget (search.list = 100 units a call). */
    private fun trySpendSearch(): Boolean {
        val prefs = appContext?.getSharedPreferences(QUOTA_PREFS, Context.MODE_PRIVATE)
            ?: return true // No context (tests) — allow the call.
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val spent = if (prefs.getString("date", "") == today) {
            prefs.getInt("spent", 0)
        } else {
            0
        }
        if (spent + SEARCH_UNIT_COST > DAILY_SEARCH_BUDGET) return false
        prefs.edit()
            .putString("date", today)
            .putInt("spent", spent + SEARCH_UNIT_COST)
            .apply()
        return true
    }

    // ------------------------------------------------------------------
    // HTTP + mapping
    // ------------------------------------------------------------------

    private fun get(path: String, vararg params: Pair<String, String>): String? {
        if (!isConfigured) return null
        return try {
            val url = (BASE + path).toHttpUrl().newBuilder()
                .addQueryParameter("key", apiKey)
                .apply { params.forEach { (k, v) -> addQueryParameter(k, v) } }
                .build()
            val request = Request.Builder().url(url).get().build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) response.body?.string()
                else {
                    // Patch 33 — record the failure instead of
                    // silently returning null: a non-2xx is data
                    // the error message needs.
                    lastFailure = "HTTP ${response.code}"
                    null
                }
            }
        } catch (e: Exception) {
            lastFailure = e.javaClass.simpleName
            null
        }
    }

    private fun YtVideo.toReleaseItem(): ReleaseItem = ReleaseItem(
        id = "yt-${id}",
        kind = ReleaseKind.MUSIC_SONG,
        title = snippet.title,
        subtitle = snippet.channelTitle,
        posterUrl = bestThumb(snippet.thumbnails),
        releaseDate = snippet.publishedAt.take(10),
        youtubeKey = id,
        youtubeChannelId = snippet.channelId
    )

    private fun YtPlaylistItem.toReleaseItem(): ReleaseItem? {
        val videoId = snippet.resourceId?.videoId
            ?: contentDetails?.videoId
            ?: return null
        return ReleaseItem(
            id = "yt-$videoId",
            kind = ReleaseKind.MUSIC_SONG,
            title = snippet.title,
            subtitle = snippet.channelTitle,
            posterUrl = bestThumb(snippet.thumbnails),
            releaseDate = snippet.publishedAt.take(10),
            youtubeKey = videoId,
            youtubeChannelId = snippet.channelId
        )
    }

    private fun YtSearchItem.toReleaseItem(): ReleaseItem? {
        val videoId = id.videoId ?: return null
        return ReleaseItem(
            id = "yt-$videoId",
            kind = ReleaseKind.MUSIC_SONG,
            title = snippet.title,
            subtitle = snippet.channelTitle,
            posterUrl = bestThumb(snippet.thumbnails),
            releaseDate = snippet.publishedAt.take(10),
            youtubeKey = videoId,
            youtubeChannelId = snippet.channelId
        )
    }

    private fun bestThumb(t: YtThumbnails?): String? =
        t?.high?.url ?: t?.medium?.url ?: t?.default?.url

    /** ISO 8601 duration ("PT1H2M3S", "PT4M13S", "PT45S") -> "1:02:03" / "4:13". */
    fun parseDuration(iso: String?): String {
        if (iso.isNullOrBlank()) return ""
        val match = Regex("PT(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?").find(iso)
            ?: return ""
        val h = match.groupValues[1].toIntOrNull() ?: 0
        val m = match.groupValues[2].toIntOrNull() ?: 0
        val s = match.groupValues[3].toIntOrNull() ?: 0
        return if (h > 0) {
            "$h:%02d:%02d".format(m, s)
        } else {
            "$m:%02d".format(s)
        }
    }

    /** "1234567" -> "1.2M views"; "1234" -> "1,234 views". */
    fun formatViews(raw: String?): String {
        val count = raw?.toLongOrNull() ?: return ""
        return when {
            count >= 1_000_000_000 -> "%.1fB views".format(count / 1_000_000_000.0)
            count >= 1_000_000 -> "%.1fM views".format(count / 1_000_000.0)
            count >= 1_000 -> "%,d views".format(count)
            else -> "$count views"
        }
    }

    /** "1234567" -> "1.2M"; used under artist avatars. */
    private fun formatFollowers(raw: String?): String {
        val count = raw?.toLongOrNull() ?: return ""
        return when {
            count >= 1_000_000 -> "%.1fM".format(count / 1_000_000.0)
            count >= 1_000 -> "%.1fK".format(count / 1_000.0)
            else -> count.toString()
        }
    }

    // ------------------------------------------------------------------
    // Disk cache (SharedPreferences JSON, per key with a timestamp)
    // ------------------------------------------------------------------

    private fun cachePrefs() =
        appContext?.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)

    private fun getCachedSongs(key: String, ttlMs: Long): List<ReleaseItem>? {
        val prefs = cachePrefs() ?: return null
        val savedAt = prefs.getLong("${key}_at", 0L)
        if (savedAt == 0L || System.currentTimeMillis() - savedAt > ttlMs) return null
        val raw = prefs.getString(key, null) ?: return null
        return try {
            json.decodeFromString<List<ReleaseItem>>(raw)
        } catch (_: Exception) {
            null
        }
    }

    private fun putCachedSongs(key: String, items: List<ReleaseItem>) {
        val prefs = cachePrefs() ?: return
        try {
            prefs.edit()
                .putString(key, json.encodeToString(ListSerializer(ReleaseItem.serializer()), items))
                .putLong("${key}_at", System.currentTimeMillis())
                .apply()
        } catch (_: Exception) {
        }
    }

    private fun getCachedArtists(key: String, ttlMs: Long): List<MusicArtist>? {
        val prefs = cachePrefs() ?: return null
        val savedAt = prefs.getLong("${key}_at", 0L)
        if (savedAt == 0L || System.currentTimeMillis() - savedAt > ttlMs) return null
        val raw = prefs.getString(key, null) ?: return null
        return try {
            json.decodeFromString<List<MusicArtist>>(raw)
        } catch (_: Exception) {
            null
        }
    }

    private fun putCachedArtists(key: String, items: List<MusicArtist>) {
        val prefs = cachePrefs() ?: return
        try {
            prefs.edit()
                .putString(key, json.encodeToString(ListSerializer(MusicArtist.serializer()), items))
                .putLong("${key}_at", System.currentTimeMillis())
                .apply()
        } catch (_: Exception) {
        }
    }

    private fun getCachedChannels(key: String, ttlMs: Long): List<YtChannel>? {
        val prefs = cachePrefs() ?: return null
        val savedAt = prefs.getLong("${key}_at", 0L)
        if (savedAt == 0L || System.currentTimeMillis() - savedAt > ttlMs) return null
        val raw = prefs.getString(key, null) ?: return null
        return try {
            json.decodeFromString<List<YtChannel>>(raw)
        } catch (_: Exception) {
            null
        }
    }

    private fun putCachedChannels(key: String, items: List<YtChannel>) {
        val prefs = cachePrefs() ?: return
        try {
            prefs.edit()
                .putString(key, json.encodeToString(ListSerializer(YtChannel.serializer()), items))
                .putLong("${key}_at", System.currentTimeMillis())
                .apply()
        } catch (_: Exception) {
        }
    }

    private val GENRE_QUERIES = mapOf(
        "Pakistani" to "pakistani songs official music video",
        "Bollywood" to "bollywood songs official music video",
        "Punjabi" to "punjabi songs official music video",
        "Pop" to "pop music official video",
        "Hip-Hop/Rap" to "hip hop rap official music video",
        "Rock" to "rock official music video",
        "R&B/Soul" to "r&b soul official music video",
        "Dance" to "dance music official video",
        "Electronic" to "electronic music official video",
        "Latin" to "latin music official video",
        "Country" to "country music official video",
        "K-Pop" to "k-pop official music video"
    )

    /** Region for the regional genres — search is restricted to that
     *  region so the row shows songs from there, not global results. */
    private val GENRE_REGIONS = mapOf(
        "Pakistani" to "PK",
        "Punjabi" to "PK",
        "Bollywood" to "IN"
    )
}

/** Top songs + artists + new releases, fetched in one cheap pass.
 *  [topPakistan] / [topIndia] are the Pakistan and India music charts
 *  (same 1-unit most-popular call, region PK / IN). */
data class MusicHomeData(
    val topSongs: List<ReleaseItem>,
    val artists: List<MusicArtist>,
    val newReleases: List<ReleaseItem>,
    val topPakistan: List<ReleaseItem> = emptyList(),
    val topIndia: List<ReleaseItem> = emptyList()
)

/** Metadata shown above the in-app player (videos.list, 1 unit). */
data class YouTubeVideoDetail(
    val title: String,
    val channelTitle: String,
    val thumbnailUrl: String?,
    val durationText: String,
    val viewCountText: String,
    val publishedAt: String,
    /** Null when the status part was not returned (no API key): unknown — play anyway. */
    val embeddable: Boolean? = null
)

// ---------------------------------------------------------------------------
// YouTube Data API v3 response models (only the fields the app reads)
// ---------------------------------------------------------------------------

@Serializable
data class YtThumb(val url: String = "")

@Serializable
data class YtThumbnails(
    val default: YtThumb? = null,
    val medium: YtThumb? = null,
    val high: YtThumb? = null
)

@Serializable
data class YtSnippet(
    val title: String = "",
    @SerialName("channelId") val channelId: String = "",
    @SerialName("channelTitle") val channelTitle: String = "",
    @SerialName("publishedAt") val publishedAt: String = "",
    val thumbnails: YtThumbnails? = null,
    val description: String = ""
)

@Serializable
data class YtContentDetails(val duration: String? = null)

@Serializable
data class YtStatistics(
    @SerialName("viewCount") val viewCount: String? = null,
    @SerialName("subscriberCount") val subscriberCount: String? = null
)

@Serializable
data class YtVideoStatus(
    val embeddable: Boolean = false,
    @SerialName("privacyStatus") val privacyStatus: String? = null
)

@Serializable
data class YtVideo(
    val id: String = "",
    val snippet: YtSnippet = YtSnippet(),
    val contentDetails: YtContentDetails? = null,
    val statistics: YtStatistics? = null,
    val status: YtVideoStatus? = null
)

@Serializable
data class YtVideosResponse(val items: List<YtVideo> = emptyList())

@Serializable
data class YtRelatedPlaylists(val uploads: String? = null)

@Serializable
data class YtChannelContentDetails(val relatedPlaylists: YtRelatedPlaylists? = null)

@Serializable
data class YtChannel(
    val id: String = "",
    val snippet: YtSnippet = YtSnippet(),
    val statistics: YtStatistics? = null,
    val contentDetails: YtChannelContentDetails? = null
)

@Serializable
data class YtChannelsResponse(val items: List<YtChannel> = emptyList())

@Serializable
data class YtResourceId(@SerialName("videoId") val videoId: String? = null)

@Serializable
data class YtPlaylistSnippet(
    val title: String = "",
    @SerialName("channelId") val channelId: String = "",
    @SerialName("channelTitle") val channelTitle: String = "",
    @SerialName("publishedAt") val publishedAt: String = "",
    val thumbnails: YtThumbnails? = null,
    val resourceId: YtResourceId? = null
)

@Serializable
data class YtPlaylistContentDetails(@SerialName("videoId") val videoId: String? = null)

@Serializable
data class YtPlaylistItem(
    val snippet: YtPlaylistSnippet = YtPlaylistSnippet(),
    val contentDetails: YtPlaylistContentDetails? = null
)

@Serializable
data class YtPlaylistItemsResponse(
    val items: List<YtPlaylistItem> = emptyList(),
    @SerialName("nextPageToken") val nextPageToken: String? = null
)

@Serializable
data class YtSearchId(
    @SerialName("videoId") val videoId: String? = null,
    @SerialName("channelId") val channelId: String? = null
)

@Serializable
data class YtSearchItem(
    val id: YtSearchId = YtSearchId(),
    val snippet: YtSnippet = YtSnippet()
)

@Serializable
data class YtSearchResponse(val items: List<YtSearchItem> = emptyList())
