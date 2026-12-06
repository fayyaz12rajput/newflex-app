package com.newflex.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.newflex.app.data.MusicArtist
import com.newflex.app.data.ProviderInfo
import com.newflex.app.data.ReleaseItem
import com.newflex.app.data.ReleaseKind
import com.newflex.app.data.TmdbApi
import com.newflex.app.data.TmdbCastMember
import com.newflex.app.data.TmdbPerson
import com.newflex.app.data.TmdbPersonDetail
import com.newflex.app.data.TmdbVideo
import com.newflex.app.data.TrailerItem
import com.newflex.app.data.YouTubeApi
import com.newflex.app.data.YouTubeApi.FullMovieResult
import com.newflex.app.data.toReleaseItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

data class DetailState(
    val item: ReleaseItem? = null,
    val trailer: TrailerItem? = null,
    val providers: List<ProviderInfo> = emptyList(),
    val cast: List<TmdbCastMember> = emptyList(),
    val images: List<String> = emptyList(),
    val videos: List<TmdbVideo> = emptyList(),
    val budget: Long = 0,
    val revenue: Long = 0,
    val loading: Boolean = false,
    val error: String? = null
)

data class PersonState(
    val person: TmdbPersonDetail? = null,
    val movieCredits: List<ReleaseItem> = emptyList(),
    val tvCredits: List<ReleaseItem> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null
)

/** The core home sections — fetched together and published together,
 *  so Home paints once, complete, with its mix of trending movies,
 *  TV, trailers and new music (patch 25). */
private data class CoreHome(
    val movies: List<ReleaseItem>,
    val playing: List<ReleaseItem>,
    val coming: List<ReleaseItem>,
    val tv: List<ReleaseItem>,
    val albums: List<ReleaseItem>,
    val trailers: List<TrailerItem>
)

/** Genre rows (name to TMDB genre id). */
private val HOME_GENRES = listOf(
    "Action Movies" to 28,
    "Comedy Movies" to 35,
    "Drama Movies" to 18,
    "Romance Movies" to 10749,
    "Horror Movies" to 27,
    "Thriller Movies" to 53,
    "Sci-Fi Movies" to 878,
    "Animation Movies" to 16
)
private val MOVIE_GENRES = listOf(
    "Action Movies" to 28,
    "Comedy Movies" to 35,
    "Drama Movies" to 18,
    "Horror Movies" to 27,
    "Sci-Fi Movies" to 878
)
private val TV_GENRES = listOf(
    "Action & Adventure" to 10759,
    "Comedy Shows" to 35,
    "Drama Shows" to 18,
    "Sci-Fi & Fantasy" to 10765,
    "Crime Shows" to 80,
    "Animation Shows" to 16
)

class NewFlexViewModel : ViewModel() {

    /** False until a real (free) TMDB API key replaces the placeholder. */
    val tmdbConfigured: Boolean = TmdbApi.isConfigured

    /** False until the YOUTUBE_API_KEY repo secret is wired into the build. */
    val youtubeConfigured: Boolean = YouTubeApi.isConfigured

    // ---- Home ----
    private val _homeLoading = MutableStateFlow(false)
    val homeLoading: StateFlow<Boolean> = _homeLoading.asStateFlow()
    private val _trendingMovies = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val trendingMovies: StateFlow<List<ReleaseItem>> = _trendingMovies.asStateFlow()
    private val _nowPlaying = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val nowPlaying: StateFlow<List<ReleaseItem>> = _nowPlaying.asStateFlow()
    private val _upcoming = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val upcoming: StateFlow<List<ReleaseItem>> = _upcoming.asStateFlow()
    private val _trendingTv = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val trendingTv: StateFlow<List<ReleaseItem>> = _trendingTv.asStateFlow()
    private val _newAlbums = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val newAlbums: StateFlow<List<ReleaseItem>> = _newAlbums.asStateFlow()
    private val _trailers = MutableStateFlow<List<TrailerItem>>(emptyList())
    val trailers: StateFlow<List<TrailerItem>> = _trailers.asStateFlow()
    private val _homeError = MutableStateFlow<String?>(null)
    val homeError: StateFlow<String?> = _homeError.asStateFlow()

