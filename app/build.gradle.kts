plugins {
    id("com.android.application")
}

android {
    namespace = "com.asvkarthick.quantratings"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.asvkarthick.quantratings"
        minSdk = 26          // Android 8.0
        targetSdk = 36
        versionCode = 2
        versionName = "1.1.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // The app itself uses only the Android framework and the Kotlin standard library.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")     // Android has this built in; plain JVM tests do not
}
