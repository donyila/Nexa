plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val delfanBootstrapUrl: String =
    (project.findProperty("delfanBootstrapUrl") as String?)
        ?: "http://googfilmazappfordownfilmmedis.xyz/app-plus/users.php"

// TVDB credentials come from the build environment or a local (never committed)
// Gradle property. The repository contains no TVDB key or token.
fun buildSecret(envName: String, propertyName: String): String =
    (System.getenv(envName) ?: project.findProperty(propertyName) as String? ?: "").trim()

fun quotedBuildValue(value: String): String =
    "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

// Public OAuth web client ID used by the original OskolKhan app for Google Sign-In.
// It is not a secret. Override it with the Gradle property oskolkhanGoogleWebClientId
// when the operator approves a different client. Never put a client secret here.
val oskolkhanGoogleWebClientId: String =
    (project.findProperty("oskolkhanGoogleWebClientId") as String?)
        ?: "853070906281-662g6ir7rfn38p0lddgq22idjn6tuse9.apps.googleusercontent.com"

val tvdbApiKey = buildSecret("TVDB_API_KEY", "tvdbApiKey")
val tvdbPin = buildSecret("TVDB_PIN", "tvdbPin")
val tvdbRequire = System.getenv("TVDB_REQUIRE")?.trim() == "1"
val assembleRequested = gradle.startParameter.taskNames.any {
    it.contains("assemble", ignoreCase = true) || it.contains("bundle", ignoreCase = true)
}

// An APK without TVDB_API_KEY silently disables every TVDB feature (backdrops,
// logos and cast images). Refuse to build such an APK unless tests only run.
if ((tvdbRequire || assembleRequested) && tvdbApiKey.isBlank()) {
    throw GradleException(
        "TVDB_API_KEY is empty. Set the TVDB_API_KEY environment variable, the " +
            "TVDB_API_KEY repository secret in CI, or the tvdbApiKey Gradle property. " +
            "Refusing to build an APK with TVDB disabled."
    )
}

android {
    // Keep the Kotlin/R resource namespace stable. Only applicationId changes,
    // so the app can have an independent Android identity without a risky
    // source-package migration.
    namespace = "com.delfan.tv"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.nexa.tv"
        minSdk = 23
        targetSdk = 34
        versionCode = 24
        versionName = "1.4.2"
        vectorDrawables { useSupportLibrary = true }
        buildConfigField("String", "DELFAN_BOOTSTRAP_URL", "\"$delfanBootstrapUrl\"")
        buildConfigField("String", "TVDB_API_KEY", quotedBuildValue(tvdbApiKey))
        buildConfigField("String", "TVDB_PIN", quotedBuildValue(tvdbPin))
        buildConfigField("boolean", "TVDB_CONFIGURED", tvdbApiKey.isNotBlank().toString())
        buildConfigField("String", "OSKOLKHAN_GOOGLE_WEB_CLIENT_ID", quotedBuildValue(oskolkhanGoogleWebClientId))
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            // Signed with the default debug key only when explicitly requested.
            // For production distribution configure a keystore via environment variables
            // (see README) — never commit signing secrets.
            isMinifyEnabled = false
            isShrinkResources = false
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

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.material:material-icons-extended")

    // Media3 / ExoPlayer for native TV playback.
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")
    implementation("androidx.media3:media3-datasource:1.5.1")

    // Networking, secure session storage and remote poster artwork.
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Official Google Sign-In through Android Credential Manager (same flow as the
    // original OskolKhan app). Credential Manager shows Google's own account UI.
    implementation("androidx.credentials:credentials:1.6.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.6.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.2.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("org.robolectric:robolectric:4.14.1")

    debugImplementation("androidx.compose.ui:ui-test-manifest")

    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.compose.ui:ui-tooling-preview")
}