    /** True once the core home sections have been published together
     *  (see loadHome) — Home only paints after this, so the first
     *  thing on screen is never a lone music row. */
    private val _homeCoreReady = MutableStateFlow(false)
    val homeCoreReady: StateFlow<Boolean> = _homeCoreReady.asStateFlow()

    /** Home loads once per app session — the ViewModel is
     *  activity-scoped, so reopening Home is instant from the
     *  StateFlows instead of refetching every list. Set only after
     *  the core sections publish, so a failed first attempt can
     *  still be retried. */
    private var homeLoaded = false

    /** 200+ movies on Home: popular (5 pages) + top rated (3 pages) +
     *  trending / now playing / upcoming, deduplicated by movie id. */
    private val _allMovies = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val allMovies: StateFlow<List<ReleaseItem>> = _allMovies.asStateFlow()

    /** Genre rows on Home (Action, Comedy, Drama, Romance, Horror, ...). */
    private val _homeGenres = MutableStateFlow<List<Pair<String, List<ReleaseItem>>>>(emptyList())
    val homeGenres: StateFlow<List<Pair<String, List<ReleaseItem>>>> = _homeGenres.asStateFlow()

    /** Top 10 stars (TMDB most popular people) — circles row. */
    private val _topPeople = MutableStateFlow<List<TmdbPerson>>(emptyList())
    val topPeople: StateFlow<List<TmdbPerson>> = _topPeople.asStateFlow()

    // ---- Today's releases (notifications bell + Notifications screen) ----
    private val _todayMovies = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val todayMovies: StateFlow<List<ReleaseItem>> = _todayMovies.asStateFlow()
    private val _todayTv = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val todayTv: StateFlow<List<ReleaseItem>> = _todayTv.asStateFlow()
    /** New music released today (YouTube, by publish date). */
    private val _todayMusic = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val todayMusic: StateFlow<List<ReleaseItem>> = _todayMusic.asStateFlow()
    private val _todayCount = MutableStateFlow(0)
    val todayCount: StateFlow<Int> = _todayCount.asStateFlow()
    private val _todayLoading = MutableStateFlow(false)
    val todayLoading: StateFlow<Boolean> = _todayLoading.asStateFlow()

    // ---- Movies tab: 10 sections ----
    private val _popularMovies = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val popularMovies: StateFlow<List<ReleaseItem>> = _popularMovies.asStateFlow()
    private val _topRatedMovies = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val topRatedMovies: StateFlow<List<ReleaseItem>> = _topRatedMovies.asStateFlow()
    private val _moviesLoading = MutableStateFlow(false)
    val moviesLoading: StateFlow<Boolean> = _moviesLoading.asStateFlow()
    private val _movieSections = MutableStateFlow<List<Pair<String, List<ReleaseItem>>>>(emptyList())
    val movieSections: StateFlow<List<Pair<String, List<ReleaseItem>>>> = _movieSections.asStateFlow()

    // ---- TV tab: 10 sections ----
    private val _airingToday = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val airingToday: StateFlow<List<ReleaseItem>> = _airingToday.asStateFlow()
    private val _popularTv = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val popularTv: StateFlow<List<ReleaseItem>> = _popularTv.asStateFlow()
    private val _topRatedTv = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val topRatedTv: StateFlow<List<ReleaseItem>> = _topRatedTv.asStateFlow()
    private val _tvLoading = MutableStateFlow(false)
    val tvLoading: StateFlow<Boolean> = _tvLoading.asStateFlow()
    private val _tvSections = MutableStateFlow<List<Pair<String, List<ReleaseItem>>>>(emptyList())
    val tvSections: StateFlow<List<Pair<String, List<ReleaseItem>>>> = _tvSections.asStateFlow()

