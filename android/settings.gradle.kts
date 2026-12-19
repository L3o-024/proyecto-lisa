pluginManagement {
    repositories {
        google()
        // Espejo oficial de Maven Central en Google: Maven Central a veces responde
        // "429 Too Many Requests" a GitHub Actions y la compilación falla.
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "EspejoCentral" }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "EspejoCentral" }
        mavenCentral()
    }
}
rootProject.name = "Lisa"
include(":app")
