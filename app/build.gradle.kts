plugins {
    id("com.android.application")
}

android {
    namespace = "com.obukhow.jaecoo.wifimanager"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.obukhow.jaecoo.wifimanager"
        // Match wifihelper: target 28 so legacy WifiConfiguration APIs stay usable on HU Android 9.
        minSdk = 28
        targetSdk = 28
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
        debug {
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

base {
    archivesName.set("JePlay-WifiManager-${android.defaultConfig.versionName}")
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
}