    // ---- Music tab (YouTube only) ----
    private val _topSongs = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val topSongs: StateFlow<List<ReleaseItem>> = _topSongs.asStateFlow()
    /** Pakistan music chart (region PK) — Pakistani songs. */
    private val _topPakistan = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val topPakistan: StateFlow<List<ReleaseItem>> = _topPakistan.asStateFlow()
    /** India music chart (region IN) — Indian / Bollywood songs. */
    private val _topIndia = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val topIndia: StateFlow<List<ReleaseItem>> = _topIndia.asStateFlow()
    private val _musicLoading = MutableStateFlow(false)
    val musicLoading: StateFlow<Boolean> = _musicLoading.asStateFlow()
    private val _musicArtists = MutableStateFlow<List<MusicArtist>>(emptyList())
    val musicArtists: StateFlow<List<MusicArtist>> = _musicArtists.asStateFlow()

    /** Music genre categories — each becomes its own horizontal song row
     *  on the Music screen (no chips). Sourced from YouTube, not iTunes.
     *  Pakistani, Bollywood (Indian) and Punjabi come FIRST so they are
     *  visible at the top of the Moods & Genres shelf. */
    val musicGenres: List<String> = listOf(
        "Pakistani", "Bollywood", "Punjabi",
        "Pop", "Hip-Hop/Rap", "Rock", "R&B/Soul", "Dance",
        "Electronic", "Latin", "Country", "K-Pop"
    )
    /** One horizontal song row per genre, in [musicGenres] order. */
    private val _genreSections = MutableStateFlow<List<Pair<String, List<ReleaseItem>>>>(emptyList())
    val genreSections: StateFlow<List<Pair<String, List<ReleaseItem>>>> = _genreSections.asStateFlow()

    // ---- Search ----
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()
    private val _searchResults = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val searchResults: StateFlow<List<ReleaseItem>> = _searchResults.asStateFlow()
    private val _searching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = _searching.asStateFlow()

    // ---- Detail ----
    private val _detail = MutableStateFlow(DetailState())
    val detail: StateFlow<DetailState> = _detail.asStateFlow()

    // ---- Full movie (movies only) ----
    /** Null = resolving / not started; Found shows "Watch Full Movie". */
    private val _fullMovie = MutableStateFlow<FullMovieResult?>(null)
    val fullMovie: StateFlow<FullMovieResult?> = _fullMovie.asStateFlow()
    private val fullMovieCache = mutableMapOf<Int, FullMovieResult>()

    /**
     * Resolves the official free full movie for one TMDB movie (shared
     * Firestore cache + YouTube search, see YouTubeApi.findFullMovie).
     * Movies only; the result is per-title and cached in memory so
     * re-opening the same detail never resolves twice.
     */
    fun loadFullMovie(tmdbId: Int, title: String, year: String?) {
        viewModelScope.launch {
            fullMovieCache[tmdbId]?.let { _fullMovie.value = it; return@launch }
            _fullMovie.value = null // resolving
            val result = withContext(Dispatchers.IO) {
                YouTubeApi.findFullMovie(tmdbId, title, year)
            }
            fullMovieCache[tmdbId] = result
            _fullMovie.value = result
        }
    }

    // ---- Person profile ----
    private val _person = MutableStateFlow(PersonState())
    val person: StateFlow<PersonState> = _person.asStateFlow()

    /** Music items are kept here so the detail screen can open them by id. */
    private val musicCache = LinkedHashMap<String, ReleaseItem>()

    init {
        loadHome()
        loadMusic()
    }

