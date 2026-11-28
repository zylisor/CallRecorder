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
        // Kadb's SPAKE2 pairing module (com.github.Flyfish233:spake2-java) is published on JitPack.
        maven { url = uri("https://jitpack.io") }
    }
}
rootProject.name = "CallRecorder"
include(":app")
