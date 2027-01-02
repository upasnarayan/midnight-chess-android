plugins {
    id("com.android.application")
    kotlin("android")
    kotlin("plugin.compose")
    kotlin("plugin.serialization")
}

val releaseSmoke = providers.gradleProperty("releaseSmoke").orNull == "true"
val network = rootProject.file("engine/networks/nn-61e7af4bb97d.nnue")
val prepareNetwork by tasks.registering(Exec::class) {
    workingDir(rootDir)
    commandLine("python3", "scripts/prepare_engine.py")
    inputs.file(rootProject.file("scripts/prepare_engine.py"))
    outputs.file(network)
}

android {
    namespace = "io.github.upasnarayan.midnightchess"
    compileSdk = 36
    ndkVersion = "28.2.13676358"
    defaultConfig {
        applicationId = "io.github.upasnarayan.midnightchess"
        minSdk = 26
        targetSdk = 36
        versionCode = providers.environmentVariable("PLAY_VERSION_CODE").orNull
            ?.takeIf { it.isNotBlank() }?.let {
                require(it.matches(Regex("[1-9][0-9]*"))) { "PLAY_VERSION_CODE must be a positive whole number." }
                it.toInt().also { code -> require(code <= 2100000000) { "PLAY_VERSION_CODE exceeds the Play limit." } }
            } ?: 19
        versionName = "1.0.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a", "x86_64") }
        externalNativeBuild {
            cmake { cppFlags += listOf("-std=c++20", "-O3") }
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin { jvmToolchain(17) }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
    sourceSets["main"].assets.srcDir(rootProject.file("licenses"))
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (releaseSmoke) {
                signingConfig = signingConfigs.getByName("debug")
                proguardFiles("release-smoke-app-proguard.pro")
                testProguardFiles("release-smoke-proguard.pro")
            }
            // Release signing is intentionally supplied by the owner, never committed.
        }
    }
    if (releaseSmoke) {
        testBuildType = "release"
        sourceSets["androidTest"].java.setSrcDirs(listOf("src/releaseSmoke/java"))
    }
    packaging {
        jniLibs.useLegacyPackaging = false
        resources.excludes += listOf("META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*")
    }
    testOptions { animationsDisabled = true }
}
tasks.named("preBuild") { dependsOn(prepareNetwork) }
tasks.configureEach {
    if (name.startsWith("configureCMake")) dependsOn(prepareNetwork)
}

dependencies {
    implementation(project(":rules"))
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.10.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

