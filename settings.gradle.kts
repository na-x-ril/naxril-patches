pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
        maven("https://git.reseam.app/api/packages/reseam/maven") {
            mavenContent { includeGroupAndSubgroups("app.reseam") }
        }
    }
    (System.getenv("RESEAM_WORKSPACE") ?: providers.gradleProperty("reseam.workspace").orNull)
        ?.takeIf { it.isNotBlank() }
        ?.let { includeBuild(it) }
}

plugins {
    id("app.reseam.workspace") version "1.4.0"
}

rootProject.name = "naxril-patches"

// The `app.reseam.workspace` plugin discovers modules from the layout: one
// directory per app under `apps/`, one per shared module under `shared/`.
// Nothing else has to be included here.
