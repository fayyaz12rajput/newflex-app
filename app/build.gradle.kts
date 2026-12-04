plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.newflex.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.newflex.app"
        minSdk = 24
        targetSdk = 36
        versionCode = 3
        versionName = "1.3"

        // Free TMDB API key (v3). Get one at themoviedb.org > Settings > API.
        // The key is passed at build time as a Gradle property (-PTMDB_API_KEY=...)
        // from the TMDB_API_KEY GitHub secret, so it never sits in the public repo.
        // Until then, Movies/TV show a friendly notice and Music still works.
        buildConfigField("String", "TMDB_API_KEY", "\"${project.findProperty("TMDB_API_KEY") ?: "YOUR_TMDB_API_KEY"}\"")

        // Spotify API credentials (Client Credentials flow, no user login).
        // Supplied the same way as the TMDB key (-PSPOTIFY_CLIENT_ID=...,
        // -PSPOTIFY_CLIENT_SECRET=...) from GitHub repo secrets; empty by
        // default, in which case the Music page uses the iTunes data instead.
        // NEVER hardcode any credential value here.
        buildConfigField("String", "SPOTIFY_CLIENT_ID", "\"${project.findProperty("SPOTIFY_CLIENT_ID") ?: ""}\"")
        buildConfigField("String", "SPOTIFY_CLIENT_SECRET", "\"${project.findProperty("SPOTIFY_CLIENT_SECRET") ?: ""}\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    // Release signing with a fixed keystore (passed as Gradle properties from
    // GitHub repo secrets). A fixed key makes every release build carry the
    // same signature, so the app can update itself in place — no uninstall
    // needed between versions. When the properties are absent (e.g. a local
    // debug build) the release build simply stays unsigned.
    val releaseStoreFile = project.findProperty("RELEASE_STORE_FILE") as? String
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

    // Networking + JSON (TMDB + iTunes public APIs)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    // Google Mobile Ads (AdMob banner)
    implementation("com.google.android.gms:play-services-ads:23.0.0")

    // Google User Messaging Platform — consent form for ads (first launch
    // + "Privacy settings" on the Account screen)
    implementation("com.google.android.ump:user-messaging-platform:3.0.0")

    // Chrome Custom Tabs — YouTube videos open in real Chrome inside the app
    implementation("androidx.browser:browser:1.8.0")

    // Image loading (posters, artwork)
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Daily release alerts (local WorkManager, no FCM server)
    implementation("androidx.work:work-runtime-ktx:2.9.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