    fun loadHome() {
        if (homeLoaded) return
        viewModelScope.launch {
            _homeLoading.value = true
            _homeError.value = null
            TmdbApi.clearFailures()
            YouTubeApi.clearFailures()
            try {
                // Every section fetches CONCURRENTLY — no section waits
                // for another — and the core sections are published in
                // ONE batch, so Home paints once, complete, with its
                // mix of trending movies, TV, trailers and new music.
                // Before this, the fast YouTube music list was
                // published on its own (from loadMusic, disk-cached)
                // while the TMDB lists were still travelling, so the
                // first thing on Home was a random music video; and
                // the "All Movies" extra pages and genre rows were
                // fetched one call after another, so rows appeared
                // one by one for minutes on a slow connection.
                //
                // Patch 33 — each section fetches on its own inside a
                // supervisorScope (a slow or failing section can no
                // longer poison the rest), and the whole core fetch is
                // capped at 45s so a stuck connection cannot leave
                // Home on the spinner forever.
                val core = withTimeout(45_000) {
                    withContext(Dispatchers.IO) {
                        supervisorScope {
                            val moviesRawDef = async { runCatching { TmdbApi.trendingMovies() }.getOrDefault(emptyList()) }
                            val playingDef = async { runCatching { TmdbApi.nowPlayingMovies().map { it.toReleaseItem(ReleaseKind.MOVIE) } }.getOrDefault(emptyList()) }
                            val comingDef = async { runCatching { TmdbApi.upcomingMovies().map { it.toReleaseItem(ReleaseKind.MOVIE) } }.getOrDefault(emptyList()) }
                            val tvRawDef = async { runCatching { TmdbApi.trendingTv() }.getOrDefault(emptyList()) }
                            val albumsDef = async { runCatching { YouTubeApi.newReleaseMusic() }.getOrDefault(emptyList()) }
                            // Trailers reuse the trending lists fetched
                            // above — no second trending fetch — and the
                            // per-title /videos calls run in parallel.
                            val trailersDef = async {
                                runCatching {
                                    TmdbApi.latestTrailers(moviesRawDef.await(), tvRawDef.await())
                                }.getOrDefault(emptyList())
                            }
                            val movies = moviesRawDef.await().map { it.toReleaseItem(ReleaseKind.MOVIE) }
                            val playing = playingDef.await()
                            val coming = comingDef.await()
                            val tv = tvRawDef.await().map { it.toReleaseItem(ReleaseKind.TV) }
                            val albums = albumsDef.await()
                            val trailers = trailersDef.await()
                            CoreHome(movies, playing, coming, tv, albums, trailers)
                        }
                    }
                }
                // One atomic publish: every core section appears
                // together — Trending Movies, Now Playing, Coming
                // Soon, Trending TV, Latest Trailers, New Music and
                // the first All Movies rows.
                _trendingMovies.value = core.movies
                _nowPlaying.value = core.playing
                _upcoming.value = core.coming
                _trendingTv.value = core.tv
                _newAlbums.value = core.albums
                _trailers.value = core.trailers
                _allMovies.value = (core.movies + core.playing + core.coming).distinctBy { it.id }
                // Core paints now — the secondary rows arrive after,
                // they must not hold the first paint hostage.
                _homeCoreReady.value = true
                val hasData = core.movies.isNotEmpty() || core.playing.isNotEmpty() ||
                    core.coming.isNotEmpty() || core.tv.isNotEmpty() ||
                    core.albums.isNotEmpty() || core.trailers.isNotEmpty()
                if (!hasData) {
                    // Patch 33 — an all-empty load is a FAILED load,
                    // not a loaded home: do not latch homeLoaded (so
                    // the Retry button can try again) and say so on
                    // screen instead of leaving a black page.
                    _homeError.value = if (!tmdbConfigured) {
                        "TMDB_API_KEY_MISSING"
                    } else {
                        loadFailureMessage()
                    }
                } else {
                    homeLoaded = true
                    core.albums.forEach { musicCache[it.id] = it }
                    // Secondary sections — also fetched in parallel now
                    // (was 8 extra-page calls, then 8 genre calls, one
                    // after another) and published in a second atomic
                    // batch, so they arrive together, soon after the
                    // core paint, instead of row by row. A failure
                    // here is non-fatal: the core home already loaded,
                    // so the extra rows simply stay empty.
                    try {
                        val secondary = withContext(Dispatchers.IO) {
                            coroutineScope {
                                val extraDef = async {
                                    coroutineScope {
                                        val popular = (1..5).map { page ->
                                            async { TmdbApi.popularMovies(page).map { it.toReleaseItem(ReleaseKind.MOVIE) } }
                                        }
                                        val topRated = (1..3).map { page ->
                                            async { TmdbApi.topRatedMovies(page).map { it.toReleaseItem(ReleaseKind.MOVIE) } }
                                        }
                                        (popular + topRated).awaitAll().flatten()
                                    }
                                }
                                val genresDef = async {
                                    coroutineScope {
                                        HOME_GENRES.map { (name, genreId) ->
                                            async {
                                                name to TmdbApi.discoverMovies(genreId)
                                                    .map { it.toReleaseItem(ReleaseKind.MOVIE) }
                                            }
                                        }.awaitAll().filter { it.second.isNotEmpty() }
                                    }
                                }
                                val peopleDef = async { TmdbApi.popularPeople().take(10) }
                                Triple(extraDef.await(), genresDef.await(), peopleDef.await())
                            }
                        }
                        // 100 popular + 60 top rated + 20 trending + 20 now playing +
                        // 20 upcoming = 220 max, deduplicated by movie id (200+ in practice).
                        _allMovies.value = (secondary.first + core.movies + core.playing + core.coming)
                            .distinctBy { it.id }
                        _homeGenres.value = secondary.second
                        _topPeople.value = secondary.third
                    } catch (_: Exception) {
                        // Secondary rows are nice-to-have; leave them empty.
                    }
                }
            } catch (_: TimeoutCancellationException) {
                // Patch 33 — the 45s cap fired: a failed load, not a
                // loaded home; the error card offers a Retry.
                _homeError.value = "Couldn't load — the connection timed out. Check your connection and tap Retry."
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Never leave Home spinning forever on a failed load —
                // show the error card with a Retry button instead.
                _homeError.value = "Couldn't load. Check your connection and tap Retry."
            } finally {
                // Patch 33 — Home paints after every finished load,
                // failed or not, so the error card (not the spinner)
                // is what the user sees on failure.
                _homeCoreReady.value = true
                _homeLoading.value = false
            }
            loadTodayReleases()
        }
    }

