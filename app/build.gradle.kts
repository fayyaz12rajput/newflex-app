plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Firebase Analytics (Google services plugin) — applied only when the
// Firebase config file exists, so the build stays green without it.
// google-services.json is committed in app/ for the "New Flex" Firebase
// project (new-flex-98d76), linked to the GA4 property G-SGW0T0SS90.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

android {
    namespace = "com.newflex.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.newflex.app"
        minSdk = 24
        targetSdk = 36
        versionCode = 6
        versionName = "1.6"

        // Free TMDB API key (v3). Get one at themoviedb.org > Settings > API.
        // The key is passed at build time as a Gradle property (-PTMDB_API_KEY=...)
        // from the TMDB_API_KEY GitHub secret, so it never sits in the public repo.
        // Until then, Movies/TV show a friendly notice and Music still works.
        buildConfigField("String", "TMDB_API_KEY", "\"${project.findProperty("TMDB_API_KEY") ?: "YOUR_TMDB_API_KEY"}\"")

        // Spotify is gone — Music is YouTube-only now. The YouTube Data
        // API v3 key is the ONLY source for Music (songs, artists, genres)
        // and for trailer/song metadata on the in-app player. Passed the
        // same way as the TMDB key (-PYOUTUBE_API_KEY=<redacted>
        // from the YOUTUBE_API_KEY GitHub secret, so it never sits in the
        // public repo. The build must NOT fail when it is absent: the
        // default is empty, the music lists stay empty, and videos still
        // play via the embedded YouTube player (playback needs no key).
        // NEVER hardcode any credential value here.
        buildConfigField("String", "YOUTUBE_API_KEY", "\"${project.findProperty("YOUTUBE_API_KEY") ?: ""}\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    // Release signing with a fixed keystore (passed as Gradle properties from
    // GitHub repo secrets). A fixed key makes every release build carry the
    // same signature, so Google Play accepts the AAB/APK as an update to the
    // same app and users keep their accounts and data — no uninstall needed
    // between versions. When the properties are absent (e.g. a local
    // debug build) the release build simply stays unsigned.
    //
    // CI contract: the workflow decodes the release keystore to
    // <repo-root>/release.keystore and passes the keystore credentials as
    // Gradle properties (-PRELEASE_STORE_PASSWORD, -PRELEASE_KEY_ALIAS,
    // -PRELEASE_KEY_PASSWORD). If RELEASE_STORE_FILE is not passed, fall back
    // to that decoded keystore so the release build is signed whenever the
    // keystore is present. Without a signing config, AGP still exits 0 but
    // writes app-release-unsigned.apk instead of app-release.apk, and the
    // upload/publish steps (which expect app-release.apk) fail with
    // "No files were found with the provided path".
    val releaseStoreFile = (project.findProperty("RELEASE_STORE_FILE") as? String)
        ?: if (file("../release.keystore").exists()) "../release.keystore" else null
    if (releaseStoreFile != null) {
        signingConfigs {
            create("release") {
                storeFile = file(releaseStoreFile)
                storePassword = project.findProperty("RELEASE_STORE_PASSWORD") as? String
                keyAlias = project.findProperty("RELEASE_KEY_ALIAS") as? String
                keyPassword = project.findProperty("RELEASE_KEY_PASSWORD") as? String
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (releaseStoreFile != null) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.5")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.5")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3:1.3.0")
    implementation("androidx.compose.material:material-icons-extended:1.7.0")
    implementation("androidx.navigation:navigation-compose:2.7.7")

    // Networking + JSON (TMDB + YouTube Data API)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    // Google Mobile Ads (AdMob banner)
    implementation("com.google.android.gms:play-services-ads:23.0.0")

    // Google User Messaging Platform — consent form for ads (first launch
    // + "Privacy settings" on the Account screen)
    implementation("com.google.android.ump:user-messaging-platform:3.0.0")

// Firebase Analytics — reports app usage into the "New Flex" GA4
// property (same property as the website). Version managed by the
// Firebase BOM; only active when google-services.json is present.
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-analytics-ktx")

    // Firebase backend (patch 26 — full switch from Supabase):
    // Auth for accounts, Firestore for profiles/full-movie cache/
    // reviews/messages. Same BOM version. (Photo upload was removed
    // in patch 28 — there is no Storage backend, so the
    // firebase-storage-ktx dependency is gone too.)
    implementation("com.google.firebase:firebase-auth-ktx")
    implementation("com.google.firebase:firebase-firestore-ktx")
    // Firebase Cloud Messaging push notifications (patch 35 / v1.6).
    // Same BOM; topic "new_releases", sent from Firebase Console.
    implementation("com.google.firebase:firebase-messaging-ktx")
    // Tasks.await() for the blocking Auth/Firestore calls
    // (all backend calls run on Dispatchers.IO).
    implementation("com.google.android.gms:play-services-tasks:18.1.0")

    // Chrome Custom Tabs — website and social links open in real Chrome
    // inside the app. YouTube videos NEVER use this: they play in the
    // app's own embedded player (ui/YouTubePlayerScreen.kt).
    implementation("androidx.browser:browser:1.8.0")

    // Image loading (posters, artwork)
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Daily release alerts (local WorkManager, no FCM server)
    implementation("androidx.work:work-runtime-ktx:2.9.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
