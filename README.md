# New Flex — New Releases, All in One Place

New Flex is a native Android app (Kotlin + Jetpack Compose) that shows
information about new entertainment releases: new movies, dramas/TV shows,
music/songs, and videos/trailers. New releases appear automatically after
they release — including future years (e.g. 2028) — because the app reads
live data from public APIs. Nothing is entered by hand.

## Data sources (legal only)

- **TMDB API** (The Movie Database) — movies & TV: trending, now playing,
  upcoming, on-the-air, details, ratings, trailers (YouTube links) and
  legal "where to watch" streaming providers.
- **iTunes Search API + Apple Music RSS feeds** (no key needed) — new music
  releases, top songs, and music search.

The app does NOT copy data from JustWatch or Rotten Tomatoes (no free public
API — partner-only), does NOT scrape them, and does NOT stream or host any
copyrighted movies or music. It shows information and links to legal sources
only.

## TMDB API key (required for movies & TV)

The app is built with a placeholder key, so the Movies/TV sections show a
notice until a free key is added. Music works without any key.

1. Create a free account at https://www.themoviedb.org
2. Go to Settings > API and copy your API Key (v3 auth).
3. In `app/build.gradle.kts`, replace the placeholder:
   `buildConfigField("String", "TMDB_API_KEY", "\"YOUR_TMDB_API_KEY\"")`
   with your key, then rebuild. That is the only change needed.

## Build

Local Gradle build needs a normal network (the sandbox blocks it). The
GitHub Actions workflow (`.github/workflows/build-apk.yml`) builds the debug
APK on every push to `main` and publishes it as GitHub Release v1.0.

- Package: `com.newflex.app`
- Version: 1.0 (versionCode 1)
- Min SDK 24, target SDK 34
- UI language: English

## Launcher icon

The app ships a proper adaptive launcher icon (dark navy background, glowing
play button + "NF") plus legacy PNG icons for mdpi/hdpi/xhdpi/xxhdpi/xxxhdpi,
so the icon shows on the home screen like any normal app.
