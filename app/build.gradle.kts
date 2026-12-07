plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.ytadfree.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.ytadfree.app"
        minSdk = 24
        targetSdk = 35
        versionCode = 6
        versionName = "2.4"

        // Repo GitHub chứa bộ lọc quảng cáo và thông tin bản mới (xem gradle.properties)
        val repo = providers.gradleProperty("ytaf.repo").get()
        val branch = providers.gradleProperty("ytaf.branch").getOrElse("main")
        buildConfigField("String", "UPDATE_BASE", "\"https://raw.githubusercontent.com/$repo/$branch/\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { buildConfig = true }
}

dependencies {
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.media:media:1.7.0")
}
