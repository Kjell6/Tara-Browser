import java.util.Properties
import java.io.FileInputStream
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) FileInputStream(f).use { load(it) }
}

// See keystore.properties.example. Absent on a fresh clone and in CI, which is
// fine: only release builds need it, and they refuse to run without it below.
val hasReleaseSigning = keystoreProps["storeFile"] != null

// The feature under test, shown in the tab switcher of debug and emulator builds
// (AGENTS.md, "Test label"). iOS reads the same file. Absent means no label.
val testLabel = providers.fileContents(rootProject.layout.projectDirectory.file("../test-label.xcconfig"))
    .asText.orNull
    ?.lineSequence()
    ?.firstOrNull { it.substringBefore('=').trim() == "TEST_LABEL" }
    ?.substringAfter('=')?.trim()
    .orEmpty()
val testLabelLiteral = "\"" + testLabel.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "de.kjell.zencompanion"
    // GeckoView is built against 37.2 and refuses an older one.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "de.kjell.zencompanion"
        minSdk = 26
        targetSdk = 36
        versionCode = 18
        versionName = "2.1.1"
        vectorDrawables { useSupportLibrary = true }
        // Only the debug and emulator build types fill it: a release never
        // carries a label.
        buildConfigField("String", "TEST_LABEL", "\"\"")
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(keystoreProps["storeFile"] as String)
                storePassword = keystoreProps["storePassword"] as String
                keyAlias = keystoreProps["keyAlias"] as String
                keyPassword = keystoreProps["keyPassword"] as String
            }
        }
    }

    buildTypes {
        debug {
            // One kind of processor builds and installs much faster:
            // -Pabi=x86_64 for an emulator, -Pabi=arm64-v8a for a phone.
            ndk { abiFilters += providers.gradleProperty("abi").orNull?.split(',') ?: listOf("arm64-v8a", "x86_64") }
            // The store screenshots clear the app's data: an app of its own
            // beside the installed one (design/store-screenshots/run.py).
            if (providers.gradleProperty("storeScreenshots").isPresent) {
                applicationIdSuffix = ".screenshots"
            } else {
                buildConfigField("String", "TEST_LABEL", testLabelLiteral)
            }
        }
        release {
            // The engine is native code, about 90 MB for each kind of processor:
            // only the ones phones have. Google Play hands each device its own
            // part, so its bundle also carries the one for Chromebooks.
            ndk {
                abiFilters += providers.gradleProperty("abi").orNull?.split(',')
                    ?: listOfNotNull(
                        "arm64-v8a",
                        "armeabi-v7a",
                        "x86_64".takeUnless { providers.gradleProperty("packedEngine").isPresent },
                    )
            }
            // AGP 9.3+: R8 shrinking, optimization, and obfuscation, plus
            // resource shrinking. Default Android keep rules are included.
            // Play requires each DEX score at or above 25% once DEX exceeds 10 MB.
            optimization {
                enable = true
            }
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        // What the maintainer tries out on the emulator: as fast as a release,
        // but signed with the debug key, so it installs over a debug build and
        // keeps the app's data.
        create("emulator") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            ndk {
                abiFilters.clear()
                abiFilters += providers.gradleProperty("abi").orNull?.split(',') ?: listOf("arm64-v8a", "x86_64")
            }
            buildConfigField("String", "TEST_LABEL", testLabelLiteral)
        }
        // What the UI tests drive (`:uitests`): the release's code with the
        // hooks of `src/uitest`, as an app of its own beside the installed one.
        create("uitest") {
            initWith(getByName("emulator"))
            applicationIdSuffix = ".uitest"
            buildConfigField("String", "TEST_LABEL", "\"UI Tests\"")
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
        // The APK on GitHub is one file for every phone, and the engine makes up
        // most of it: packed, it is less than half the download. Google Play
        // packs its downloads itself and starts the app without unpacking.
        jniLibs.useLegacyPackaging = providers.gradleProperty("packedEngine").isPresent
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
    sourceSets {
        // initWith copies the settings, not the source folder: the emulator
        // build uses the release variant of SupporterDebug.
        getByName("emulator") {
            kotlin.directories += "src/release/java"
        }
        getByName("uitest") {
            kotlin.directories += "src/release/java"
        }
        getByName("test") {
            // Leaf dirs so JSON lands at the classpath root (loaders use basename).
            resources.srcDir(rootProject.file("../shared/contract/fixtures/crypto"))
            resources.srcDir(rootProject.file("../shared/contract/fixtures/wire"))
            resources.srcDir(rootProject.file("../shared/contract/fixtures/auth"))
            resources.srcDir(rootProject.file("../shared/contract/fixtures/bookmarks"))
            resources.srcDir(rootProject.file("../shared/contract/fixtures/ardia"))
            resources.srcDir(rootProject.file("../shared/contract/http"))
            resources.srcDir(rootProject.file("../shared/contract/protection"))
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}

// Without a signing config, assembleRelease and bundleRelease still "succeed"
// and quietly write an unsigned APK/AAB that no device and no Play upload will
// accept. Fail before anything is compiled, so those artifacts can never be
// produced by accident. This also fails a plain "gradle build", which pulls in
// assembleRelease. Escape hatch: ZSYNC_ALLOW_UNSIGNED=1
val allowUnsignedRelease =
    providers.environmentVariable("ZSYNC_ALLOW_UNSIGNED").orNull == "1"

gradle.taskGraph.whenReady {
    val unsignedRelease = allTasks.filter {
        it.name == "assembleRelease" || it.name == "bundleRelease"
    }
    if (unsignedRelease.isNotEmpty() && !hasReleaseSigning && !allowUnsignedRelease) {
        throw GradleException(
            """
            Release signing is not configured, so ${unsignedRelease.joinToString { it.name }} would
            write an unsigned artifact that nothing will install.
            Copy android/keystore.properties.example to android/keystore.properties and point
            storeFile at the release keystore, or add ZSYNC_ALLOW_UNSIGNED=1 to build an
            unsigned artifact on purpose.
            """.trimIndent()
        )
    }
}

dependencies {
    constraints {
        implementation("androidx.fragment:fragment:1.9.1")
    }

    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    // Ahead of the BOM, which only lists stable releases: 1.5 brings Material 3
    // Expressive. Back to the BOM entry once it ships 1.5.
    implementation("androidx.compose.material3:material3:1.5.0-rc01")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.19.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
    implementation("androidx.security:security-crypto:1.1.0")
    // The system's face / fingerprint / screen-lock prompt for locked private tabs.
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("com.google.android.play:review-ktx:2.0.2")
    // Tips that unlock the supporter app icons (one-time products).
    implementation("com.android.billingclient:billing-ktx:9.2.1")
    implementation("com.caverock:androidsvg-aar:1.4")
    // The browser engine: Firefox's Gecko, shipped in the app.
    implementation("org.mozilla.geckoview:geckoview:162.0.20261218144139")
    // The page's pull-to-refresh indicator.
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    // The home-screen widgets.
    implementation("androidx.glance:glance-appwidget:1.2.0")
    // Glance brings WorkManager 2.7.1, whose Room 2.2.5 keep rules do not keep
    // WorkDatabase_Impl's constructor under R8 full mode: the release build
    // crashed at launch (2.1). A current WorkManager brings a current Room.
    implementation("androidx.work:work-runtime-ktx:2.11.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20260814")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
}
