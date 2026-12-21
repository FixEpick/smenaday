pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        // Зеркало Maven Central: страхует от 429 Too Many Requests на repo.maven.apache.org
        maven { url = uri("https://repo1.maven.org/maven2") }
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // Зеркало Maven Central (fallback при 429 на основном хосте)
        maven { url = uri("https://repo1.maven.org/maven2") }
    }
}

rootProject.name = "smenaday"
include(":app")
