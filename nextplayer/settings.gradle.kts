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
        maven { url = uri("https://jitpack.io") }
    }
}

// Auto-use the vendored ../nextlib checkout when present; pass -PnextlibPath= to opt out.
val configuredNextlibPath = providers.gradleProperty("nextlibPath").orNull
val nextlibPath = when {
    configuredNextlibPath == null -> "../nextlib".takeIf { file(it).isDirectory }
    configuredNextlibPath.isNotBlank() -> configuredNextlibPath
    else -> null
}
nextlibPath?.let { path ->
    includeBuild(path) {
        dependencySubstitution {
            substitute(
                module("io.github.anilbeesetti:nextlib-media3ext"),
            ).using(project(":media3ext"))
            substitute(
                module("io.github.anilbeesetti:nextlib-mediainfo"),
            ).using(project(":mediainfo"))
        }
    }
}

rootProject.name = "NextPlayer"
include(":app")
include(":core:common")
include(":core:data")
include(":core:database")
include(":core:datastore")
include(":core:domain")
include(":core:media")
include(":core:model")
include(":core:ui")
include(":feature:network")
include(":feature:playlist")
include(":feature:player")
include(":feature:settings")
include(":feature:videopicker")
include(":ktlint-rules")
project(":ktlint-rules").projectDir = file("tools/ktlint-rules")
