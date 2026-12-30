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

rootProject.name = "Beam"

include(":app")

// Pure-Kotlin protocol core. No Android, no transport SDKs.
include(":core:model")
include(":core:session")

// Android-side transport abstraction plus its backends. Wi-Fi Direct is the only radio
// transport; `:transport:fake` is the in-process loopback used by the debug simulator and
// by tests. Beam deliberately has no Google Play Services or Bluetooth backend.
include(":core:transport")
include(":transport:wifidirect")
include(":transport:fake")

include(":feature:nfc")

include(":data:history")
include(":data:settings")
