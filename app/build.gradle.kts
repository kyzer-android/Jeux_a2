plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Fourni par GitHub Actions (numéro du build). En local : 1.
val buildNumber = (findProperty("buildNumber") as String?)?.toInt() ?: 1

android {
    namespace = "com.kyzer.jeuxa2"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.kyzer.jeuxa2"
        minSdk = 26
        targetSdk = 34
        versionCode = buildNumber
        versionName = "1.$buildNumber"
        // Dépôt où l'app cherche ses mises à jour.
        buildConfigField("String", "REPO", "\"kyzer-android/Jeux_a2\"")
    }

    signingConfigs {
        create("release") {
            // Variables définies par le workflow à partir des secrets GitHub.
            System.getenv("KEYSTORE_FILE")?.let { path ->
                storeFile = file(path)
                storeType = "PKCS12"
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = "jeuxa2"
                keyPassword = System.getenv("KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            // S'installe à côté de la vraie app, sans mise à jour automatique.
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-test"
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    testImplementation("junit:junit:4.13.2")
    // Le org.json d'Android est vide dans les tests JVM : on prend le vrai.
    testImplementation("org.json:json:20240303")
}
