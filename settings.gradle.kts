import java.util.Locale

pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        maven("https://repo.papermc.io/repository/maven-public/")
        maven("https://maven.leafmc.one/snapshots/") // Leaf - Use leafclip
        maven("https://maven.leafmc.one/releases/")
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

if (!file(".git").exists()) {
    // LengPer start - project setup
    val errorText = """
        
        =====================[ ERROR ]=====================
         The LengPer project directory is not a properly cloned Git repository.
         
         In order to build LengPer (Minecraft 26.2) from source you must
         keep the .git metadata directory (or run `git init` and commit).
         
         See README.md for LengPer 26.2 build instructions.
        ===================================================
    """.trimIndent()
    // LengPer end - project setup
    error(errorText)
}

rootProject.name = "lengper"

for (name in listOf("lengper-mio-api", "lengper-agent", "lengper-mio-runtime", "lengper-client", "lengper-lingclient", "leaf-api", "leaf-server")) {
    val projName = name.lowercase(Locale.ENGLISH)
    include(projName)
}

gradle.lifecycle.beforeProject {
    val mcVersion = providers.gradleProperty("mcVersion").get().trim()
    val paperVersionChannel = providers.gradleProperty("channel").get().trim()
    val paperBuildNumber = providers.environmentVariable("BUILD_NUMBER").orNull?.trim()?.toInt()
    val versionString = if (paperBuildNumber == null) {
        "$mcVersion.local-SNAPSHOT"
    } else {
        "$mcVersion.build.$paperBuildNumber-${paperVersionChannel.lowercase()}"
    }
    version = versionString
}
