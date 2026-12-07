import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val supabaseProperties = Properties().apply {
    val configFile = rootProject.file("supabase.properties")
    if (configFile.exists()) configFile.inputStream().use(::load)
}
val keystoreProperties = Properties().apply {
    val configFile = rootProject.file("keystore.properties")
    if (configFile.exists()) configFile.inputStream().use(::load)
}
fun buildConfigValue(key: String): String = supabaseProperties.getProperty(key, "")
    .replace("\\", "\\\\").replace("\"", "\\\"")

android {
    namespace = "com.digitalwardrobe.app"
    // Play requires target API 36 for new apps; the installed Android 16 platform is 36.1.
    compileSdk = 36
    compileSdkMinor = 1

    defaultConfig {
        // "com.digitalwardrobe.app" is taken on Google Play; this id is permanent once published.
        applicationId = "com.nonsenseoutfits.wardrobe"
        minSdk = 26
        targetSdk = 36
        versionCode = 3
        versionName = "1.0.1"
        buildConfigField("String", "SUPABASE_URL", "\"${buildConfigValue("SUPABASE_URL")}\"")
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"${buildConfigValue("SUPABASE_PUBLISHABLE_KEY")}\"")
        buildConfigField("String", "SITE_URL", "\"${buildConfigValue("SITE_URL")}\"")
    }

    signingConfigs {
        if (!keystoreProperties.isEmpty) create("upload") {
            storeFile = file(keystoreProperties.getProperty("storeFile"))
            storePassword = keystoreProperties.getProperty("storePassword")
            keyAlias = keystoreProperties.getProperty("keyAlias")
            keyPassword = keystoreProperties.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            // R8 shrinks the APK to a few MB; the libraries ship their own keep rules.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // The Play upload key when keystore.properties exists (git-ignored); else the debug key, for sideloaded test builds.
            signingConfig = if (keystoreProperties.isEmpty) signingConfigs.getByName("debug") else signingConfigs.getByName("upload")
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
    lint { abortOnError = true }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11) } }

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.02"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.navigation:navigation-compose:2.8.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}
