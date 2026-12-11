plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    id("com.google.devtools.ksp")
}

val gitSha = System.getenv("GITHUB_SHA")?.takeIf { it.isNotBlank() }?.take(7) ?: "local"
val githubRunNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()

val hasReleaseSigning = listOf(
    System.getenv("KEYSTORE_PASSWORD"),
    System.getenv("KEY_ALIAS"),
    System.getenv("KEY_PASSWORD")
).all { !it.isNullOrBlank() }

android {
    namespace = "com.starboy.audiopulse"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.starboy.headphonetracker"
        minSdk = 26
        targetSdk = 34
        versionCode = githubRunNumber ?: 1
        versionName = "1.0"
        buildConfigField("String", "GIT_SHA", "\"$gitSha\"")
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file("ci.keystore")
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        getByName("release") {
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        compose = false
        viewBinding = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

kotlin {
    jvmToolchain(11)
}

dependencies {
    // AndroidX Core
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")

    // Compose Runtime (matches your Compose Compiler version)
    implementation("androidx.compose.runtime:runtime:1.7.0")

    // Material Design
    implementation("com.google.android.material:material:1.12.0")

    // Room Database (with KSP)
    implementation("androidx.room:room-runtime:2.7.2")
    implementation("androidx.room:room-ktx:2.7.2")
    ksp("androidx.room:room-compiler:2.7.2")

    // ViewModel & LiveData
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.7.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0")
    implementation("androidx.activity:activity-ktx:1.8.1")
    implementation("androidx.fragment:fragment-ktx:1.6.2")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3")

    // Charts
    implementation("com.github.PhilJay:MPAndroidChart:v3.1.0")

    // Testing
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")

    // Spring animations for overscroll rubber-band bounce effect
    implementation("androidx.dynamicanimation:dynamicanimation:1.0.0")
}
