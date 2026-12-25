import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
    id("com.google.dagger.hilt.android")
    id("com.google.gms.google-services")
}

// Machine-specific values (signing keys, local server URL) live in the untracked local.properties.
val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

android {
    signingConfigs {
        create("release") {
            val keystoreFile = localProps.getProperty("shoutbox.keystore.file")
            if (keystoreFile != null) {
                storeFile = file(keystoreFile)
                storePassword = localProps.getProperty("shoutbox.keystore.password")
                keyAlias = localProps.getProperty("shoutbox.key.alias")
                keyPassword = localProps.getProperty("shoutbox.key.password")
            }
        }
    }
    namespace = "com.shoutboxapp.shoutbox"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.shoutboxapp.shoutbox"
        minSdk = 24
        targetSdk = 35
        versionCode = 9
        versionName = "1.8"

        // Starts the app with Hilt's test application, so instrumented tests can swap in fakes (app/src/androidTest).
        testInstrumentationRunner = "com.shoutboxapp.shoutbox.HiltTestRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        debug {
            isDebuggable = true
            val debugWsV2Url = localProps.getProperty("shoutbox.debug.wsV2Url") ?: "ws://10.0.2.2:8080/v2/ws"
            buildConfigField("String", "WS_V2_URL", "\"$debugWsV2Url\"")
        }
        release {
            // Encrypted (TLS) via the Caddy proxy in front of the backend. Don't go back to ws:// (backend-bugs BB-9).
            buildConfigField("String", "WS_V2_URL", "\"wss://shoutboxapp.com/v2/ws\"")
            ndk {
                debugSymbolLevel = "FULL" // FULL generates symbols for all C/C++ code
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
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
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.01.01")
    // Room DB
    val room_version = "2.8.5"
    implementation( "androidx.room:room-runtime:$room_version")
    ksp("androidx.room:room-compiler:$room_version") // For Kotlin
    implementation ("androidx.room:room-ktx:$room_version")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    androidTestImplementation("androidx.test:runner:1.5.2")
    androidTestImplementation("androidx.test:rules:1.5.0")
    implementation(platform("com.google.firebase:firebase-bom:33.3.0"))
    implementation("com.google.firebase:firebase-messaging")
    implementation("com.google.firebase:firebase-auth") // phone number + OTP login (M3)
    implementation("androidx.datastore:datastore-preferences:1.3.0") // saved login session
    implementation ("com.google.android.gms:play-services-location:21.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.11.0")
    // Hilt (dependency injection); code generation runs through KSP like Room's
    implementation("com.google.dagger:hilt-android:2.61")
    ksp("com.google.dagger:hilt-compiler:2.61")
    androidTestImplementation("com.google.dagger:hilt-android-testing:2.61")
    kspAndroidTest("com.google.dagger:hilt-compiler:2.61")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0") // hiltViewModel(); 1.3+ needs compileSdk 37
    implementation ("org.java-websocket:Java-WebSocket:1.5.2")
    implementation("androidx.navigation:navigation-compose:2.8.6")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-process:2.8.7") // ProcessLifecycleOwner: is the app on screen?
    implementation ("androidx.compose.runtime:runtime-livedata")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.navigation:navigation-runtime-ktx:2.8.6")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("junit:junit:4.13.2")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}
