// Núcleo de la app de Android en Kotlin puro (sin el SDK de Android): modelos, cliente de la API, copia local,
// sincronización y lectura del texto de las fotos. Se prueba con `./gradlew -p nucleo test` desde `android/`.
dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
}
pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

rootProject.name = "nucleo"
