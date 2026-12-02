plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Firebase se activa solo cuando está el archivo google-services.json.
// Sin él la app funciona igual, pero solo en esta tablet.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

android {
    namespace = "com.hieloeterno.turnos"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.hieloeterno.turnos"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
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
