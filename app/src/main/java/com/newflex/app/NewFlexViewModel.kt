package com.newflex.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.newflex.app.data.ItunesApi
import com.newflex.app.data.MusicArtist
import com.newflex.app.data.ProviderInfo
import com.newflex.app.data.ReleaseItem
import com.newflex.app.data.ReleaseKind
import com.newflex.app.data.SpotifyApi
import com.newflex.app.data.TmdbApi
import com.newflex.app.data.TmdbCastMember
import com.newflex.app.data.TmdbPerson
import com.newflex.app.data.TmdbPersonDetail
import com.newflex.app.data.TmdbVideo
import com.newflex.app.data.TrailerItem
import com.newflex.app.data.toReleaseItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

    /** True when Spotify client credentials are supplied at build time. */
    val spotifyConfigured: Boolean = SpotifyApi.isConfigured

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
    /** New albums whose Apple Music release date is today (RSS has real dates). */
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

    // ---- Music tab (Spotify-style) ----
    private val _topSongs = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val topSongs: StateFlow<List<ReleaseItem>> = _topSongs.asStateFlow()
    private val _musicLoading = MutableStateFlow(false)
    val musicLoading: StateFlow<Boolean> = _musicLoading.asStateFlow()
    private val _musicArtists = MutableStateFlow<List<MusicArtist>>(emptyList())
    val musicArtists: StateFlow<List<MusicArtist>> = _musicArtists.asStateFlow()
    private val _topAlbums = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val topAlbums: StateFlow<List<ReleaseItem>> = _topAlbums.asStateFlow()
    private val _featuredPlaylists = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val featuredPlaylists: StateFlow<List<ReleaseItem>> = _featuredPlaylists.asStateFlow()

    /** Music genre categories (iTunes genre search). "All" = the top-songs list. */
    val musicGenres: List<String> = listOf(
        "All", "Pop", "Hip-Hop/Rap", "Rock", "R&B/Soul", "Dance",
        "Electronic", "Latin", "Country", "K-Pop"
    )
    private val _musicGenre = MutableStateFlow("All")
    val musicGenre: StateFlow<String> = _musicGenre.asStateFlow()
    private val _genreSongs = MutableStateFlow<List<ReleaseItem>>(emptyList())
    val genreSongs: StateFlow<List<ReleaseItem>> = _genreSongs.asStateFlow()
    private val _genreLoading = MutableStateFlow(false)
    val genreLoading: StateFlow<Boolean> = _genreLoading.asStateFlow()
    private val genreSongsCache = HashMap<String, List<ReleaseItem>>()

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
        viewModelScope.launch {
            _homeLoading.value = true
            _homeError.value = null
            val data = withContext(Dispatchers.IO) {
                coroutineScope {
                    val moviesDef = async { TmdbApi.trendingMovies().map { it.toReleaseItem(ReleaseKind.MOVIE) } }
                    val playingDef = async { TmdbApi.nowPlayingMovies().map { it.toReleaseItem(ReleaseKind.MOVIE) } }
                    val comingDef = async { TmdbApi.upcomingMovies().map { it.toReleaseItem(ReleaseKind.MOVIE) } }
                    val tvDef = async { TmdbApi.trendingTv().map { it.toReleaseItem(ReleaseKind.TV) } }
                    val albumsDef = async { ItunesApi.newReleaseAlbums() }
                    val trailersDef = async { TmdbApi.latestTrailers() }
                    // Extra pages for the 200+ "All Movies" grid, fetched
                    // sequentially inside one task to stay under TMDB limits.
                    val extraDef = async {
                        val list = ArrayList<ReleaseItem>()
                        for (page in 1..5) {
                            list += TmdbApi.popularMovies(page).map { it.toReleaseItem(ReleaseKind.MOVIE) }
                        }
                        for (page in 1..3) {
                            list += TmdbApi.topRatedMovies(page).map { it.toReleaseItem(ReleaseKind.MOVIE) }
                        }
                        list
                    }
                    // Genre rows, fetched sequentially inside one task.
                    val genresDef = async {
                        val rows = ArrayList<Pair<String, List<ReleaseItem>>>()
                        for ((name, genreId) in HOME_GENRES) {
                            val items = TmdbApi.discoverMovies(genreId)
                                .map { it.toReleaseItem(ReleaseKind.MOVIE) }
                            if (items.isNotEmpty()) rows += name to items
                        }
                        rows
                    }
                    val peopleDef = async { TmdbApi.popularPeople().take(10) }
                    HomeData(
                        moviesDef.await(), playingDef.await(), comingDef.await(),
                        tvDef.await(), albumsDef.await(), trailersDef.await(),
                        extraDef.await(), genresDef.await(), peopleDef.await()
                    )
                }
            }
            _trendingMovies.value = data.first
            _nowPlaying.value = data.second
            _upcoming.value = data.third
            _trendingTv.value = data.fourth
            _newAlbums.value = data.fifth
            _trailers.value = data.sixth
            data.fifth.forEach { musicCache[it.id] = it }
            // 100 popular + 60 top rated + 20 trending + 20 now playing +
            // 20 upcoming = 220 max, deduplicated by movie id (200+ in practice).
            _allMovies.value = (data.seventh + data.first + data.second + data.third)
                .distinctBy { it.id }
            _homeGenres.value = data.eighth
            _topPeople.value = data.ninth
            if (!tmdbConfigured && data.first.isEmpty() && data.second.isEmpty()) {
                _homeError.value = "TMDB_API_KEY_MISSING"
            }
            _homeLoading.value = false
            loadTodayReleases()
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
        if (_movieSections.value.isNotEmpty()) return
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
        if (_tvSections.value.isNotEmpty()) return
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

    fun loadMusic() {
        viewModelScope.launch {
            _musicLoading.value = true
            val data = withContext(Dispatchers.IO) {
                coroutineScope {
                    val songsDef = async { ItunesApi.topSongs() }
                    val albumsDef = async { ItunesApi.newReleaseAlbums() }
                    val topAlbumsDef = async { ItunesApi.topAlbums() }
                    val spotifyDef = async {
                        if (!SpotifyApi.isConfigured) return@async null
                        val (releases, artists) = SpotifyApi.newReleasesWithArtists()
                        val topTracks = artists.take(3)
                            .flatMap { SpotifyApi.artistTopTracks(it.id) }
                        val playlists = SpotifyApi.featuredPlaylists()
                        SpotifyMusic(releases, artists, topTracks, playlists)
                    }
                    MusicData(
                        songsDef.await(), albumsDef.await(), topAlbumsDef.await(),
                        spotifyDef.await()
                    )
                }
            }
            val spotify = data.spotify
            _topSongs.value = if (spotify != null && spotify.topTracks.isNotEmpty()) {
                spotify.topTracks
            } else {
                data.songs
            }
            _newAlbums.value = if (spotify != null && spotify.releases.isNotEmpty()) {
                spotify.releases
            } else {
                data.albums
            }
            _topAlbums.value = data.topAlbums
            _featuredPlaylists.value = spotify?.playlists ?: emptyList()
            _musicArtists.value = if (spotify != null && spotify.artists.isNotEmpty()) {
                spotify.artists
            } else {
                // iTunes fallback: distinct artists of the top songs, using
                // the song artwork as the circle photo.
                data.songs.distinctBy { it.subtitle }.take(10).map { song ->
                    MusicArtist(
                        id = "itunes-artist-${song.subtitle}",
                        name = song.subtitle,
                        imageUrl = song.posterUrl
                    )
                }
            }
            (_topSongs.value + _newAlbums.value + _topAlbums.value).forEach { musicCache[it.id] = it }
            _musicLoading.value = false
        }
    }

    /**
     * Loads one genre's songs for the Music screen's category chips
     * (iTunes genre search). "All" shows the top-songs list instead.
     * Genre results are cached, so switching back does not re-fetch.
     */
    fun loadMusicGenre(genre: String) {
        _musicGenre.value = genre
        if (genre == "All") {
            _genreSongs.value = emptyList()
            return
        }
        genreSongsCache[genre]?.let {
            _genreSongs.value = it
            return
        }
        viewModelScope.launch {
            _genreLoading.value = true
            val songs = withContext(Dispatchers.IO) { ItunesApi.topSongsByGenre(genre) }
            genreSongsCache[genre] = songs
            if (_musicGenre.value == genre) {
                _genreSongs.value = songs
            }
            songs.forEach { musicCache[it.id] = it }
            _genreLoading.value = false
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
                        coroutineScope {
                            val videosDef = async { TmdbApi.movieVideos(numericId) }
                            val creditsDef = async { TmdbApi.movieCredits(numericId) }
                            val imagesDef = async { TmdbApi.movieImages(numericId) }
                            val providersDef = async { TmdbApi.watchProviders("movie", numericId) }
                            val videos = videosDef.await()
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
                                providers = providersDef.await(),
                                cast = creditsDef.await().take(15),
                                images = imagesDef.await(),
                                videos = videos.filter { it.site == "YouTube" },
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
                                providers = providersDef.await(),
                                cast = creditsDef.await().take(15),
                                images = imagesDef.await(),
                                videos = videos.filter { it.site == "YouTube" },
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

    private data class HomeData(
        val first: List<ReleaseItem>,
        val second: List<ReleaseItem>,
        val third: List<ReleaseItem>,
        val fourth: List<ReleaseItem>,
        val fifth: List<ReleaseItem>,
        val sixth: List<TrailerItem>,
        val seventh: List<ReleaseItem>,
        val eighth: List<Pair<String, List<ReleaseItem>>>,
        val ninth: List<TmdbPerson>
    )

    private data class MusicData(
        val songs: List<ReleaseItem>,
        val albums: List<ReleaseItem>,
        val topAlbums: List<ReleaseItem>,
        val spotify: SpotifyMusic?
    )

    private data class SpotifyMusic(
        val releases: List<ReleaseItem>,
        val artists: List<MusicArtist>,
        val topTracks: List<ReleaseItem>,
        val playlists: List<ReleaseItem>
    )
}
