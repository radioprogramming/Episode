plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "org.episode"
    compileSdk = 35
    defaultConfig {
        applicationId = "org.episode"
        minSdk = 29
        targetSdk = 35
        versionCode = 2
        versionName = "1.1"
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Local-install build. For distribution, use a private release key instead.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}

// Host-only tests: not packaged in the APK.
dependencies { testImplementation("junit:junit:4.13.2") }
tasks.withType<Test>().configureEach { maxHeapSize = "128m" }
