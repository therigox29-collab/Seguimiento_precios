import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.0.21"
    id("org.jetbrains.compose") version "1.7.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
}

group = "com.rodrigo.misprecios"

// Igual que en la app Android: cada compilación en GitHub Actions trae el número de
// ejecución (GITHUB_RUN_NUMBER) y el hash del commit (GITHUB_SHA). Con eso armamos una
// versión única por build, que se muestra en Ajustes para saber qué versión está instalada.
val ciRunNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()
val ciShortSha = System.getenv("GITHUB_SHA")?.take(7)

val appVersionName = if (ciRunNumber != null && ciShortSha != null) {
    "1.0-build$ciRunNumber ($ciShortSha)"
} else {
    "1.0-dev"
}

// El instalador de Windows (MSI/EXE) exige una versión numérica MAYOR.MENOR.BUILD, con el
// último número hasta 65535. Usamos el número de ejecución para que cada build sea mayor
// que la anterior y Windows la reconozca como actualización.
val appPackageVersion = "1.0.${(ciRunNumber ?: 0).coerceIn(0, 65535)}"

version = appPackageVersion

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

// Genera un archivo Kotlin con la versión (como el BuildConfig de Android), para poder
// mostrarla dentro de la app.
val generateBuildInfo by tasks.registering {
    val outputDir = layout.buildDirectory.dir("generated/buildinfo/kotlin")
    val versionName = appVersionName
    inputs.property("versionName", versionName)
    outputs.dir(outputDir)
    doLast {
        val file = outputDir.get().file("com/rodrigo/misprecios/BuildInfo.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            """
            |package com.rodrigo.misprecios
            |
            |object BuildInfo {
            |    const val VERSION_NAME = "$versionName"
            |}
            |""".trimMargin()
        )
    }
}

kotlin.sourceSets.named("main") { kotlin.srcDir(generateBuildInfo) }

tasks.test {
    useJUnitPlatform()
}

compose.desktop {
    application {
        mainClass = "MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "MisPrecios"
            packageVersion = appPackageVersion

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
