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
        versionCode = 10
        versionName = "3.7"
    }

    // Firma fija desde los secretos de GitHub: así cada versión nueva se instala
    // encima de la anterior sin desinstalar y sin perder los datos.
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
