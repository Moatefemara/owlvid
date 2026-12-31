plugins {
    id("com.android.application")
}

// المكتبات المبنية (libmpv و FFmpeg) بتيجي من android/deps/build.sh، فولدر لكل معالج
val engine = file(System.getenv("OWL_LIBS") ?: "$rootDir/android/libs")

android {
    namespace = "com.owlvid.player"
    compileSdk = 35
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "com.owlvid.player"
        minSdk = 24
        targetSdk = 34
        versionCode = 9
        versionName = "2.2.1"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        externalNativeBuild { cmake { arguments += listOf("-DOWL_LIBS=$engine", "-DANDROID_STL=none") } }
    }

    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" } }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    packaging { jniLibs { useLegacyPackaging = true } }
    lint { abortOnError = false; checkReleaseBuilds = false }
}
