package com.newflex.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.newflex.app.data.ItunesApi
import com.newflex.app.data.ProviderInfo
import com.newflex.app.data.ReleaseItem
import com.newflex.app.data.ReleaseKind
import com.newflex.app.data.TmdbApi
import com.newflex.app.data.TrailerItem
import com.newflex.app.data.toReleaseItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DetailState(
    val item: ReleaseItem? = null,
    val trailer: TrailerItem? = null,
    val providers: List<ProviderInfo> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null
)

class NewFlexViewModel : ViewModel() {

    /** False until a real (free) TMDB API key replaces the placeholder. */
    val tmdbConfigured: Boolean = TmdbApi.isConfigured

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

    // ---- Movies tab ----
    private val _popularMovies = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val popularMovies: StateFlow<List<ReleaseItem>> = _popularMovies.asStateFlow()
    private val _topRatedMovies = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val topRatedMovies: StateFlow<List<ReleaseItem>> = _topRatedMovies.asStateFlow()
    private val _moviesLoading = MutableStateFlow(false)
    val moviesLoading: StateFlow<Boolean> = _moviesLoading.asStateFlow()

    // ---- TV tab ----
    private val _airingToday = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val airingToday: StateFlow<List<ReleaseItem>> = _airingToday.asStateFlow()
    private val _popularTv = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val popularTv: StateFlow<List<ReleaseItem>> = _popularTv.asStateFlow()
    private val _topRatedTv = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val topRatedTv: StateFlow<List<ReleaseItem>> = _topRatedTv.asStateFlow()
    private val _tvLoading = MutableStateFlow(false)
    val tvLoading: StateFlow<Boolean> = _tvLoading.asStateFlow()

    // ---- Music tab ----
    private val _topSongs = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val topSongs: StateFlow<List<ReleaseItem>> = _topSongs.asStateFlow()
    private val _musicLoading = MutableStateFlow(false)
    val musicLoading: StateFlow<Boolean> = _musicLoading.asStateFlow()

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

    /** Music items are kept here so the detail screen can open them by id. */
    private val musicCache = LinkedHashMap<String, ReleaseItem>()

    init {
        loadHome()
        loadMusic()
    }

    fun loadHome() {
        viewModelScope.launch {
            _homeLoading.value = true
            _homeError.value = null
            val data = withContext(Dispatchers.IO) {
                val movies = TmdbApi.trendingMovies().map { it.toReleaseItem(ReleaseKind.MOVIE) }
                val playing = TmdbApi.nowPlayingMovies().map { it.toReleaseItem(ReleaseKind.MOVIE) }
                val coming = TmdbApi.upcomingMovies().map { it.toReleaseItem(ReleaseKind.MOVIE) }
                val tv = TmdbApi.trendingTv().map { it.toReleaseItem(ReleaseKind.TV) }
                val albums = ItunesApi.newReleaseAlbums()
                val trailers = TmdbApi.latestTrailers()
                HomeData(movies, playing, coming, tv, albums, trailers)
            }
            _trendingMovies.value = data.first
            _nowPlaying.value = data.second
            _upcoming.value = data.third
            _trendingTv.value = data.fourth
            _newAlbums.value = data.fifth
            _trailers.value = data.sixth
            data.fifth.forEach { musicCache[it.id] = it }
            if (!tmdbConfigured && data.first.isEmpty() && data.second.isEmpty()) {
                _homeError.value = "TMDB_API_KEY_MISSING"
            }
            _homeLoading.value = false
        }
    }

    fun loadMovies() {
        if (_popularMovies.value.isNotEmpty()) return
        viewModelScope.launch {
            _moviesLoading.value = true
            val data = withContext(Dispatchers.IO) {
                TmdbApi.popularMovies().map { it.toReleaseItem(ReleaseKind.MOVIE) } to
                    TmdbApi.topRatedMovies().map { it.toReleaseItem(ReleaseKind.MOVIE) }
            }
            _popularMovies.value = data.first
            _topRatedMovies.value = data.second
            _moviesLoading.value = false
        }
    }

    fun loadTv() {
        if (_popularTv.value.isNotEmpty()) return
        viewModelScope.launch {
            _tvLoading.value = true
            val data = withContext(Dispatchers.IO) {
                Triple(
                    TmdbApi.airingTodayTv().map { it.toReleaseItem(ReleaseKind.TV) },
                    TmdbApi.popularTv().map { it.toReleaseItem(ReleaseKind.TV) },
                    TmdbApi.topRatedTv().map { it.toReleaseItem(ReleaseKind.TV) }
                )
            }
            _airingToday.value = data.first
            _popularTv.value = data.second
            _topRatedTv.value = data.third
            _tvLoading.value = false
        }
    }

    fun loadMusic() {
        viewModelScope.launch {
            _musicLoading.value = true
            val data = withContext(Dispatchers.IO) {
                ItunesApi.topSongs() to ItunesApi.newReleaseAlbums()
            }
            _topSongs.value = data.first
            if (_newAlbums.value.isEmpty()) _newAlbums.value = data.second
            (data.first + data.second).forEach { musicCache[it.id] = it }
            _musicLoading.value = false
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
                val music = ItunesApi.searchSongs(query)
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
            val state = withContext(Dispatchers.IO) {
                when (kind) {
                    ReleaseKind.MOVIE -> {
                        val numericId = id.toIntOrNull() ?: return@withContext DetailState(error = "Invalid title")
                        val detail = TmdbApi.movieDetail(numericId)
                            ?: return@withContext DetailState(error = "Could not load this title. Check your connection.")
                        val videos = TmdbApi.movieVideos(numericId)
                        val trailer = videos.firstOrNull { it.site == "YouTube" && it.type == "Trailer" }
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
                            providers = TmdbApi.watchProviders("movie", numericId)
                        )
                    }
                    ReleaseKind.TV -> {
                        val numericId = id.toIntOrNull() ?: return@withContext DetailState(error = "Invalid title")
                        val detail = TmdbApi.tvDetail(numericId)
                            ?: return@withContext DetailState(error = "Could not load this title. Check your connection.")
                        val videos = TmdbApi.tvVideos(numericId)
                        val trailer = videos.firstOrNull { it.site == "YouTube" && it.type == "Trailer" }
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
                            providers = TmdbApi.watchProviders("tv", numericId)
                        )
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

    private data class HomeData(
        val first: List<ReleaseItem>,
        val second: List<ReleaseItem>,
        val third: List<ReleaseItem>,
        val fourth: List<ReleaseItem>,
        val fifth: List<ReleaseItem>,
        val sixth: List<TrailerItem>
    )
}
