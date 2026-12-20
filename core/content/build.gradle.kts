// Content engine (docs/kit/02-ARCHITECTURE.md, "Offline model"; docs/kit/04-CONTENT-FEED.md):
// manifest client, pack installer (staging + SHA-256 + atomic swap), WorkManager worker, .rhwpack.
// The engine classes use only java.io and OkHttp, so they are tested as plain JVM unit tests.
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.readinghisword.core.content"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        minSdk = 24
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = true
    }
}

dependencies {
    api(libs.okhttp)
    api(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit4)
    testImplementation(libs.okhttp.mockwebserver)
}
