pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
        maven("https://maven.fabricmc.net/")
        maven("https://maven.kikugie.dev/releases")
    }
    plugins {
        id("net.fabricmc.fabric-loom") version "1.20.2"
        id("net.fabricmc.fabric-loom-remap") version "1.20.2"
    }
}

plugins {
    id("dev.kikugie.stonecutter") version "0.10.1"
}

rootProject.name = "HugoUtility"

stonecutter.create(rootProject) {
    versions("26.4.1", "26.4", "26.3", "26.2", "26.1.2")
    // Letzte obfuskierte Version: braucht das Remap-Loom.
    versions("1.21.11").buildscript("build-remap.gradle.kts")
    vcsVersion = "26.4.1"
}
