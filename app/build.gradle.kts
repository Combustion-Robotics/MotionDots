plugins {
    id("com.android.application")
}

android {
    namespace = "com.combustionrobotics.motiondots"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.combustionrobotics.motiondots"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    // Public test key, so a new test build installs over the old one. Not for store releases.
    signingConfigs {
        getByName("debug") { storeFile = file("debug.keystore") }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("com.google.android.gms:play-services-location:21.3.0")
    testImplementation("junit:junit:4.13.2")
}
