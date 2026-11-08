import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "de.heimdash"
    compileSdk = 37

    defaultConfig {
        applicationId = "de.heimdash"
        minSdk = 31
        targetSdk = 37
        // Im Release-Workflow kommt die Version aus dem Git-Tag (v1.2.3 → 1.2.3 / 10203).
        val release = System.getenv("RELEASE_VERSION")
        // Entwicklungsstand aller Versionen: "alpha", später "beta", für die erste stabile Version "".
        // Er hängt nur am Namen (0.4.62-alpha); Tag und versionCode bleiben rein numerisch.
        val releaseStage = "alpha"
        versionName = (release ?: "0.1.0") + releaseStage.takeIf { it.isNotEmpty() }?.let { "-$it" }.orEmpty()
        versionCode = release?.split(".")?.map(String::toInt)?.let { (a, b, c) -> a * 10000 + b * 100 + c } ?: 1        // Eine Test-APK kennt nur einen Einstieg; -PtestRunner=de.heimdash.SpeechFileCheck für die Spracherkennung.
        testInstrumentationRunner = (findProperty("testRunner") as String?) ?: "de.heimdash.MusicIntegrationTest"
        // Optional: Client ID der eigenen Spotify-App, sonst wird sie in der Einrichtung eingegeben.
        val local = Properties().apply { rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use(::load) }
        buildConfigField("String", "SPOTIFY_CLIENT_ID", "\"${local.getProperty("spotify.clientId", "")}\"")
    }

    // Alle Releases müssen mit demselben Schlüssel signiert sein, sonst lässt Android kein Update zu.
    val keystore = System.getenv("KEYSTORE_FILE")?.let(::file)
    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = keystore
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = System.getenv("KEY_ALIAS")
            keyPassword = System.getenv("KEYSTORE_PASSWORD")
        }
    }

    buildTypes {
        release {
            if (keystore != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Nur 64-Bit-ARM: ONNX Runtime bringt je Architektur 25–40 MB native Bibliothek mit. Debug-Builds
            // behalten alle, damit der Emulator läuft.
            ndk { abiFilters += "arm64-v8a" }
        }
        // Zum Testen auf dem Tablet: wie release (gleicher Schlüssel, gleiche App-ID, also Update ohne
        // Deinstallation), aber ohne R8, das bei jedem Build minutenlang über den ganzen Code läuft.
        // scripts/install-release.sh --fast baut diese Variante; GitHub-Releases bleiben verkleinert.
        create("fastRelease") {
            initWith(getByName("release"))
            isMinifyEnabled = false
            isShrinkResources = false
            matchingFallbacks += "release"
        }
    }

    packaging {
        // Nur das sherpa-onnx-AAR legt für 32-Bit-x86 zusätzlich eine eigene libonnxruntime.so bei; dort genügt eine.
        // Die lokale Spracherkennung läuft auf 32-Bit-x86 deshalb nicht, alle anderen Architekturen sind getrennt.
        jniLibs.pickFirsts += "lib/x86/libonnxruntime.so"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.okhttp)
    implementation("com.anthropic:anthropic-java:3.3.0")
    implementation(libs.onnxruntime.android)
    // microWakeWord (Wakeword auf dem Tablet): LiteRT, früher TensorFlow Lite
    implementation("com.google.ai.edge.litert:litert:1.4.0")
    implementation(variantOf(libs.sherpa.onnx) { artifactType("aar") })
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.mlkit.face.detection)
    implementation(libs.mlkit.selfie.segmentation)
    implementation(libs.zxing.core)
    implementation("com.github.MetrolistGroup.innertubex:innertubex:v0.11.0")
    implementation("io.ktor:ktor-client-okhttp:3.6.0")
    implementation("io.ktor:ktor-client-content-negotiation:3.6.0")
    implementation("io.ktor:ktor-serialization-kotlinx-json:3.6.0")
    implementation("androidx.media3:media3-exoplayer:1.10.0")
    implementation("androidx.media3:media3-exoplayer-hls:1.10.0")
    implementation("androidx.media3:media3-session:1.10.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
    debugImplementation(libs.androidx.compose.ui.tooling)
}

// Die Testvariante überspringt die Lint-Prüfung, die bei Release-Builds sonst automatisch läuft
// (kostet Zeit und stürzt ab, wenn eine andere Session gerade eine Datei bearbeitet).
tasks.matching { it.name.startsWith("lintVital") && it.name.endsWith("FastRelease") }.configureEach { enabled = false }
