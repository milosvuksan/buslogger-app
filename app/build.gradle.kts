plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val environment = rootProject.file(".env").readLines()
    .map(String::trim)
    .filter { it.isNotEmpty() && !it.startsWith("#") && '=' in it }
    .associate { line -> line.substringBefore('=').trim() to line.substringAfter('=').trim() }
val pocketBaseUrl = environment["POCKETBASE_URL"]
    ?.takeIf { it.startsWith("https://") }
    ?: error(".env must define POCKETBASE_URL with an HTTPS URL")

extensions.configure<com.android.build.api.dsl.ApplicationExtension> {
    namespace = "com.losmi.findmybus"
    compileSdk {
        version = release(36)
    }

    defaultConfig {
        applicationId = "com.losmi.findmybus"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "3.0.0"

        buildConfigField("String", "POCKETBASE_URL", "\"${pocketBaseUrl.replace("\"", "\\\"")}\"")
    }

    sourceSets.getByName("main").assets.srcDir(rootProject.file("mobileAssets/network"))

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.datetime)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material)
    implementation("androidx.preference:preference-ktx:1.2.1")
    implementation("org.maplibre.gl:android-sdk:11.8.4")
    implementation("com.google.android.gms:play-services-location:21.3.0")
    implementation("com.google.accompanist:accompanist-permissions:0.36.0")
    testImplementation(kotlin("test-junit"))
    debugImplementation(libs.androidx.compose.ui.tooling)
}
