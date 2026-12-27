plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "uz.ovozliqulf"
    compileSdk = 35
    defaultConfig {
        applicationId = "uz.ovozai"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "uz.ovozliqulf.Drive"
    }
    // Sinov kaliti repoda saqlanmaydi. app/debug.keystore boʻlsa, yangi APK eskisining ustiga oʻrnatiladi;
    // boʻlmasa, Android SDK ning odatdagi debug kaliti ishlatiladi.
    val sinovKaliti = file("debug.keystore")
    if (sinovKaliti.exists()) signingConfigs.getByName("debug") {
        storeFile = sinovKaliti
        storePassword = "android"; keyAlias = "androiddebugkey"; keyPassword = "android"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies { testImplementation("junit:junit:4.13.2") }
