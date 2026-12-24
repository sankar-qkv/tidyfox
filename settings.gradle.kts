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
//   scanner, actions -> core:db, core:common, core:model
//   extract          -> core:db, core:common, core:model: reads text out of documents, never changes a file
//   analyzers        -> core:model only (pure Kotlin: reads and suggests, never touches files)
//   photos           -> v1.1 photo module: MediaStore scanner, kept out of the v1.0 path
include(":app")
include(":core:model")
include(":core:common")
include(":core:db")
include(":scanner")
include(":extract")
include(":index")
include(":analyzers")
include(":actions")
include(":photos")
