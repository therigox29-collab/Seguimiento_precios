plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.rodrigo.misprecios"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.rodrigo.misprecios"
        minSdk = 26
        targetSdk = 36

        // Cada compilación en GitHub Actions trae automáticamente el número de ejecución
        // (GITHUB_RUN_NUMBER) y el hash del commit (GITHUB_SHA). Los usamos para armar un
        // número y nombre de versión únicos por build, así se puede saber desde Ajustes (y
        // desde el nombre del archivo APK) exactamente qué versión quedó instalada.
        val ciRunNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()
        val ciShortSha = System.getenv("GITHUB_SHA")?.take(7)

        versionCode = ciRunNumber ?: 1
        versionName = if (ciRunNumber != null && ciShortSha != null) {
            "1.0-build$ciRunNumber ($ciShortSha)"
        } else {
            "1.0-dev"
        }
    }

    // Firma: el APK para instalar se compila en modo release y sale de Gradle SIN firmar. Lo
    // firma GitHub Actions (build-apk.yml) con una clave privada guardada en los secretos del
    // repositorio; la clave y su contraseña nunca van al repo. Las compilaciones debug usan la
    // clave de prueba de cada máquina y solo sirven para desarrollo.
    buildTypes {
        release {
            isMinifyEnabled = false
        }
        debug {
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

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Código compartido con escritorio, que cada app compila como parte del suyo:
    // - shared/scraper: el scraper de precios.
    // - shared/core: modelo de producto, copia de seguridad JSON y detección de cambios de precio.
    sourceSets {
        getByName("main") {
            java.srcDir("../shared/scraper/src/main/kotlin")
            java.srcDir("../shared/core/src/main/kotlin")
        }
    }

    // Robolectric necesita los recursos y el manifiesto para abrir la app en los tests.
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.testLogging {
                events("passed", "failed")
                exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            }
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.activity:activity-compose:1.9.2")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.navigation:navigation-compose:2.8.0")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation("androidx.work:work-runtime-ktx:2.9.1")

    implementation("androidx.datastore:datastore-preferences:1.1.1")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jsoup:jsoup:1.17.2")

    implementation("io.coil-kt:coil-compose:2.6.0")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.13")
    testImplementation("androidx.test:core:1.6.1")
}
