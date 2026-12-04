plugins {
    id("com.android.application") version "8.10.0" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
    // Google services plugin — Firebase Analytics (Muhammad's Firebase SDK setup).
    // Muhammad's note listed version 4.3.3; 4.4.2 is the compatible line for
    // AGP 8.10.0. Declared here with apply false; the app module applies it
    // only when app/google-services.json exists (see app/build.gradle.kts).
    id("com.google.gms.google-services") version "4.4.2" apply false
}
