plugins {
    id("com.android.application")
}

android {
    namespace = "org.nookling.phone"
    compileSdk = 37

    defaultConfig {
        applicationId = "org.nookling.phone"
        minSdk = 26 // the overlay window type (TYPE_APPLICATION_OVERLAY) starts here
        targetSdk = 35 // Android 15, as on the Honor Magic V5 (MagicOS 9)
        versionCode = 1
        versionName = "0.1"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.webkit:webkit:1.12.1")
}
