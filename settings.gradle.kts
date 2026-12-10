pluginManagement {
    repositories {
        google()
        // The Android/Kotlin plugin graphs also resolve artifacts hosted on Maven Central.
        // Use the same Google-hosted mirror here as dependencyResolutionManagement to
        // reduce transient Central throttling during clean CI setup.
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Keep the same fallback mirror as the standalone Crimson build.
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
        mavenCentral()
    }
}

rootProject.name = "Crimson"
include(":app", ":focus-fixture")
project(":app").projectDir = file("crimson/app")
project(":focus-fixture").projectDir = file("crimson/focus-fixture")
