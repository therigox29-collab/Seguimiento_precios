import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.0.21"
    id("org.jetbrains.compose") version "1.7.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
}

group = "com.rodrigo.misprecios"
version = "1.0.0"

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.8.1")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jsoup:jsoup:1.17.2")
    implementation("org.json:json:20240303")

    implementation("org.xerial:sqlite-jdbc:3.46.1.3")

    // El modelo de producto (shared/core) lleva anotaciones de Room para la app Android.
    // En escritorio solo hacen falta para compilar; no se empaquetan ni se usan.
    compileOnly("androidx.room:room-common:2.6.1")

    testImplementation(kotlin("test"))
}

kotlin {
    jvmToolchain(17)

    // Código compartido con la app Android (y sus tests):
    // - shared/scraper: el scraper de precios.
    // - shared/core: modelo de producto, copia de seguridad JSON y detección de cambios de precio.
    sourceSets {
        named("main") {
            kotlin.srcDir("../shared/scraper/src/main/kotlin")
            kotlin.srcDir("../shared/core/src/main/kotlin")
        }
        named("test") {
            kotlin.srcDir("../shared/scraper/src/test/kotlin")
            kotlin.srcDir("../shared/core/src/test/kotlin")
        }
    }
}

tasks.test {
    useJUnitPlatform()
}

compose.desktop {
    application {
        mainClass = "MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "MisPrecios"
            packageVersion = "1.0.0"

            // El set de módulos automático de Compose Desktop no incluye java.sql,
            // que es lo que usa sqlite-jdbc para hablar con la base de datos local.
            // Sin este módulo la JVM ni siquiera llega a arrancar ("Failed to launch JVM").
            modules("java.sql", "java.naming", "jdk.unsupported")

            windows {
                menuGroup = "MisPrecios"
                perUserInstall = true
            }
        }
    }
}
