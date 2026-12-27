plugins {
    id("net.fabricmc.fabric-loom-remap")
}

val mc = stonecutter.current.version
version = "${property("mod_version")}+$mc"
base.archivesName = "hugoutility"

dependencies {
    minecraft("com.mojang:minecraft:$mc")
    mappings(loom.officialMojangMappings())
    modImplementation("net.fabricmc:fabric-loader:${property("loader_version")}")
    modImplementation("net.fabricmc.fabric-api:fabric-api:${property("fabric_api_version")}")
    testImplementation("org.junit.jupiter:junit-jupiter:5.13.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 21
    options.encoding = "UTF-8"
}

tasks.processResources {
    val props = mapOf("version" to version.toString(), "minecraft" to mc, "java" to "21")
    inputs.properties(props)
    filesMatching(listOf("fabric.mod.json", "hugoutility.mixins.json")) { expand(props) }
}

tasks.test { useJUnitPlatform() }

// Finished jars of all Minecraft versions are collected in build/libs.
tasks.register<Copy>("collectJar") {
    from(tasks.named("remapJar"))
    into(rootProject.layout.buildDirectory.dir("libs"))
    // Only the current version stays there.
    val old = rootProject.fileTree(rootProject.layout.buildDirectory.dir("libs")) {
        include("hugoutility-*+$mc.jar")
        exclude("hugoutility-$version.jar")
    }
    doLast { old.forEach { it.delete() } }
}
tasks.build { dependsOn("collectJar") }
