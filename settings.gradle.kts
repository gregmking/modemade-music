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

rootProject.name = "ModemadeMusic"
include(":app")

// Exact Git submodule revision is part of this repository's tree. Never fetch a mutable branch at build time.
check(file("modemade-ui/settings.gradle.kts").isFile) {
    "Initialize the pinned shared UI: git submodule update --init --recursive"
}
includeBuild("modemade-ui") {
    dependencySubstitution {
        substitute(module("com.gregmking.modemade:design-api")).using(project(":design-api"))
        substitute(module("com.gregmking.modemade:design-material")).using(project(":design-material"))
        substitute(module("com.gregmking.modemade:design-nothing")).using(project(":design-nothing"))
    }
}
