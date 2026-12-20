pluginManagement {
    includeBuild("build-logic")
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
    // Modules may not declare their own repositories; everything resolves from here.
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
    }
}

rootProject.name = "tidyfox"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

// Dependency direction (enforced by each module's build file):
//   actions, scanner -> core:db, core:common, core:model
//   analyzers        -> core:model only (pure Kotlin: reads and suggests, never touches files)
//   vision           -> core:common, core:model
include(":app")
include(":core:model")
include(":core:common")
include(":core:db")
include(":scanner")
include(":analyzers")
include(":vision")
include(":actions")
