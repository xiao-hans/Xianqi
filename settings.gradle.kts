pluginManagement {
    repositories {
        maven("https://maven.eazytec-cloud.com/nexus/repository/maven-public/") {
            content { includeGroupByRegex("org\\.jetbrains\\.(kotlin|compose|kotlinx|androidx|skiko).*") }
        }
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven("https://maven.eazytec-cloud.com/nexus/repository/maven-public/") {
            content { includeGroupByRegex("org\\.jetbrains\\.(kotlin|compose|kotlinx|androidx|skiko).*") }
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "Xianqi"
include(":shared", ":backdrop", ":ui", ":app")
