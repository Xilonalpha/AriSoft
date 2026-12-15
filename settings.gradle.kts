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

plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    mavenCentral()
    maven("https://jitpack.io") { content { includeGroup("com.github.k2-fsa") } }
  }
}

rootProject.name = "AriSoft"

include(":app")

check(file("libs/llama.kt/llama-kt/build.gradle.kts").isFile || file("libs/llama.kt/llama-kt/build.gradle").isFile) {
  "Lipsește llama.kt. Rulează tools/bootstrap-local.sh cu un commit verificat înainte de build."
}
include(":llama-kt")
project(":llama-kt").projectDir = file("libs/llama.kt/llama-kt")
