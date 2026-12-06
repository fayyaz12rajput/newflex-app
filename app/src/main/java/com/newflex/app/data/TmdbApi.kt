package com.newflex.app.data

import com.newflex.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * TMDB (The Movie Database) — free public API for movies & TV.
 * The free API key goes in BuildConfig.TMDB_API_KEY (see app/build.gradle.kts).
 * Until a real key is added, [isConfigured] is false and the app shows a
 * friendly notice instead of movie/TV lists. Music does not need this key.
 */
object TmdbApi {
    private const val BASE = "https://api.themoviedb.org/3"
    private const val PLACEHOLDER = "YOUR_TMDB_API_KEY"

    val apiKey: String get() = BuildConfig.TMDB_API_KEY
    val isConfigured: Boolean
        get() = apiKey.isNotBlank() && apiKey != PLACEHOLDER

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

    /** Country for "where to watch" providers — the phone's country, else US. */
    val region: String
        get() = Locale.getDefault().country.takeIf { it.isNotBlank() } ?: "US"

    private fun get(path: String, vararg params: Pair<String, String>): String? {
        if (!isConfigured) return null
        return try {
            val url = (BASE + path).toHttpUrl().newBuilder()
                .addQueryParameter("api_key", apiKey)
                .addQueryParameter("language", "en-US")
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

    private fun titles(path: String, vararg params: Pair<String, String>): List<TmdbTitle> {
        val body = get(path, *params) ?: return emptyList()
        return try {
            json.decodeFromString<TmdbPaged>(body).results
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Today's date as yyyy-MM-dd in the device's local time zone. */
    fun todayIso(): String =
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())

    /** Movies whose release date is today (TMDB discover). */
    fun moviesReleasedToday(): List<TmdbTitle> {
        val today = todayIso()
        return titles(
            "/discover/movie",
            "primary_release_date.gte" to today,
            "primary_release_date.lte" to today,
            "sort_by" to "popularity.desc",
            "include_adult" to "false"
        )
    }

    // New releases & discovery — these refresh from TMDB on every load, so a
    // film released in 2028 appears automatically once TMDB lists it.
    fun trendingMovies(): List<TmdbTitle> = titles("/trending/movie/week")
    fun trendingTv(): List<TmdbTitle> = titles("/trending/tv/week")
    fun nowPlayingMovies(): List<TmdbTitle> = titles("/movie/now_playing")
    fun upcomingMovies(): List<TmdbTitle> = titles("/movie/upcoming")
    fun popularMovies(): List<TmdbTitle> = titles("/movie/popular")
    fun popularMovies(page: Int): List<TmdbTitle> =
        titles("/movie/popular", "page" to page.toString())
    fun topRatedMovies(): List<TmdbTitle> = titles("/movie/top_rated")
    fun topRatedMovies(page: Int): List<TmdbTitle> =
        titles("/movie/top_rated", "page" to page.toString())
    fun airingTodayTv(): List<TmdbTitle> = titles("/tv/airing_today")
    fun onTheAirTv(): List<TmdbTitle> = titles("/tv/on_the_air")
    fun popularTv(): List<TmdbTitle> = titles("/tv/popular")
    fun popularTv(page: Int): List<TmdbTitle> =
        titles("/tv/popular", "page" to page.toString())
    fun topRatedTv(): List<TmdbTitle> = titles("/tv/top_rated")
    fun topRatedTv(page: Int): List<TmdbTitle> =
        titles("/tv/top_rated", "page" to page.toString())

    /** Movies of one genre, most popular first (TMDB discover). */
    fun discoverMovies(genreId: Int, page: Int = 1): List<TmdbTitle> = titles(
        "/discover/movie",
        "with_genres" to genreId.toString(),
        "sort_by" to "popularity.desc",
        "include_adult" to "false",
        "page" to page.toString()
    )

    /** TV shows of one genre, most popular first (TMDB discover). */
    fun discoverTv(genreId: Int, page: Int = 1): List<TmdbTitle> = titles(
        "/discover/tv",
        "with_genres" to genreId.toString(),
        "sort_by" to "popularity.desc",
        "include_adult" to "false",
        "page" to page.toString()
    )

    /** Top-billed cast of a movie, in billing order. */
    fun movieCredits(id: Int): List<TmdbCastMember> {
        val body = get("/movie/$id/credits") ?: return emptyList()
        return try { json.decodeFromString<TmdbCredits>(body).cast } catch (_: Exception) { emptyList() }
    }

    /** Top-billed cast of a TV show, in billing order. */
    fun tvCredits(id: Int): List<TmdbCastMember> {
        val body = get("/tv/$id/credits") ?: return emptyList()
        return try { json.decodeFromString<TmdbCredits>(body).cast } catch (_: Exception) { emptyList() }
    }

    /** Backdrops + posters of a movie (image gallery). */
    fun movieImages(id: Int): List<String> {
        val body = get("/movie/$id/images") ?: return emptyList()
        return try {
            val parsed = json.decodeFromString<TmdbImages>(body)
            (parsed.backdrops.take(8) + parsed.posters.take(6)).map { it.url() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Backdrops + posters of a TV show (image gallery). */
    fun tvImages(id: Int): List<String> {
        val body = get("/tv/$id/images") ?: return emptyList()
        return try {
            val parsed = json.decodeFromString<TmdbImages>(body)
            (parsed.backdrops.take(8) + parsed.posters.take(6)).map { it.url() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Most popular people (actors) right now. */
    fun popularPeople(page: Int = 1): List<TmdbPerson> {
        val body = get("/person/popular", "page" to page.toString()) ?: return emptyList()
        return try {
            json.decodeFromString<TmdbPeoplePage>(body).results
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** One person's profile: photo, biography, birthday, birthplace. */
    fun personDetail(id: Int): TmdbPersonDetail? {
        val body = get("/person/$id") ?: return null
        return try { json.decodeFromString<TmdbPersonDetail>(body) } catch (_: Exception) { null }
    }

    /** Movies a person is known for (cast credits, most popular first). */
    fun personMovieCredits(id: Int): List<TmdbPersonCredit> {
        val body = get("/person/$id/movie_credits") ?: return emptyList()
        return try {
            json.decodeFromString<TmdbPersonCredits>(body).cast
                .sortedByDescending { it.voteCount ?: 0 }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** TV shows a person is known for (cast credits, most popular first). */
    fun personTvCredits(id: Int): List<TmdbPersonCredit> {
        val body = get("/person/$id/tv_credits") ?: return emptyList()
        return try {
            json.decodeFromString<TmdbPersonCredits>(body).cast
                .sortedByDescending { it.voteCount ?: 0 }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun search(query: String): List<TmdbTitle> {
        if (query.isBlank()) return emptyList()
        return titles("/search/multi", "query" to query, "include_adult" to "false")
    }

    fun movieDetail(id: Int): TmdbDetail? {
        val body = get("/movie/$id") ?: return null
        return try { json.decodeFromString<TmdbDetail>(body) } catch (_: Exception) { null }
    }

    fun tvDetail(id: Int): TmdbDetail? {
        val body = get("/tv/$id") ?: return null
        return try { json.decodeFromString<TmdbDetail>(body) } catch (_: Exception) { null }
    }

    fun movieVideos(id: Int): List<TmdbVideo> {
        val body = get("/movie/$id/videos") ?: return emptyList()
        return try { json.decodeFromString<TmdbVideos>(body).results } catch (_: Exception) { emptyList() }
    }

    fun tvVideos(id: Int): List<TmdbVideo> {
        val body = get("/tv/$id/videos") ?: return emptyList()
        return try { json.decodeFromString<TmdbVideos>(body).results } catch (_: Exception) { emptyList() }
    }

    /** Legal streaming providers (flatrate / rent / buy / free) for one title. */
    fun watchProviders(kind: String, id: Int): List<ProviderInfo> {
        val body = get("/$kind/$id/watch/providers") ?: return emptyList()
        return try {
            val parsed = json.decodeFromString<TmdbProvidersResponse>(body)
            val country = parsed.results[region] ?: parsed.results["US"] ?: return emptyList()
            val seen = LinkedHashSet<String>()
            val out = ArrayList<ProviderInfo>()
            fun addAll(list: List<TmdbProvider>, label: String) {
                for (p in list) {
                    if (seen.add(p.name)) {
                        out.add(ProviderInfo("$label: ${p.name}", p.logoUrl()))
                    }
                }
            }
            addAll(country.flatrate, "Stream")
            addAll(country.free, "Free")
            addAll(country.ads, "Free with ads")
            addAll(country.rent, "Rent")
            addAll(country.buy, "Buy")
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Latest trailers: official YouTube trailers of trending movies & TV.
     * The trending lists are passed in (already fetched by the caller)
     * so they are not fetched a second time, and the per-title
     * /videos calls run in parallel. The old version fetched trending
     * again and then looped the titles one after another — up to 14
     * network calls in a row — which made this the slowest call on
     * Home and gated the whole first paint (patch 25).
     */
    suspend fun latestTrailers(
        trendingMovies: List<TmdbTitle>,
        trendingTv: List<TmdbTitle>
    ): List<TrailerItem> = coroutineScope {
        val candidates = (trendingMovies.take(8) + trendingTv.take(6))
            .distinctBy { it.id }
        val deferred = candidates.map { t ->
            async(Dispatchers.IO) {
                val videos = if ((t.mediaType ?: "").lowercase() == "tv" || t.name != null && t.title == null) {
                    tvVideos(t.id)
                } else {
                    movieVideos(t.id)
                }
                val trailer = videos.firstOrNull { it.site == "YouTube" && it.type == "Trailer" }
                    ?: videos.firstOrNull { it.site == "YouTube" }
                    ?: return@async null
                TrailerItem(
                    id = "${t.id}-${trailer.key}",
                    title = "${t.displayTitle} — ${trailer.name}",
                    youtubeKey = trailer.key,
                    posterUrl = t.backdropUrl() ?: t.posterUrl(),
                    releaseDate = t.displayDate
                )
            }
        }
        deferred.awaitAll().filterNotNull().take(12)
    }
}

fun TmdbTitle.toReleaseItem(kind: ReleaseKind): ReleaseItem = ReleaseItem(
    id = id.toString(),
    kind = kind,
    title = displayTitle,
    posterUrl = posterUrl(),
    backdropUrl = backdropUrl(),
    releaseDate = displayDate,
    rating = voteAverage,
    ratingCount = voteCount,
    overview = overview ?: ""
)

fun TmdbDetail.toReleaseItem(kind: ReleaseKind): ReleaseItem = ReleaseItem(
    id = id.toString(),
    kind = kind,
    title = displayTitle,
    posterUrl = posterUrl(),
    backdropUrl = backdropUrl(),
    releaseDate = displayDate,
    rating = voteAverage,
    ratingCount = voteCount,
    overview = overview ?: "",
    genres = genres.map { it.name }
)
