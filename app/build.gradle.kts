plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// version.txt holds MAJOR.MINOR.PATCH. Android also needs a whole number that always grows: 1.2.3 -> 10203.
val appVersion = providers.fileContents(rootProject.layout.projectDirectory.file("version.txt")).asText.get().trim()
val versionParts = Regex("""(\d+)\.(\d{1,2})\.(\d{1,2})""").matchEntire(appVersion)?.destructured?.toList()?.map(String::toInt)
    ?: error("version.txt must look like 1.2.3, with minor and patch below 100, but is \"$appVersion\"")

android {
    namespace = "io.github.camitr.mynews"
    compileSdk = 37
    defaultConfig {
        applicationId = "io.github.camitr.mynews"
        minSdk = 26
        targetSdk = 36
        versionCode = versionParts[0] * 10_000 + versionParts[1] * 100 + versionParts[2]
        versionName = appVersion
    }
    buildTypes {
        release {
            // Much faster on a phone than a debug build.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // For personal use. Use a private key before giving the app to others.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.06.01")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.browser:browser:1.10.0")
    implementation("io.coil-kt.coil3:coil-compose:3.3.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.3.0")
    testImplementation(composeBom)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
