plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.trabajo2.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.trabajo2.app"
        minSdk = 26
        targetSdk = 34
        val build = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionCode = build
        versionName = "1.0.$build"
    }

    // Llave fija: cada APK nuevo se instala encima del anterior sin perder datos.
    signingConfigs {
        create("fixed") {
            storeFile = file("keystore/trabajo2.jks")
            storePassword = "trabajo2"
            keyAlias = "trabajo2"
            keyPassword = "trabajo2"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("fixed")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("com.google.android.gms:play-services-auth:21.2.0")
}
