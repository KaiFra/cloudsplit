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
        // Nextcloud's single sign-on library is only published on JitPack; take nothing else from there.
        maven("https://jitpack.io") {
            content { includeGroup("com.github.nextcloud") }
        }
    }
}

rootProject.name = "Cloudsplit"
include(":shared", ":androidApp")
