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

rootProject.name = "Mutqin"

include(":app")

// :core is a pure JVM library on purpose — no Android SDK on its classpath.
// This is what mechanically enforces the AGENTS.md rule that Hifz plan types,
// scheduling rules, validation, and persisted data contracts stay
// UI- and platform-independent. If a core file ever needs `android.*` or
// `java.awt.*`, the module will not compile.
include(":core")