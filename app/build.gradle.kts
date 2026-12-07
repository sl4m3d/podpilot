plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.podpilot.android"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.podpilot.android"
        minSdk = 26
        targetSdk = 35
        versionCode = 101
        versionName = "1.0.1"
        testInstrumentationRunner = "android.test.InstrumentationTestRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Debug signing keeps the generated APK installable without asking users
            // to create a private signing key. Replace with a private release key
            // before publishing to an app store.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    // Narrow, app-local access to Android's hidden BluetoothSocket constructor is
    // required for Apple's authenticated AAP L2CAP channel. It does not grant root.
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:6.1")
    testImplementation("junit:junit:4.13.2")
}
