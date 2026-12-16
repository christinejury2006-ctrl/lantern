import org.gradle.api.GradleException

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.kapt")
}

// Firebase config is supplied only after the Crimson Android app is registered in the
// shared Firebase project. Keep local/CI builds usable before that provisioning step.
if (file("google-services.json").exists()) apply(plugin = "com.google.gms.google-services")
// Optional: reuse the keystore that signed the copy already installed on the phone, so a new
// build can be installed with "adb install -r" without uninstalling (which would delete the
// library because allowBackup=false). Never committed; no values means the normal debug key.
val installedStore = ((project.findProperty("crimsonStoreFile") as String?)
    ?: System.getenv("CRIMSON_KEYSTORE_FILE"))?.let { file(it) }?.takeIf { it.exists() }
val installedStorePassword = (project.findProperty("crimsonStorePassword") as String?)
    ?: System.getenv("CRIMSON_KEYSTORE_PASSWORD")
val installedKeyAlias = (project.findProperty("crimsonKeyAlias") as String?)
    ?: System.getenv("CRIMSON_KEY_ALIAS")
val installedKeyPassword = (project.findProperty("crimsonKeyPassword") as String?)
    ?: System.getenv("CRIMSON_KEY_PASSWORD")
val reuseInstalledSigning = installedStore != null && !installedStorePassword.isNullOrEmpty() &&
    !installedKeyAlias.isNullOrEmpty() && !installedKeyPassword.isNullOrEmpty()

val googleBooksApiKey = (
    (project.findProperty("crimsonGoogleBooksApiKey") as String?)
        ?: System.getenv("CRIMSON_GOOGLE_BOOKS_API_KEY")
        ?: ""
    ).filter { it.isLetterOrDigit() || it == '-' || it == '_' }


val crimsonVersionCode = providers.gradleProperty("crimsonVersionCode").orNull
    ?.toIntOrNull()
    ?.also { require(it > 0) { "crimsonVersionCode must be a positive integer" } }
    ?: 1
val crimsonVersionName = providers.gradleProperty("crimsonVersionName").orNull
    ?.takeIf { it.isNotBlank() }
    ?: "0.1.0-phase1-dev"

// Release credentials are environment-only so they cannot accidentally enter Gradle
// properties or source control. A release package is deliberately impossible unless all
// four inputs are present and the keystore resolves outside the repository checkout.
val releaseSigningVariables = listOf(
    "CRIMSON_KEYSTORE_PATH",
    "CRIMSON_KEYSTORE_PASSWORD",
    "CRIMSON_KEY_ALIAS",
    "CRIMSON_KEY_PASSWORD",
)
val releaseSigningValues = releaseSigningVariables.associateWith { name ->
    providers.environmentVariable(name).orNull?.takeIf { it.isNotBlank() }
}
val suppliedReleaseSigningVariables = releaseSigningValues.filterValues { it != null }.keys
if (suppliedReleaseSigningVariables.isNotEmpty() && suppliedReleaseSigningVariables.size != releaseSigningVariables.size) {
    throw GradleException(
        "Crimson release signing is only partially configured. Supply all documented environment variables.",
    )
}
val releaseSigningConfigured = suppliedReleaseSigningVariables.size == releaseSigningVariables.size
val releaseKeystore = releaseSigningValues.getValue("CRIMSON_KEYSTORE_PATH")?.let(::file)
if (releaseSigningConfigured) {
    val repositoryPath = rootDir.canonicalFile.toPath()
    val keystorePath = checkNotNull(releaseKeystore).canonicalFile.toPath()
    if (keystorePath.startsWith(repositoryPath)) {
        throw GradleException("The Crimson release keystore must be stored outside the Git checkout.")
    }
}

android {
    namespace = "com.crimsonlibrary.app"
    compileSdk = 34

    defaultConfig {
        // This ID is the installed-app identity. Changing it would break in-place upgrades.
        applicationId = "com.crimsonlibrary.app"
        minSdk = 26
        targetSdk = 34
        versionCode = crimsonVersionCode
        versionName = crimsonVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Optional project API key for Google Books discovery. Empty sends anonymous
        // public-search requests; a key changes quota attribution but does not guarantee
        // relief from a project quota, API restriction, or burst limit. Never committed.
        buildConfigField("String", "GOOGLE_BOOKS_API_KEY", "\"$googleBooksApiKey\"")
    }

    signingConfigs {
        if (releaseSigningConfigured) {
            create("crimsonRelease") {
                storeFile = releaseKeystore
                storePassword = releaseSigningValues.getValue("CRIMSON_KEYSTORE_PASSWORD")
                keyAlias = releaseSigningValues.getValue("CRIMSON_KEY_ALIAS")
                keyPassword = releaseSigningValues.getValue("CRIMSON_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        getByName("release") {
            if (releaseSigningConfigured) {
                signingConfig = signingConfigs.getByName("crimsonRelease")
            }
        }
    }

    compileOptions { isCoreLibraryDesugaringEnabled = true; sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    if (reuseInstalledSigning) {
        signingConfigs {
            create("installed") {
                storeFile = installedStore
                storePassword = installedStorePassword
                keyAlias = installedKeyAlias
                keyPassword = installedKeyPassword
            }
        }
        buildTypes {
            getByName("debug") { signingConfig = signingConfigs.getByName("installed") }
        }
    }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.10" }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

val verifyReleaseSigningConfiguration = tasks.register("verifyReleaseSigningConfiguration") {
    group = "verification"
    description = "Refuses release output unless persistent signing is securely configured."
    doLast {
        if (!releaseSigningConfigured) {
            throw GradleException(
                "Crimson release signing is not configured. Follow docs/crimson/android-signing.md; unsigned release output is forbidden.",
            )
        }
        if (releaseKeystore?.isFile != true) {
            throw GradleException("The configured Crimson release keystore does not exist or is not a regular file.")
        }
    }
}

// AGP's release APK and bundle packaging tasks must pass the same fail-closed check. Debug
// builds remain independent and continue to use Android's disposable debug certificate.
tasks.matching {
    it.name == "packageRelease" || it.name == "signReleaseBundle" || it.name == "packageReleaseBundle"
}.configureEach {
    dependsOn(verifyReleaseSigningConfiguration)
}

dependencies {
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-messaging")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.0.4")
    implementation(platform("androidx.compose:compose-bom:2024.02.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("io.coil-kt:coil-compose:2.6.0")
    implementation("androidx.activity:activity-compose:1.8.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.6.2")
    implementation("com.google.android.gms:play-services-auth:22.0.0")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    implementation("androidx.work:work-runtime-ktx:2.9.0")
    kapt("androidx.room:room-compiler:2.6.1")
    implementation("org.jsoup:jsoup:1.17.2")
    // Read-only RAR/CBR extraction. UnRAR license permits archive handling, but not RAR archiver development.
    implementation("com.github.junrar:junrar:8.1.2")
    implementation("androidx.media3:media3-exoplayer:1.3.1")
    implementation("androidx.media3:media3-session:1.3.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.3")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test:runner:1.5.2")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.2.0")
    implementation("org.readium.kotlin-toolkit:readium-streamer:3.0.0")
    implementation("org.readium.kotlin-toolkit:readium-navigator:3.0.0")
    // PDFium reads native PDF outlines; PdfRenderer remains the page-rendering engine.
    implementation("io.github.oothp:pdfium-android:1.9.5-beta01")
    implementation("androidx.fragment:fragment-ktx:1.6.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.02.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
