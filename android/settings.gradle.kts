// App de Android de Systauto. El núcleo (Kotlin puro: API, copia local y sincronización) es una compilación aparte
// incluida aquí, para poder probarlo sin el SDK de Android: `./gradlew -p nucleo test`.
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "systauto-android"
includeBuild("nucleo")
include(":app")
