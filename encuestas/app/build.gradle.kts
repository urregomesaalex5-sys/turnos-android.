plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.hieloeterno.encuestas"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.hieloeterno.encuestas"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "1.1"
    }

    // Misma firma fija que la app de Turnos (secretos de GitHub).
    val ks = file("turnos.keystore")
    val ksPass = System.getenv("KEYSTORE_PASSWORD")
    if (ks.exists() && !ksPass.isNullOrEmpty()) {
        signingConfigs {
            create("turnos") {
                storeFile = ks
                storePassword = ksPass
                keyAlias = "turnos"
                keyPassword = ksPass
            }
        }
        buildTypes.getByName("debug").signingConfig = signingConfigs.getByName("turnos")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-database")
}
