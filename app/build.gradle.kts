plugins {
    id("com.android.application")
}

android {
    namespace = "com.owlvid.player"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.owlvid.player"
        minSdk = 24
        targetSdk = 34
        versionCode = 4
        versionName = "1.2.1"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
}
// التطبيق كله على مكتبات أندرويد الأساسية، والمكتبة الخارجية الوحيدة هي محوّل MP3

dependencies {
    // محوّل MP3 (نسخة جافا من LAME، رخصة LGPL)
    implementation(files("libs/jump3r-1.0.5.jar"))
}
