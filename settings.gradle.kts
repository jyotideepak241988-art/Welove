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

rootProject.name = "RemoteAudioSync"

// Protocol module
include(":protocol")

// Shared modules
include(":shared:constants")
include(":shared:utilities")
include(":shared:models")
include(":shared:protocol")
include(":shared:crypto")
include(":shared:transport")

// Android modules
include(":android:app")
include(":android:core")
include(":android:communication")
include(":android:media")
include(":android:calls")
include(":android:notifications")
include(":android:battery")
include(":android:pairing")
include(":android:encryption")
include(":android:storage")
include(":android:ui")
include(":android:services")
include(":android:utils")

// Desktop modules
include(":desktop:app")
include(":desktop:tray")
include(":desktop:communication")
include(":desktop:media")
include(":desktop:notifications")
include(":desktop:pairing")
include(":desktop:encryption")
include(":desktop:storage")
include(":desktop:ui")
include(":desktop:services")
include(":desktop:utils")
