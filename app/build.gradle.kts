plugins {
    id("com.android.application")
    kotlin("android")
}

android {
    namespace = "io.github.jlojkasek.rideintervals"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.jlojkasek.rideintervals"
        minSdk = 26
        targetSdk = 34
        versionCode = 2
        versionName = "0.1.0"
    }

    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        release {
            manifestPlaceholders["karooManifestUrl"] =
                "https://github.com/jlojkasek/wattarbeiter/releases/latest/download/manifest.json"
        }
    }

    buildFeatures { buildConfig = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(project(":karoo-ext"))
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    testImplementation("junit:junit:4.13.2")
}
