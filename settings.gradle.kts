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
    }
}

rootProject.name = "Track-it"
include(":core")
// Set TRACKIT_CORE_ONLY=1 to build and test the pure Kotlin core without the Android SDK.
if (System.getenv("TRACKIT_CORE_ONLY") == null) {
    include(":app")
}
