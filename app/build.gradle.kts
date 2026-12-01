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
        versionCode = 2
        versionName = "0.1.1"
    }

    signingConfigs {
        create("release") {
            storeFile = file(
                providers.environmentVariable("ANDROID_KEYSTORE_PATH")
                    .getOrElse("missing-release-keystore.jks"),
            )
            storePassword = providers.environmentVariable("ANDROID_KEYSTORE_PASSWORD").getOrElse("")
            keyAlias = providers.environmentVariable("ANDROID_KEY_ALIAS").getOrElse("")
            keyPassword = providers.environmentVariable("ANDROID_KEY_PASSWORD").getOrElse("")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    // Sideloaded HU app; keep targetSdk 28 for WifiConfiguration (not Play Store).
    lint {
        checkReleaseBuilds = false
        disable += "ExpiredTargetSdkVersion"
    }
}

base {
    archivesName.set("JePlay-WifiManager-${android.defaultConfig.versionName}")
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
}
