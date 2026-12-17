plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.soheltanvir.mylivewallpaper"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.soheltanvir.mylivewallpaper"
        minSdk = 23
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}