    /**
     * Patch 33 — user-facing reason for an all-empty home load, from
     * the last failure each API recorded (if any): no connection vs
     * timed out vs the service itself failing.
     */
    private fun loadFailureMessage(): String {
        val cause = TmdbApi.lastFailure ?: YouTubeApi.lastFailure
        return when {
            cause == null -> "Couldn't load. Check your connection and tap Retry."
            cause.startsWith("HTTP") ->
                "The movie service isn't responding right now. Tap Retry."
            cause.contains("Timeout", ignoreCase = true) ->
                "Couldn't load — the connection timed out. Check your connection and tap Retry."
            cause.contains("UnknownHost", ignoreCase = true) ||
                cause.contains("ConnectException", ignoreCase = true) ->
                "Couldn't connect — check your connection and tap Retry."
            else -> "Couldn't load. Check your connection and tap Retry."
        }
    }

    /**
     * Fetches what released today — exact date match only, capped per list
     * (see ReleaseNotifications.fetchTodayReleases). Runs once per home
     * load — no polling. When nothing released today the lists stay empty
     * and the bell shows no badge.
     */
    fun loadTodayReleases() {
        viewModelScope.launch {
            _todayLoading.value = true
            val releases = withContext(Dispatchers.IO) {
                com.newflex.app.data.ReleaseNotifications.fetchTodayReleases()
            }
            _todayMovies.value = releases.movies
            _todayTv.value = releases.tv
            _todayMusic.value = releases.music
            _todayCount.value = releases.total
            _todayLoading.value = false
        }
    }

