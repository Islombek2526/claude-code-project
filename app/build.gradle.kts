import java.security.MessageDigest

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
        versionCode = 3
        versionName = "1.2"
        // 64-bitli telefonlar; emulyator uchun: ./gradlew … -Px86
        ndk { abiFilters += if (project.hasProperty("x86")) listOf("x86_64") else listOf("arm64-v8a") }
        testInstrumentationRunner = "uz.ovozliqulf.Drive"
    }
    // Sinov kaliti repoda saqlanmaydi. app/debug.keystore boʻlsa, yangi APK eskisining ustiga oʻrnatiladi;
    // boʻlmasa, Android SDK ning odatdagi debug kaliti ishlatiladi.
    val sinovKaliti = file("debug.keystore")
    if (sinovKaliti.exists()) signingConfigs.getByName("debug") {
        storeFile = sinovKaliti
        storePassword = "android"; keyAlias = "androiddebugkey"; keyPassword = "android"
    }
    packaging { jniLibs { useLegacyPackaging = true; excludes += listOf("**/libsherpa-onnx-c-api.so", "**/libsherpa-onnx-cxx-api.so") } }
    androidResources { noCompress += "onnx" }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
// “Hi Marko” modeli va kutubxonasi (sherpa-onnx, Apache-2.0) repoda saqlanmaydi: birinchi yigʻishda rasmiy GitHub sahifasidan olinadi.
val sherpa = "https://github.com/k2-fsa/sherpa-onnx/releases/download"
val markoAar = file("libs/sherpa-onnx-2.0.4.aar"); val markoDir = file("src/main/assets/marko")
val markoYuklash by tasks.registering {
    outputs.files(markoAar, fileTree(markoDir))
    onlyIf { !markoAar.exists() || !File(markoDir, "tokens.txt").exists() }
    doLast {
        fun get(url: String, to: File, sha: String) {
            to.parentFile.mkdirs(); val tmp = File(to.path + ".tmp"); uri(url).toURL().openStream().use { i -> tmp.outputStream().use { i.copyTo(it) } }
            val d = MessageDigest.getInstance("SHA-256").digest(tmp.readBytes()).joinToString("") { "%02x".format(it) }
            check(d == sha) { "Yuklangan fayl mos emas: $url" }; tmp.renameTo(to)
        }
        if (!markoAar.exists()) get("$sherpa/v2.0.4/sherpa-onnx-2.0.4.aar", markoAar, "1a0408dd0b315e20c2f7a340476c56e5581e923f44e0dc38e9f7750640905efc")
        val t = File(temporaryDir, "m.tar.bz2"); get("$sherpa/kws-models/sherpa-onnx-kws-zipformer-zh-en-3M-2025-12-20.tar.bz2", t, "68447f4fbc67e70eee3a93961f36e81e98f47aef73ce7e7ca00885c6cd3616a6")
        copy {
            from(tarTree(resources.bzip2(t))); into(markoDir); includeEmptyDirs = false
            include("**/encoder*chunk-16*int8.onnx", "**/decoder*chunk-16*.onnx", "**/joiner*chunk-16*int8.onnx", "**/tokens.txt")
            eachFile { path = if (name == "tokens.txt") name else name.substringBefore("-") + ".onnx" }
        }
    }
}
tasks.named("preBuild") { dependsOn(markoYuklash) }
dependencies {
    implementation(files(markoAar).builtBy(markoYuklash)) 
    testImplementation("junit:junit:4.13.2")
}
