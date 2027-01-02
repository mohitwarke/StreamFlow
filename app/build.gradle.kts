import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) {
        keystorePropsFile.inputStream().use { load(it) }
    }
}

fun envOrNull(name: String): String? = System.getenv(name)?.trim()?.takeIf { it.isNotEmpty() }

// Release signing comes from keystore.properties (local) or CI secrets exposed as env vars.
val releaseSigningValues: Map<String, String>? = run {
    val fromEnv = listOf(
        "STREAMFLOW_KEYSTORE_FILE",
        "STREAMFLOW_KEYSTORE_PASSWORD",
        "STREAMFLOW_KEY_ALIAS",
        "STREAMFLOW_KEY_PASSWORD",
    ).let { names ->
        val values = names.mapNotNull { envOrNull(it) }
        if (values.size == names.size) {
            mapOf(
                "storeFile" to values[0],
                "storePassword" to values[1],
                "keyAlias" to values[2],
                "keyPassword" to values[3],
            )
        } else {
            null
        }
    }
    if (fromEnv != null) {
        fromEnv
    } else if (keystorePropsFile.exists()) {
        listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
            .mapNotNull { key -> keystoreProps.getProperty(key)?.takeIf { it.isNotBlank() }?.let { key to it } }
            .takeIf { it.size == 4 }
            ?.toMap()
    } else {
        null
    }
}
val hasReleaseSigning = releaseSigningValues != null

val localPropsFile = rootProject.file("local.properties")
val localProps = Properties().apply {
    if (localPropsFile.exists()) {
        localPropsFile.inputStream().use { load(it) }
    }
}
val tmdbApiKey: String = (localProps.getProperty("TMDB_API_KEY") ?: System.getenv("TMDB_API_KEY").orEmpty())
    .trim()
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")

android {
    namespace = "com.streamflow.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.streamflow.app"
        minSdk = 28
        targetSdk = 35
        versionCode = 50
        versionName = "0.17.5"

        buildConfigField("String", "TMDB_API_KEY", "\"$tmdbApiKey\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseSigningValues != null) {
            create("release") {
                val storePath = releaseSigningValues.getValue("storeFile")
                storeFile = rootProject.file(storePath).takeIf { it.exists() } ?: file(storePath)
                storePassword = releaseSigningValues.getValue("storePassword")
                keyAlias = releaseSigningValues.getValue("keyAlias")
                keyPassword = releaseSigningValues.getValue("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // Never fall back to the machine-specific debug keystore: in-app updates
            // require every future APK to be signed with the same stable release key.
            signingConfig = signingConfigs.findByName("release")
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

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/DEPENDENCIES"
            excludes += "DebugProbesKt.bin"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

composeCompiler {
    // Treat immutable Kotlin collection interfaces as stable so Compose skips unchanged
    // poster rows, episode carousels, and stream lists on both TV and mobile.
    stabilityConfigurationFiles.add(project.layout.projectDirectory.file("compose_stability_config.conf"))
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.tv.material)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.coil.compose)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.tvprovider)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.exoplayer.dash)
    implementation(libs.androidx.media3.ui)
    implementation(libs.org.jellyfin.media3.ffmpeg.decoder)

    implementation(libs.okhttp)
    implementation(libs.quickjs.kt.android)
    implementation(libs.jsoup)
    implementation(libs.cloudstream.library) {
        exclude(group = "org.mozilla", module = "rhino")
        exclude(group = "com.github.AmarullisVFX", module = "newpipeextractor")
        exclude(group = "com.github.AmaryllisVFX", module = "newpipeextractor")
        exclude(group = "com.github.AmaryllisVFX.newpipeextractor")
        exclude(group = "info.debatty", module = "java-string-similarity")
    }

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.org.json)
}

tasks.register("verifyReleaseSigning") {
    group = "verification"
    description = "Fails release builds when no stable release signing key is configured."
    doLast {
        if (!hasReleaseSigning) {
            throw GradleException(
                "Release signing is not configured. Create keystore.properties (storeFile, " +
                    "storePassword, keyAlias, keyPassword) or export STREAMFLOW_KEYSTORE_FILE, " +
                    "STREAMFLOW_KEYSTORE_PASSWORD, STREAMFLOW_KEY_ALIAS and STREAMFLOW_KEY_PASSWORD. " +
                    "Release builds never fall back to the debug keystore.",
            )
        }
    }
}

tasks.matching { it.name == "assembleRelease" || it.name == "bundleRelease" }.configureEach {
    dependsOn("verifyReleaseSigning")
}