    fun loadMovies() {
        // Patch 33 — an all-empty result is a failed load, not a loaded
        // tab: only latch when at least one section has items, so a
        // failed first load can be retried instead of staying blank.
        if (_movieSections.value.any { it.second.isNotEmpty() }) return
        viewModelScope.launch {
            _moviesLoading.value = true
            val sections = withContext(Dispatchers.IO) {
                coroutineScope {
                    val trendingDef = async { TmdbApi.trendingMovies().map { it.toReleaseItem(ReleaseKind.MOVIE) } }
                    val topRatedDef = async {
                        (1..3).flatMap { TmdbApi.topRatedMovies(it) }
                            .map { it.toReleaseItem(ReleaseKind.MOVIE) }
                    }
                    val popularDef = async {
                        (1..5).flatMap { TmdbApi.popularMovies(it) }
                            .map { it.toReleaseItem(ReleaseKind.MOVIE) }
                    }
                    val playingDef = async { TmdbApi.nowPlayingMovies().map { it.toReleaseItem(ReleaseKind.MOVIE) } }
                    val comingDef = async { TmdbApi.upcomingMovies().map { it.toReleaseItem(ReleaseKind.MOVIE) } }
                    val genresDef = async {
                        val rows = ArrayList<Pair<String, List<ReleaseItem>>>()
                        for ((name, genreId) in MOVIE_GENRES) {
                            val items = TmdbApi.discoverMovies(genreId)
                                .map { it.toReleaseItem(ReleaseKind.MOVIE) }
                            if (items.isNotEmpty()) rows += name to items
                        }
                        rows
                    }
                    val trending = trendingDef.await()
                    val topRated = topRatedDef.await()
                    val popular = popularDef.await()
                    val playing = playingDef.await()
                    val coming = comingDef.await()
                    _popularMovies.value = popular
                    _topRatedMovies.value = topRated
                    _nowPlaying.value = playing
                    _upcoming.value = coming
                    listOf(
                        "Trending" to trending,
                        "Top Rated" to topRated,
                        "Popular Movies" to popular,
                        "Now Playing" to playing,
                        "Coming Soon" to coming
                    ) + genresDef.await()
                }
            }
            _movieSections.value = sections
            _moviesLoading.value = false
        }
    }

    fun loadTv() {
        // Patch 33 — same as loadMovies: only latch on real data.
        if (_tvSections.value.any { it.second.isNotEmpty() }) return
        viewModelScope.launch {
            _tvLoading.value = true
            val sections = withContext(Dispatchers.IO) {
                coroutineScope {
                    val airingDef = async { TmdbApi.airingTodayTv().map { it.toReleaseItem(ReleaseKind.TV) } }
                    val popularDef = async {
                        (1..5).flatMap { TmdbApi.popularTv(it) }
                            .map { it.toReleaseItem(ReleaseKind.TV) }
                    }
                    val topRatedDef = async {
                        (1..3).flatMap { TmdbApi.topRatedTv(it) }
                            .map { it.toReleaseItem(ReleaseKind.TV) }
                    }
                    val trendingDef = async { TmdbApi.trendingTv().map { it.toReleaseItem(ReleaseKind.TV) } }
                    val genresDef = async {
                        val rows = ArrayList<Pair<String, List<ReleaseItem>>>()
                        for ((name, genreId) in TV_GENRES) {
                            val items = TmdbApi.discoverTv(genreId)
                                .map { it.toReleaseItem(ReleaseKind.TV) }
                            if (items.isNotEmpty()) rows += name to items
                        }
                        rows
                    }
                    val airing = airingDef.await()
                    val popular = popularDef.await()
                    val topRated = topRatedDef.await()
                    val trending = trendingDef.await()
                    _airingToday.value = airing
                    _popularTv.value = popular
                    _topRatedTv.value = topRated
                    _trendingTv.value = trending
                    listOf(
                        "Airing Today" to airing,
                        "Popular Shows" to popular,
                        "Top Rated" to topRated,
                        "Trending Shows" to trending
                    ) + genresDef.await()
                }
            }
            _tvSections.value = sections
            if (_topPeople.value.isEmpty()) {
                _topPeople.value = withContext(Dispatchers.IO) {
                    TmdbApi.popularPeople().take(10)
                }
            }
            _tvLoading.value = false
        }
    }

