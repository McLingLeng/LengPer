plugins {
    `java-library`
    `maven-publish`
}

description = "LengPer Mio Plugin Engine Runtime (Minecraft 26.2)"

dependencies {
    api(project(":lengper-mio-api"))
    implementation("com.google.code.gson:gson:2.14.0")
    implementation("org.ow2.asm:asm:9.10.1")
    implementation("org.ow2.asm:asm-commons:9.10.1")
    implementation("org.ow2.asm:asm-tree:9.10.1")

    testImplementation("org.junit.jupiter:junit-jupiter:6.1.0")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:6.1.0")
    testRuntimeOnly("org.slf4j:slf4j-simple:2.0.18")
}

tasks.test {
    useJUnitPlatform()
}

tasks.jar {
    manifest {
        attributes(
            "Implementation-Title" to "LengPer Mio Runtime",
            "Implementation-Version" to project.version,
            "Automatic-Module-Name" to "org.lengper.mio.runtime"
        )
    }
}
