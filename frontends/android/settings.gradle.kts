pluginManagement {
    includeBuild("build-logic")
    repositories {
        google {
            content {
                includeGroupByRegex("androidx\\..*")
                includeGroup("com.android")
                includeGroupByRegex("com\\.android\\..*")
                includeGroupByRegex("com\\.google\\..*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google {
            content {
                includeGroupByRegex("androidx\\..*")
                includeGroup("com.android")
                includeGroupByRegex("com\\.android\\..*")
                includeGroupByRegex("com\\.google\\..*")
            }
        }
        mavenCentral()
    }
}

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

rootProject.name = "habitspen-android"

include(":tooling:lint-rules")
include(":core:model")
include(":core:domain")
include(":core:database")
include(":core:importer")
include(":core:sync-protocol")
include(":core:network")
include(":core:data")
include(":core:reminders")
include(":core:security")
include(":core:designsystem")
include(":core:ui")
include(":core:testing")
include(":core:testing-android")
include(":feature:auth")
include(":feature:today")
include(":feature:tiles")
include(":feature:journal")
include(":feature:stats")
include(":feature:settings")
include(":app")
include(":benchmark")
