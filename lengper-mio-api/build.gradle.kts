plugins {
    `java-library`
    `maven-publish`
}

description = "LengPer Mio Plugin Engine Public API (Minecraft 26.2)"

dependencies {
    api("org.slf4j:slf4j-api:2.0.18")
    compileOnlyApi("org.jetbrains:annotations:26.1.0")
    compileOnlyApi("org.jspecify:jspecify:1.0.0")

    testImplementation("org.junit.jupiter:junit-jupiter:6.1.0")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:6.1.0")
}

tasks.test {
    useJUnitPlatform()
}

tasks.jar {
    manifest {
        attributes(
            "Implementation-Title" to "LengPer Mio API",
            "Implementation-Version" to project.version,
            "Automatic-Module-Name" to "org.lengper.mio.api"
        )
    }
}
