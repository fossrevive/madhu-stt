pluginManagement {
    repositories {
        maven {
            name = "GoogleMavenCentralMirror"
            url = uri("https://maven-central.storage-download.googleapis.com/maven2")
        }
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven {
            name = "GoogleMavenCentralMirror"
            url = uri("https://maven-central.storage-download.googleapis.com/maven2")
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "madhu-stt"
include(":app")

val contractSubmodule = file("libs/madhu-contract")
if (contractSubmodule.resolve("settings.gradle.kts").isFile) {
    includeBuild("libs/madhu-contract")
}
