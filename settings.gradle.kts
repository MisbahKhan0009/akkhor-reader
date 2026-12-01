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

rootProject.name = "akkhor-reader"

include(
    ":app",
    ":design",
    ":engine",
    ":data",
    ":feature-onboarding",
    ":feature-library",
    ":feature-reader",
    ":feature-notes",
    ":feature-settings",
)
