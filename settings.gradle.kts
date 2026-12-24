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
        // The Mihon-maintained Injekt fork is only published on JitPack. Keep it
        // scoped so no other dependency can accidentally resolve from there.
        maven("https://jitpack.io") {
            content { includeGroup("com.github.mihonapp") }
        }
    }
}

rootProject.name = "Yomi"
include(":app")

// Rebuild core (docs/REBUILD_PLAN.md): pure model/policy modules feed an Android
// data layer and a Compose-only design layer. Dependencies point one way:
// app -> design, data, domain, source-api, model.
include(":core:model")
include(":core:domain")
include(":core:source-api")
include(":core:data")
include(":core:design")
// Shipped runtime for TachiyomiX-compatible extensions: the API stubs, the
// network helper and the APK manager. It owns no Yomi model and no UI.
include(":extensions")
// Isolated feasibility host for M2. It is test-only: it is never packaged into
// the Yomi app, and it deliberately owns the TachiyomiX API surface so the
// extension classloader cannot see Yomi internals.
include(":compatibility:host")