    /**
     * Music, YouTube only: top songs, top (official) artists and new
     * releases come from 1-unit calls (most-popular music videos,
     * channels, uploads playlists); the per-genre rows use one cached
     * search each and load after the main sections so the screen fills
     * in fast. Repeat opens are served from the disk cache, so the
     * YouTube quota is barely touched. Tapping a song plays it in the
     * app's own YouTube player (see MainActivity.openDetail).
     */
    fun loadMusic() {
        viewModelScope.launch {
            _musicLoading.value = true
            val home = withContext(Dispatchers.IO) { YouTubeApi.musicHome() }
            _topSongs.value = home.topSongs
            _topPakistan.value = home.topPakistan
            _topIndia.value = home.topIndia
            _musicArtists.value = home.artists
            _newAlbums.value = home.newReleases
            (home.topSongs + home.topPakistan + home.topIndia + home.newReleases)
                .forEach { musicCache[it.id] = it }
            _musicLoading.value = false
            // Genre rows, one cached search each, in section order.
            val sections = withContext(Dispatchers.IO) {
                musicGenres.map { genre ->
                    genre to YouTubeApi.genreSection(genre)
                }.filter { it.second.isNotEmpty() }
            }
            _genreSections.value = sections
            sections.flatMap { it.second }.forEach { musicCache[it.id] = it }
        }
    }

    fun search(query: String) {
        _searchQuery.value = query
        if (query.isBlank()) {
            _searchResults.value = emptyList()
            return
        }
        viewModelScope.launch {
            _searching.value = true
            val results = withContext(Dispatchers.IO) {
                val tmdb = TmdbApi.search(query).map {
                    val kind = if ((it.mediaType ?: "").lowercase() == "tv") ReleaseKind.TV else ReleaseKind.MOVIE
                    it.toReleaseItem(kind)
                }
                val music = YouTubeApi.searchMusic(query)
                music.forEach { musicCache[it.id] = it }
                (tmdb + music).distinctBy { it.id + it.kind.name }
            }
            _searchResults.value = results
            _searching.value = false
        }
    }

