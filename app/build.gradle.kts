plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.androidx.room)
}

// Reader data (userdata.db): Room writes each schema version here; the migration tests read them as test assets.
room {
    schemaDirectory("$projectDir/schemas")
}

// UI tests (src/test) run the app under Robolectric on Android 16 (API 36).
// Screenshots need Robolectric's native graphics (nativeruntime-dist-compat); turn them on with
// ./gradlew test -Prhw.screenshots=true. Without it the same tests still walk the app and catch crashes.
val screenshots = providers.gradleProperty("rhw.screenshots").map { it.toBoolean() }.getOrElse(false)
val robolectricSdk: Configuration by configurations.creating { isTransitive = false }
val robolectricJars = layout.buildDirectory.dir("robolectric-jars")
val syncRobolectricSdk = tasks.register<Sync>("syncRobolectricSdk") {
    from(robolectricSdk)
    into(robolectricJars)
}
if (!screenshots) {
    configurations.configureEach {
        if (name.endsWith("UnitTestRuntimeClasspath")) exclude(group = "org.robolectric", module = "nativeruntime-dist-compat")
    }
}

android {
    namespace = "com.readinghisword.app"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "com.readinghisword.app"
        minSdk = 24
        targetSdk = 36
        versionCode = 5
        versionName = "0.4.1"
    }

    // Release signing (the beta on readinghisword.com and, later, Google Play). The key is never in the repo:
    // the release workflow (.github/workflows/release.yml) writes it from GitHub secrets and passes these
    // environment variables. Without them, assembleRelease still builds, unsigned (CI checks R8 that way).
    val releaseKeystore = System.getenv("RHW_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("RHW_KEYSTORE_PASSWORD")?.trim()
                keyAlias = System.getenv("RHW_KEY_ALIAS")?.trim()
                keyPassword = System.getenv("RHW_KEY_PASSWORD")?.trim()
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (releaseKeystore != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true   // java.time on Android 7
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        generateLocaleConfig = false
    }

    testOptions {
        unitTests {
            // Robolectric reads the merged resources and assets (bundled content included).
            isIncludeAndroidResources = true
            all {
                // Each test class in its own JVM: DataStore and AppCompat keep process-wide state.
                it.forkEvery = 1
                it.maxHeapSize = "2g"
                // Roborazzi: write screenshots (app/src/test/screenshots) on every test run.
                it.systemProperty("roborazzi.test.record", "true")
                // The SDK jar comes through Gradle (robolectricSdk below), not Robolectric's own downloader.
                it.systemProperty("robolectric.offline", "true")
                it.systemProperty("robolectric.usePreinstrumentedJars", "false")
                it.systemProperty("robolectric.dependency.dir", robolectricJars.get().asFile.absolutePath)
                it.systemProperty("rhw.screenshots", screenshots.toString())
                if (screenshots) {
                    it.systemProperty("robolectric.graphicsMode", "NATIVE")
                    it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
                }
                it.dependsOn(syncRobolectricSdk)
            }
        }
    }

    // The exported Room schemas, for MigrationTestHelper. Robolectric reads the variant's merged assets (unit tests
    // have no assets of their own), so they go into debug builds only (a few KB); release builds never carry them.
    sourceSets.getByName("debug").assets.directories.add("$projectDir/schemas")

    lint {
        // Strings come from the website in 25 languages; English is complete, others may lag a little.
        disable += setOf("MissingTranslation")
        abortOnError = true
        warningsAsErrors = false
    }
}

dependencies {
    implementation(project(":core:ref"))
    implementation(project(":core:content"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.webkit)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.compose.adaptive)
    implementation(libs.compose.adaptive.navigation.suite)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    coreLibraryDesugaring(libs.desugar.jdk.libs)

    testImplementation(libs.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
    debugImplementation(libs.compose.ui.test.manifest)
    robolectricSdk(libs.robolectric.android.all)
}