    fun loadDetail(kind: ReleaseKind, id: String) {
        viewModelScope.launch {
            _detail.value = DetailState(loading = true)
            _fullMovie.value = null // a stale full-movie must never flash on another title
            val state = withContext(Dispatchers.IO) {
                when (kind) {
                    ReleaseKind.MOVIE -> {
                        val numericId = id.toIntOrNull() ?: return@withContext DetailState(error = "Invalid title")
                        val detail = TmdbApi.movieDetail(numericId)
                            ?: return@withContext DetailState(error = "Could not load this title. Check your connection.")
                        coroutineScope {
                            val videosDef = async { TmdbApi.movieVideos(numericId) }
                            val creditsDef = async { TmdbApi.movieCredits(numericId) }
                            val imagesDef = async { TmdbApi.movieImages(numericId) }
                            val providersDef = async { TmdbApi.watchProviders("movie", numericId) }
                            val videos = videosDef.await()
                            // Patch 31 — prefer the OFFICIAL trailer for the
                            // Watch Trailer button; fall back to any
                            // trailer, then any YouTube video, so the
                            // button never disappears for a title with
                            // no official trailer.
                            val trailer = videos.firstOrNull { it.site == "YouTube" && it.type == "Trailer" && it.official }
                                ?: videos.firstOrNull { it.site == "YouTube" && it.type == "Trailer" }
                                ?: videos.firstOrNull { it.site == "YouTube" }
                            DetailState(
                                item = detail.toReleaseItem(ReleaseKind.MOVIE),
                                trailer = trailer?.let {
                                    TrailerItem(
                                        id = it.key,
                                        title = it.name,
                                        youtubeKey = it.key,
                                        posterUrl = detail.backdropUrl()
                                    )
                                },
                                providers = providersDef.await(),
                                cast = creditsDef.await().take(15),
                                images = imagesDef.await(),
                                // Patch 31 — movie/TV page Videos list: ONLY
                                // official trailers, at most 5. No
                                // teasers, clips or featurettes.
                                videos = videos.filter { it.site == "YouTube" && it.type == "Trailer" && it.official }.take(5),
                                budget = detail.budget,
                                revenue = detail.revenue
                            )
                        }
                    }
                    ReleaseKind.TV -> {
                        val numericId = id.toIntOrNull() ?: return@withContext DetailState(error = "Invalid title")
                        val detail = TmdbApi.tvDetail(numericId)
                            ?: return@withContext DetailState(error = "Could not load this title. Check your connection.")
                        coroutineScope {
                            val videosDef = async { TmdbApi.tvVideos(numericId) }
                            val creditsDef = async { TmdbApi.tvCredits(numericId) }
                            val imagesDef = async { TmdbApi.tvImages(numericId) }
                            val providersDef = async { TmdbApi.watchProviders("tv", numericId) }
                            val videos = videosDef.await()
                            // Patch 31 — prefer the OFFICIAL trailer for the
                            // Watch Trailer button; fall back to any
                            // trailer, then any YouTube video, so the
                            // button never disappears for a title with
                            // no official trailer.
                            val trailer = videos.firstOrNull { it.site == "YouTube" && it.type == "Trailer" && it.official }
                                ?: videos.firstOrNull { it.site == "YouTube" && it.type == "Trailer" }
                                ?: videos.firstOrNull { it.site == "YouTube" }
                            DetailState(
                                item = detail.toReleaseItem(ReleaseKind.TV),
                                trailer = trailer?.let {
                                    TrailerItem(
                                        id = it.key,
                                        title = it.name,
                                        youtubeKey = it.key,
                                        posterUrl = detail.backdropUrl()
                                    )
                                },
                                providers = providersDef.await(),
                                cast = creditsDef.await().take(15),
                                images = imagesDef.await(),
                                // Patch 31 — movie/TV page Videos list: ONLY
                                // official trailers, at most 5. No
                                // teasers, clips or featurettes.
                                videos = videos.filter { it.site == "YouTube" && it.type == "Trailer" && it.official }.take(5),
                                budget = detail.budget,
                                revenue = detail.revenue
                            )
                        }
                    }
                    ReleaseKind.MUSIC_ALBUM, ReleaseKind.MUSIC_SONG -> {
                        val item = musicCache[id]
                            ?: return@withContext DetailState(error = "Could not load this release.")
                        DetailState(item = item)
                    }
                    ReleaseKind.TRAILER -> DetailState(error = "Could not load this title.")
                }
            }
            _detail.value = state
        }
    }

    fun loadPerson(personId: Int) {
        viewModelScope.launch {
            _person.value = PersonState(loading = true)
            val state = withContext(Dispatchers.IO) {
                val detail = TmdbApi.personDetail(personId)
                    ?: return@withContext PersonState(error = "Could not load this person. Check your connection.")
                coroutineScope {
                    val moviesDef = async {
                        TmdbApi.personMovieCredits(personId).map { it.toReleaseItem() }
                    }
                    val tvDef = async {
                        TmdbApi.personTvCredits(personId).map { it.toReleaseItem() }
                    }
                    PersonState(
                        person = detail,
                        movieCredits = moviesDef.await().take(20),
                        tvCredits = tvDef.await().take(20)
                    )
                }
            }
            _person.value = state
        }
    }


}
